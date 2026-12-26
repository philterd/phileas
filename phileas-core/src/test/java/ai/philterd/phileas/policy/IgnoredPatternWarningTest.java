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
package ai.philterd.phileas.policy;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.postfilters.IgnoredPatternsFilter;
import ai.philterd.phileas.services.filters.regex.IdentifierFilter;
import ai.philterd.phileas.services.filters.regex.SsnFilter;
import ai.philterd.phileas.services.strategies.rules.IdentifierFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The warning logged when an ignored pattern runs out of time identifies it without quoting it. */
public class IgnoredPatternWarningTest {

    // A pattern that lists names to exempt, and backtracks catastrophically on a run of a's with no b.
    private static final String PATTERN = "Dr\\. (Avery Example|Jordan Sample)|(.*a){16}b";
    private static final String TOKEN = "a".repeat(30);

    private static final class CapturingAppender extends AbstractAppender {

        private final List<String> messages = new CopyOnWriteArrayList<>();

        private CapturingAppender() {
            super("ignored-pattern-capture", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            if (event.getLevel() == Level.WARN && IgnoredPattern.class.getName().equals(event.getLoggerName())) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

    }

    // The warnings IgnoredPattern logs while the action runs.
    private static List<String> warnings(final Runnable action) {

        // On the root logger through the Configuration, so no LoggerConfig for IgnoredPattern outlives the test.
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        final CapturingAppender appender = new CapturingAppender();
        appender.start();
        configuration.addAppender(appender);
        configuration.getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();

        try {
            Assertions.assertTimeoutPreemptively(Duration.ofSeconds(10), action::run);
            return appender.messages;
        } finally {
            configuration.getRootLogger().removeAppender(appender.getName());
            context.updateLoggers();
            appender.stop();
        }

    }

    private static void assertQuotesNeitherPatternNorToken(final String warning) {
        Assertions.assertFalse(warning.contains("Avery"), warning);
        Assertions.assertFalse(warning.contains("{16}"), warning);
        Assertions.assertFalse(warning.contains("Pattern"), warning);
        Assertions.assertFalse(warning.contains("aaaa"), warning);
    }

    private static SsnFilter ssnFilter(final List<IgnoredPattern> ignoredPatterns) {
        return new SsnFilter(new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(5)
                .withIgnoredPatterns(ignoredPatterns)
                .withRegexTimeoutMs(200)
                .build());
    }

    @Test
    void aFilterPatternIsNamedByItsName() {

        final SsnFilter filter = ssnFilter(List.of(new IgnoredPattern("staff-names", PATTERN)));
        final List<String> warnings = warnings(() -> Assertions.assertFalse(filter.isIgnored(TOKEN)));

        Assertions.assertEquals(List.of("Ignored pattern 'staff-names' of the ssn filter took longer than 200 ms "
                + "on a 30 character token, so the token is not ignored."), warnings);
        assertQuotesNeitherPatternNorToken(warnings.get(0));

    }

    @Test
    void aFilterPatternWithoutANameIsNamedByItsPosition() {

        final SsnFilter filter = ssnFilter(List.of(new IgnoredPattern("x"), new IgnoredPattern(PATTERN)));
        final List<String> warnings = warnings(() -> Assertions.assertFalse(filter.isIgnored(TOKEN)));

        Assertions.assertEquals(List.of("Ignored pattern #2 of the ssn filter took longer than 200 ms on a 30 "
                + "character token, so the token is not ignored."), warnings);
        assertQuotesNeitherPatternNorToken(warnings.get(0));

    }

    @Test
    void aCustomIdentifiersPatternIsToldApartByItsClassification() {

        final IdentifierFilter filter = new IdentifierFilter(new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new IdentifierFilterStrategy()))
                .withWindowSize(5)
                .withIgnoredPatterns(List.of(new IgnoredPattern(PATTERN)))
                .withRegexTimeoutMs(200)
                .build(), "subject", "S-[0-9]+", true, 0);
        final List<String> warnings = warnings(() -> Assertions.assertFalse(filter.isIgnored(TOKEN)));

        Assertions.assertEquals(List.of("Ignored pattern #1 of the id filter 'subject' took longer than 200 ms on a "
                + "30 character token, so the token is not ignored."), warnings);
        assertQuotesNeitherPatternNorToken(warnings.get(0));

    }

    @Test
    void aPolicyPatternIsNamedByItsNameOrPosition() {

        final IgnoredPatternsFilter filter = new IgnoredPatternsFilter(
                List.of(new IgnoredPattern(PATTERN), new IgnoredPattern(" ", PATTERN), new IgnoredPattern("staff-names", PATTERN)), 200);
        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(0, 30, FilterType.SSN, "context", 0.8, TOKEN, "*****", "", false, true, new String[0], 0));

        final List<String> warnings = warnings(() -> Assertions.assertEquals(1, filter.filter(TOKEN, spans).size()));

        Assertions.assertEquals(List.of(
                "Ignored pattern #1 of the policy took longer than 200 ms on a 30 character token, so the token is not ignored.",
                "Ignored pattern #2 of the policy took longer than 200 ms on a 30 character token, so the token is not ignored.",
                "Ignored pattern 'staff-names' of the policy took longer than 200 ms on a 30 character token, so the token is not ignored."),
                warnings);
        warnings.forEach(IgnoredPatternWarningTest::assertQuotesNeitherPatternNorToken);

    }

    @Test
    void aStackOverflowsMessageQuotesThePatternAndItsSummaryDoesNot() {

        final String token = "xy".repeat(50_000);
        final RegexMatchFailedException e = Assertions.assertThrows(RegexMatchFailedException.class,
                () -> new IgnoredPattern("staff-names", "(xy|yx)*").matches(token, 200, 3, "the policy"));

        Assertions.assertTrue(e.getMessage().endsWith("Pattern: (xy|yx)*"), e.getMessage());
        Assertions.assertEquals("Ignored pattern 'staff-names' of the policy overflowed the stack on a 100000 "
                + "character token.", e.getSummary());

    }

    @Test
    void aPatternMatchedOnItsOwnIsStillNotQuoted() {

        final List<String> warnings = warnings(() -> Assertions.assertFalse(new IgnoredPattern(PATTERN).matches(TOKEN, 200)));

        Assertions.assertEquals(List.of("An ignored pattern took longer than 200 ms on a 30 character token, so the "
                + "token is not ignored."), warnings);

    }

}
