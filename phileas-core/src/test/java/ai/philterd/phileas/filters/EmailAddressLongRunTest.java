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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.filters.regex.EmailAddressFilter;
import ai.philterd.phileas.services.strategies.rules.EmailAddressFilterStrategy;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A long run of dot-separated parts neither overflows the stack nor exceeds the regex time budget in either email
 * pattern, so a document containing one is redacted rather than refused. See issue #630.
 */
class EmailAddressLongRunTest extends AbstractFilterTest {

    private static final int PARTS = 200_000;
    private static final String RUN = "ab.".repeat(PARTS);

    // Ten times the default budget, which GitHub's runners are sometimes slow enough to exceed on this run. A pattern
    // that is quadratic on it takes minutes, so it still fails.
    private static final long REGEX_TIMEOUT_MS = 10_000;

    /**
     * Runs the work on a thread with a 1 MB stack, the default for a thread on most JVMs, so a pattern that recurses
     * once per part overflows here as it would in a deployment, whatever the test runner's own stack.
     */
    private static <T> T onOneMegabyteStack(final Callable<T> work) throws Exception {
        final AtomicReference<T> result = new AtomicReference<>();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                result.set(work.call());
            } catch (final Throwable t) {
                failure.set(t);
            }
        }, "email-long-run", 1L << 20);
        thread.start();
        thread.join();
        if(failure.get() instanceof Exception e) {
            throw e;
        }
        if(failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    private List<Span> emailSpans(final boolean onlyStrictMatches, final String text) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EmailAddressFilterStrategy()))
                .withWindowSize(windowSize)
                .withRegexTimeoutMs(REGEX_TIMEOUT_MS)
                .build();
        final EmailAddressFilter filter = new EmailAddressFilter(configuration, onlyStrictMatches, false);
        return onOneMegabyteStack(() -> filter.filter(contextService, getPolicy(), "context", PIECE, text).getSpans());
    }

    private static List<String> describe(final List<Span> spans) {
        return spans.stream().map(span -> span.getCharacterStart() + "-" + span.getCharacterEnd()).toList();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLongRunInTheDomainDoesNotStopTheFilter(final boolean onlyStrictMatches) throws Exception {
        final String text = "Contact john.doe@example.com. Ref x@" + RUN + "com";
        final List<Span> spans = emailSpans(onlyStrictMatches, text);
        Assertions.assertEquals("john.doe@example.com", spans.get(0).getText());
        Assertions.assertEquals(8, spans.get(0).getCharacterStart());
        // The run after x@ is matched from its start: in full by the strict pattern, and through 127 labels by the
        // relaxed pattern, the most a domain name can have.
        Assertions.assertEquals(2, spans.size(), describe(spans).toString());
        Assertions.assertEquals(text.indexOf("x@"), spans.get(1).getCharacterStart());
        Assertions.assertEquals(onlyStrictMatches ? text.length() : text.indexOf("x@") + 2 + 3 * 126 + 2,
                spans.get(1).getCharacterEnd());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLongRunInTheLocalPartIsMatchedFromWithinItsLast64Characters(final boolean onlyStrictMatches) throws Exception {
        final String text = "Contact " + RUN + "ab@example.com ok";
        final List<Span> spans = emailSpans(onlyStrictMatches, text);
        Assertions.assertEquals(1, spans.size(), describe(spans).toString());
        final Span span = spans.get(0);
        Assertions.assertEquals(text.indexOf("@example.com") + "@example.com".length(), span.getCharacterEnd());
        Assertions.assertTrue(span.getText().indexOf('@') <= 64, span.getText());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLongRunWithNoAtSignIsNotAnAddress(final boolean onlyStrictMatches) throws Exception {
        Assertions.assertEquals(List.of(), emailSpans(onlyStrictMatches, "Ref " + RUN + "com"));
        Assertions.assertEquals(List.of(), emailSpans(onlyStrictMatches, "Ref " + "a-".repeat(300_000) + "b"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aDocumentWithALongRunIsRedacted(final boolean onlyStrictMatches) throws Exception {
        final Policy policy = new Gson().fromJson(
                "{\"identifiers\": {\"emailAddress\": {\"onlyStrictMatches\": " + onlyStrictMatches + "}}}", Policy.class);
        final Properties properties = new Properties();
        properties.setProperty("regex.timeout.ms", String.valueOf(REGEX_TIMEOUT_MS));
        final PlainTextFilterService service = new PlainTextFilterService(
                new PhileasConfiguration(properties), contextService, new InMemoryVectorService(), null);
        final String text = "Contact john.doe@example.com. Ref " + RUN + "com. Or pat@example.org today.";

        final String filtered = onOneMegabyteStack(() -> service.filter(policy, "context", text).getFilteredText());

        Assertions.assertTrue(filtered.startsWith("Contact {{{REDACTED-email-address}}}. Ref ab.ab."), filtered.substring(0, 60));
        Assertions.assertTrue(filtered.endsWith("com. Or {{{REDACTED-email-address}}} today."));
        Assertions.assertFalse(filtered.contains("john.doe") || filtered.contains("pat@"));
    }

    /**
     * An address followed by sentence punctuation is matched without it, as before the patterns changed.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "true  | Mail x@a.b.com. Then more.      | x@a.b.com",
            "false | Mail x@a.b.com. Then more.      | x@a.b.com",
            "true  | Mail (x@a.b.com) today.         | x@a.b.com",
            "false | Mail (x@a.b.com) today.         | x@a.b.com",
            "true  | Mail x@a.b.com, then more.      | x@a.b.com",
            "false | Mail x@a.b.com, then more.      | x@a.b.com",
            "true  | Mail x@mail.a.co.uk. Then more. | x@mail.a.co.uk",
            "false | Mail x@mail.a.co.uk. Then more. | x@mail.a.co.uk",
            "true  | Mail x@a.b-.com today.          | x@a.b",
            "false | Mail x@a.b.com.x today.         | x@a.b.com",
    })
    void anAddressBeforePunctuationIsMatchedWithoutIt(final boolean onlyStrictMatches, final String text, final String expected) throws Exception {
        Assertions.assertEquals(List.of(expected), emailSpans(onlyStrictMatches, text).stream().map(Span::getText).toList(), text);
    }

    /**
     * The local part is limited to 64 characters, the RFC 5321 limit: a match must start within the 64 characters
     * before the @. A longer local part is matched only from a word boundary in its last 64 characters.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theLocalPartIsLimitedTo64Characters(final boolean onlyStrictMatches) throws Exception {
        final String sixtyFour = "a".repeat(64) + "@example.com";
        Assertions.assertEquals(List.of(sixtyFour), emailSpans(onlyStrictMatches, sixtyFour).stream().map(Span::getText).toList());

        final String sixtyFive = "a".repeat(65) + "@example.com";
        Assertions.assertEquals(List.of(), emailSpans(onlyStrictMatches, sixtyFive));

        final String dotted = "ab.".repeat(30) + "ab@example.com";
        final List<Span> spans = emailSpans(onlyStrictMatches, dotted);
        Assertions.assertEquals(1, spans.size());
        Assertions.assertEquals(dotted.length(), spans.get(0).getCharacterEnd());
        Assertions.assertEquals(onlyStrictMatches ? 30 : 29, spans.get(0).getCharacterStart());
    }

    @Test
    void aLongQuotedLocalPartDoesNotOverflowTheStrictPattern() throws Exception {
        // The pattern's leading word boundary needs a word character before the quote, as it always has.
        final String address = "\"" + "ab".repeat(20_000) + "\"@example.com";
        final List<Span> spans = emailSpans(true, "Mail x" + address + " ok");
        Assertions.assertEquals(List.of(address), spans.stream().map(Span::getText).toList());
    }

}
