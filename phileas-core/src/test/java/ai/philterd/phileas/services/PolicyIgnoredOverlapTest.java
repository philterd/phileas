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
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.LeftoverFinding;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Properties;

/** A span on the policy's top-level ignore lists does not hide a span of another filter. */
class PolicyIgnoredOverlapTest {

    private static final String ACCOUNT = "\"identifiers\": [{\"pattern\": \"ACCT \\\\d{3}-\\\\d{2}-\\\\d{4}\", \"classification\": \"account\"}]";
    private static final String ACCOUNT_TEXT = "Account ACCT 123-45-6789 is closed.";
    private static final String IGNORED_TERM = "\"ignored\": [{\"terms\": [\"ACCT 123-45-6789\"]}]";
    private static final String IGNORED_PATTERN = "\"ignoredPatterns\": [{\"pattern\": \"ACCT \\\\d{3}-\\\\d{2}-\\\\d{4}\"}]";
    private static final String IGNORED_URLS = "\"ignoredPatterns\": [{\"pattern\": \"https://intranet\\\\.example\\\\.com/.*\"}]";
    private static final String URL_TEXT = "See https://intranet.example.com/?ssn=123-45-6789 today";

    private static TextFilterResult filter(final String policyExtra, final String identifiers, final String input) throws Exception {
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final String policy = "{" + policyExtra + ", \"identifiers\": {" + identifiers + "}}";
        return service.filter(new Gson().fromJson(policy, Policy.class), "context", input);
    }

    private static String output(final String policyExtra, final String identifiers, final String input) throws Exception {
        return filter(policyExtra, identifiers, input).getFilteredText();
    }

    @ParameterizedTest
    @ValueSource(strings = {IGNORED_TERM, IGNORED_PATTERN})
    void aValueInsideAnIgnoredSpanIsRedacted(final String ignored) throws Exception {

        final TextFilterResult result = filter(ignored, "\"ssn\": {}, " + ACCOUNT, ACCOUNT_TEXT);

        Assertions.assertEquals("Account ACCT {{{REDACTED-ssn}}} is closed.", result.getFilteredText());
        Assertions.assertEquals(List.of(FilterType.SSN),
                result.getExplanation().identifiedSpans().stream().map(Span::getFilterType).toList());

    }

    @Test
    void aValueInsideAnIgnoredUrlIsRedacted() throws Exception {
        Assertions.assertEquals("See https://intranet.example.com/?ssn={{{REDACTED-ssn}}} today",
                output(IGNORED_URLS, "\"ssn\": {}, \"url\": {}", URL_TEXT));
    }

    @ParameterizedTest
    @ValueSource(strings = {IGNORED_TERM, IGNORED_PATTERN})
    void anIgnoredSpanThatOverlapsNoOtherIsNotRedacted(final String ignored) throws Exception {

        final TextFilterResult result = filter(ignored, ACCOUNT, ACCOUNT_TEXT);

        Assertions.assertEquals(ACCOUNT_TEXT, result.getFilteredText());
        Assertions.assertTrue(result.getExplanation().identifiedSpans().isEmpty());

    }

    @Test
    void aSecondIgnoreListAlsoApplies() throws Exception {
        Assertions.assertEquals("Account ACCT {{{REDACTED-ssn}}} is closed.",
                output("\"ignored\": [{\"terms\": [\"other\"]}, {\"terms\": [\"ACCT 123-45-6789\"]}]",
                        "\"ssn\": {}, " + ACCOUNT, ACCOUNT_TEXT));
    }

    @Test
    void theInnerValueIsKeptWhenItIsIgnoredToo() throws Exception {
        Assertions.assertEquals(ACCOUNT_TEXT,
                output("\"ignored\": [{\"terms\": [\"ACCT 123-45-6789\", \"123-45-6789\"]}]",
                        "\"ssn\": {}, " + ACCOUNT, ACCOUNT_TEXT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"ignored\": [{\"terms\": [\"New York City\"]}]", "\"ignoredPatterns\": [{\"pattern\": \"New York City\"}]"})
    void anIgnoredSpanHidesAShorterSpanOfItsOwnFilter(final String ignored) throws Exception {
        Assertions.assertEquals("From New York City to {{{REDACTED-custom-dictionary}}}.",
                output(ignored, "\"dictionaries\": [{\"terms\": [\"New York\", \"New York City\"], \"classification\": \"place\"}]",
                        "From New York City to New York."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"20 CAD", "CAD"})
    void aTrimmedSpanIsIgnoredByItsWholeMatchOrTheTextLeft(final String value) throws Exception {
        for (final String ignored : List.of("\"ignored\": [{\"terms\": [\"" + value + "\"]}]",
                "\"ignoredPatterns\": [{\"pattern\": \"" + value + "\"}]")) {
            Assertions.assertEquals("DOB {{{REDACTED-date}}} CAD stable.",
                    output(ignored, "\"date\": {}, \"currency\": {}", "DOB 1/2/20 CAD stable."));
        }
    }

    @Test
    void anIgnoredSpanDoesNotTrimALaterSpanOfAnotherFilter() throws Exception {
        Assertions.assertEquals("DOB 1/2/{{{REDACTED-currency}}} stable.",
                output("\"ignored\": [{\"terms\": [\"1/2/20\"]}]", "\"date\": {}, \"currency\": {}", "DOB 1/2/20 CAD stable."));
    }

    @Test
    void theLeftoverCheckReportsAValueInsideAnIgnoredSpan() throws Exception {

        // The policy does not redact SSNs, and the broad check looks for them.
        final TextFilterResult result = filter(IGNORED_URLS
                + ", \"config\": {\"review\": {\"leftoverCheck\": {\"mode\": \"always\"}}}", "\"url\": {}", URL_TEXT);

        Assertions.assertEquals(URL_TEXT, result.getFilteredText());
        Assertions.assertTrue(result.getLeftoverCheck().getFindings().stream()
                .map(LeftoverFinding::getFilterType).toList().contains(FilterType.SSN));

    }

}
