/*
 *     Copyright 2026 Philterd, LLC @ https://www.philterd.ai
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.philterd.phileas.services;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * When the re-scan of a MAP_REPLACE generator's value fails on a policy's pattern, the warning Phileas logs quotes
 * neither the pattern nor the value. The patterns pass the check at load, since they are slow or recurse deeply only
 * on mixed characters, and each canary repeats one unit.
 */
public class MapReplaceRescanLoggingTest {

    private static final class CapturingAppender extends AbstractAppender {

        private final List<String> messages = new CopyOnWriteArrayList<>();

        private CapturingAppender() {
            super("rescan-capture", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            if (event.getLevel().isMoreSpecificThan(Level.WARN)) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

    }

    private static HttpClient generatorReturning(final String value) throws Exception {
        final HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.execute(any(), ArgumentMatchers.<HttpClientResponseHandler<String>>any())).thenAnswer(invocation -> {
            final HttpClientResponseHandler<String> handler = invocation.getArgument(1);
            final ClassicHttpResponse response = mock(ClassicHttpResponse.class);
            when(response.getCode()).thenReturn(200);
            when(response.getEntity()).thenReturn(new StringEntity("{\"response\": \"" + value + "\"}"));
            return handler.handleResponse(response);
        });
        return httpClient;
    }

    // An SSN filter whose MAP_REPLACE uses a generator, and the given custom identifier, which the re-scan runs.
    private static Policy policy(final String identifier) {
        return new Gson().fromJson("""
                {
                  "generators": { "g": { "type": "ollama", "endpoint": "http://localhost:11434", "model": "m",
                    "prompt": "Replace {{token}}.", "timeoutMs": 1000 } },
                  "identifiers": {
                    "ssn": { "ssnFilterStrategies": [
                      { "strategy": "MAP_REPLACE", "generator": "g", "fallbackStrategy": "REDACT" } ] },
                    "identifiers": [ %s ]
                  }
                }
                """.formatted(identifier), Policy.class);
    }

    // The filtered text, and every warning or error logged while filtering.
    private static List<String> filter(final Policy policy, final String generated, final String[] filtered)
            throws Exception {

        final Properties properties = new Properties();
        properties.setProperty("regex.timeout.ms", "200");
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(properties),
                new DefaultContextService(), new InMemoryVectorService(), generatorReturning(generated));

        // On the root logger through the Configuration, so no LoggerConfig outlives the test.
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        final CapturingAppender appender = new CapturingAppender();
        appender.start();
        configuration.addAppender(appender);
        configuration.getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();

        try {
            filtered[0] = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20),
                    () -> service.filter(policy, "context", "My SSN is 123-45-6789 today.").getFilteredText());
            return appender.messages;
        } finally {
            configuration.getRootLogger().removeAppender(appender.getName());
            context.updateLoggers();
            appender.stop();
        }

    }

    private static void assertQuotesNeither(final List<String> warnings, final String pattern) {
        for (final String warning : warnings) {
            Assertions.assertFalse(warning.contains(pattern), warning);
            Assertions.assertFalse(warning.contains("Pattern"), warning);
            Assertions.assertFalse(warning.contains("xyxy") || warning.contains("xxxx"), warning);
        }
    }

    @Test
    void aFilterPatternThatExceedsTheBudgetIsNotQuoted() throws Exception {

        // Polynomial on this engine, so it needs a long value; no canary has an x after a q.
        final String pattern = "q(x+x+)+y";
        final String[] filtered = new String[1];
        final List<String> warnings = filter(policy("{ \"classification\": \"subject\", \"pattern\": \""
                + pattern + "\" }"), "q" + "x".repeat(16_000), filtered);

        Assertions.assertEquals("My SSN is {{{REDACTED-ssn}}} today.", filtered[0], "the value is treated as unsafe");
        Assertions.assertTrue(warnings.contains("Re-scan of a generated replacement failed; treating it as unsafe. "
                + "Reason: Regex matching for filter type id exceeded the 200 ms budget on this input."), warnings.toString());
        assertQuotesNeither(warnings, pattern);

    }

    @Test
    void anIgnoredPatternThatOverflowsTheStackIsNotQuoted() throws Exception {

        final String pattern = "(xy|yx)*";
        final String generated = "xy".repeat(50_000);
        final String[] filtered = new String[1];
        final List<String> warnings = filter(policy("{ \"classification\": \"subject\", \"pattern\": \"[xy]{10,}\", "
                + "\"ignoredPatterns\": [ { \"pattern\": \"" + pattern + "\" } ] }"), generated, filtered);

        Assertions.assertEquals("My SSN is {{{REDACTED-ssn}}} today.", filtered[0], "the value is treated as unsafe");
        Assertions.assertTrue(warnings.contains("Re-scan of a generated replacement failed; treating it as unsafe. "
                + "Reason: Ignored pattern #1 of the id filter 'subject' overflowed the stack on a "
                + generated.length() + " character token."), warnings.toString());
        assertQuotesNeither(warnings, pattern);

    }

}
