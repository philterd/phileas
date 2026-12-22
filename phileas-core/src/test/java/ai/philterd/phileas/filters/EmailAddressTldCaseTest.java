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

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.EmailAddressFilter;
import ai.philterd.phileas.services.strategies.rules.EmailAddressFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junitpioneer.jupiter.DefaultLocale;

import java.util.List;
import java.util.Locale;

/**
 * With {@code onlyValidTLDs}, an address is checked against the list of top-level domains without regard to case,
 * since domain names are not case-sensitive. See issue #654.
 */
class EmailAddressTldCaseTest extends AbstractFilterTest {

    private static final String[] ADDRESSES = {
            "pat@example.com",
            "PAT@EXAMPLE.COM",
            "pat@Example.Com",
            "pat@example.COM",
            "Pat.Smith@Mail.Example.ORG",
            "EMAIL@EXAMPLE.BIZ",
            "PAT@EXAMPLE.INFO",
    };

    private List<Span> emailSpans(final boolean onlyStrictMatches, final boolean onlyValidTLDs, final String text) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EmailAddressFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new EmailAddressFilter(configuration, onlyStrictMatches, onlyValidTLDs)
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private void assertOneSpanAsFound(final List<Span> spans, final String text, final String address, final String settings) {
        Assertions.assertEquals(1, spans.size(), settings + " " + text + " " + spans);
        final Span span = spans.get(0);
        Assertions.assertEquals(address, span.getText(), settings + " " + text);
        Assertions.assertEquals(text.indexOf(address), span.getCharacterStart(), settings + " " + text);
        Assertions.assertEquals(text.indexOf(address) + address.length(), span.getCharacterEnd(), settings + " " + text);
        Assertions.assertEquals(FilterType.EMAIL_ADDRESS, span.getFilterType(), settings + " " + text);
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true", "false, false"})
    void anAddressWithAValidTldIsFoundInAnyCase(final boolean onlyStrictMatches, final boolean onlyValidTLDs) throws Exception {
        final String settings = "onlyStrictMatches=" + onlyStrictMatches + " onlyValidTLDs=" + onlyValidTLDs;
        for(final String address : ADDRESSES) {
            final String text = "mail " + address + " ok";
            assertOneSpanAsFound(emailSpans(onlyStrictMatches, onlyValidTLDs, text), text, address, settings);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "true,  pat@example.ZZZQ",
            "true,  PAT@EXAMPLE.ZZZQ",
            "true,  pat@example.zzzq",
            "false, pat@example.ZZZQ",
            "false, PAT@EXAMPLE.ZZZQ",
            "false, pat@example.zzzq",
    })
    void anAddressWithAnUnknownTldIsNotFoundInAnyCase(final boolean onlyStrictMatches, final String address) throws Exception {
        final String text = "mail " + address + " ok";
        // The address matches the pattern, so only the TLD check drops it.
        Assertions.assertEquals(1, emailSpans(onlyStrictMatches, false, text).size(), text);
        Assertions.assertEquals(List.of(), emailSpans(onlyStrictMatches, true, text), text);
    }

    /**
     * In a Turkish locale, lowercasing the I of .BIZ or .INFO with the default locale gives a dotless i, which is in no
     * TLD. {@code @DefaultLocale} sets the locale for this test only, restores it afterwards, and holds JUnit's locale
     * resource lock, so no test running in parallel sees it.
     */
    @Test
    @DefaultLocale(language = "tr", country = "TR")
    void theTldCheckDoesNotDependOnTheDefaultLocale() throws Exception {
        Assertions.assertEquals("tr-TR", Locale.getDefault().toLanguageTag());
        for(final String address : new String[] {"EMAIL@EXAMPLE.BIZ", "PAT@EXAMPLE.INFO"}) {
            final String text = "mail " + address + " ok";
            assertOneSpanAsFound(emailSpans(true, true, text), text, address, "tr-TR");
            assertOneSpanAsFound(emailSpans(false, true, text), text, address, "tr-TR");
        }
    }

}
