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
import ai.philterd.phileas.services.filters.regex.DriversLicenseFilter;
import ai.philterd.phileas.services.strategies.rules.DriversLicenseFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * A contextual term joined to an all-digit license number by a hyphen, as in {@code DL-1234567}, counts as the term the
 * number needs. See issue #664.
 */
class DriversLicenseJoinedTermTest extends AbstractFilterTest {

    private List<Span> licenseSpans(final String text) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new DriversLicenseFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new DriversLicenseFilter(configuration).filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DL-1234567", "DLN-1234567", "Lic-1234567", "LIC-1234567", "License-1234567",
            "licence-1234567", "Driver-1234567", "DL\u20111234567", "DL\u20101234567"})
    void aContextualTermJoinedToTheNumberCounts(final String value) throws Exception {
        final String text = "On file: " + value + ".";
        final List<Span> spans = licenseSpans(text);
        Assertions.assertEquals(1, spans.size(), text + " " + spans);
        final Span span = spans.get(0);
        Assertions.assertEquals("1234567", span.getText(), text);
        Assertions.assertEquals(text.indexOf("1234567"), span.getCharacterStart(), text);
        Assertions.assertEquals(FilterType.DRIVERS_LICENSE_NUMBER, span.getFilterType(), text);
    }

    /**
     * The joined term applies to every match that needs a contextual term, as the docs and release notes say: a short
     * number, a letter and a few digits, and a term inside a longer hyphenated identifier.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Flight DL-1234 departs.        | 1234",
            "Part LIC-4520 in stock.        | 4520",
            "On file: DL-A1234.             | A1234",
            "Ref XY-DL-1234567 filed.       | 1234567",
    })
    void theJoinedTermAppliesToEveryMatchThatNeedsAContextualTerm(final String text, final String expected) throws Exception {
        final List<Span> spans = licenseSpans(text);
        Assertions.assertEquals(List.of(expected), spans.stream().map(Span::getText).toList(), text + " " + spans);
    }

    private static String describe(final List<Span> spans) {
        return String.join(" ", spans.stream()
                .map(span -> span.getText() + "@" + span.getCharacterStart() + "-" + span.getCharacterEnd()).toList());
    }

    /**
     * Each group of a license printed with hyphens after a joined term is found, with its exact offsets. A number
     * whose groups match one format as a whole is one span.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "On file: DL-1234-5678-9012.    | 1234@12-16 5678@17-21 9012@22-26",
            "On file: DL-S530-4567-8901.    | S530@12-16 4567@17-21 8901@22-26",
            "On file: LIC-123-456-789.      | 123-456-789@13-24",
    })
    void eachGroupOfALicensePrintedWithHyphensAfterAJoinedTermIsFound(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, describe(licenseSpans(text)), text);
    }

    /**
     * Only a hyphen joined to the end of a kept match that needed a contextual term continues it. A space, comma,
     * slash, or word ends it, and a match that needed no term, such as AB123456, does not start it.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Flight DL-1234 2024 schedule.   | 1234@10-14",
            "Part LIC-4520 1500 units.       | 4520@9-13",
            "Flight DL-1234/2024 x           | 1234@10-14",
            "On file: DL-1234 and 5678.      | 1234@12-16",
            "On file: DL-1234567 and 7654321. | 1234567@12-19",
            "Model AB123456 2024 release.    | AB123456@6-14",
            "Ohio AB123456,2024 x            | AB123456@5-13",
            "Model AB123456-2024 release.    | AB123456@6-14",
    })
    void theChainStopsAtAnythingButAHyphenAfterAMatchThatNeededATerm(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, describe(licenseSpans(text)), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "On file: AB-1234-5678.",    // Groups after a word that is not a contextual term.
            "On file: dl-1234-5678.",    // Lowercase dl does not start the chain.
            "On file: dl-1234567.",      // Lowercase dl is the deciliter unit, as in the window.
            "On file: Dl-1234567.",      // DL counts only in capitals.
            "On file: AB-1234567.",      // Not a contextual term.
            "On file: XDL-1234567.",     // DL is part of a longer word.
            "On file: 1234567-DL.",      // A term after the number is not joined before it.
            "On file: D.L.-1234567.",    // Only single words count joined, as the docs say.
            "On file: Driver's-1234567.",
            "On file: DL\u20131234567.",  // An en dash does not join.
    })
    void aWordThatIsNotAJoinedContextualTermDoesNotCount(final String text) throws Exception {
        Assertions.assertEquals(List.of(), licenseSpans(text), text);
    }

}
