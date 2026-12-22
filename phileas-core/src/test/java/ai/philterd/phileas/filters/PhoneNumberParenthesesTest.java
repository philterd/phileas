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
import ai.philterd.phileas.services.filters.custom.PhoneNumberRulesFilter;
import ai.philterd.phileas.services.strategies.rules.PhoneNumberFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * A phone number inside parentheses or other brackets is redacted without them, while a parenthesized area code keeps its parentheses.
 * See issue #661.
 */
class PhoneNumberParenthesesTest extends AbstractFilterTest {

    private List<Span> phoneSpans(final String text, final List<String> regions) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new PhoneNumberRulesFilter(configuration, regions)
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private Span assertPhoneNumber(final String text, final String expected, final List<String> regions) throws Exception {
        final List<Span> spans = phoneSpans(text, regions);
        Assertions.assertEquals(1, spans.size(), text + " " + spans);
        final Span span = spans.get(0);
        assertSpan(text, span, expected, text.indexOf(expected));
        return span;
    }

    private static void assertSpan(final String text, final Span span, final String expected, final int start) {
        Assertions.assertEquals(expected, span.getText(), text);
        Assertions.assertEquals(start, span.getCharacterStart(), text);
        Assertions.assertEquals(start + expected.length(), span.getCharacterEnd(), text);
        Assertions.assertEquals(FilterType.PHONE_NUMBER, span.getFilterType(), text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "See the file (555-123-4567) for details.      | 555-123-4567",
            "See the file (555.123.4567) for details.      | 555.123.4567",
            "See the file (+1 555 123 4567) for details.   | +1 555 123 4567",
            "See the file (1-800-555-0199) for details.    | 1-800-555-0199",
            "See the file ( 555-123-4567 ) for details.    | 555-123-4567",
            "Call me (555-123-4567).                       | 555-123-4567",
            "Call me (555-123-4567                         | 555-123-4567",
            "See the file ((555-123-4567)) for details.    | 555-123-4567",
            "See the file [555-123-4567] for details.      | 555-123-4567",
            "See the file \uFF08555-123-4567\uFF09 for details. | 555-123-4567",
            "See the file \uFF3B555-123-4567\uFF3D for details. | 555-123-4567",
            "See the file (\u00A0555-123-4567) for details. | 555-123-4567",
            "See the file (\t555-123-4567) for details.   | 555-123-4567",
            "See the file (555-123-4567 x123) for details. | 555-123-4567 x123",
            "See the file (1-112-997-5633) for details.    | 1-112-997-5633",
            "Call (412-555-0187. 57 people came).          | 412-555-0187",
    })
    void aNumberInsideParenthesesIsFoundWithoutThem(final String text, final String expected) throws Exception {
        assertPhoneNumber(unescape(text), unescape(expected), List.of("US"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "See the file (555-123-4567) for details.      | See the file 555-123-4567 for details.",
            "See the file (1-800-555-0199) for details.    | See the file 1-800-555-0199 for details.",
            "See the file (+1 555 123 4567) for details.   | See the file +1 555 123 4567 for details.",
    })
    void aNumberInsideParenthesesHasTheConfidenceOfTheNumberWithoutThem(final String text, final String bare)
            throws Exception {
        Assertions.assertEquals(phoneSpans(bare, List.of("US")).get(0).getConfidence(),
                phoneSpans(text, List.of("US")).get(0).getConfidence(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"US", "GB"})
    void twoNumbersInsideParenthesesAreFoundWithoutThem(final String secondRegion) throws Exception {
        final String text = "Call (555-123-4567) or (+44 20 7946 0958) today.";
        final List<Span> spans = phoneSpans(text, List.of("US", secondRegion));
        Assertions.assertEquals(2, spans.size(), spans.toString());
        assertSpan(text, spans.get(0), "555-123-4567", text.indexOf("555-123-4567"));
        assertSpan(text, spans.get(1), "+44 20 7946 0958", text.indexOf("+44 20 7946 0958"));
    }

    private static String unescape(final String text) {
        return text.replace("\\uFF08", "\uFF08").replace("\\uFF09", "\uFF09").replace("\\uFF3B", "\uFF3B")
                .replace("\\uFF3D", "\uFF3D").replace("\\u00A0", "\u00A0").replace("\\t", "\t");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "See the file (+44 20 7946 0958) for details.  | +44 20 7946 0958",
            "See the file (020 7946 0958) for details.     | 020 7946 0958",
    })
    void aUnitedKingdomNumberInsideParenthesesIsFoundWithoutThem(final String text, final String expected) throws Exception {
        assertPhoneNumber(text, expected, List.of("GB"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Call (555) 123-4567 today.                    | (555) 123-4567",
            "See the file ((555) 123-4567) for details.    | (555) 123-4567",
            "Call +1 (555) 123-4567 today.                 | +1 (555) 123-4567",
    })
    void aParenthesizedAreaCodeKeepsItsParentheses(final String text, final String expected) throws Exception {
        assertPhoneNumber(text, expected, List.of("US"));
    }

}
