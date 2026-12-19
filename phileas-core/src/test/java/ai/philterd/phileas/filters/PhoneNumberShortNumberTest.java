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

import java.util.List;

/**
 * A short digit run, such as a year, is not a phone number in a region whose possible numbers include short ones,
 * unless it is written with its country code or is a valid number of the region. See issue #663.
 */
class PhoneNumberShortNumberTest extends AbstractFilterTest {

    private List<Span> phoneSpans(final String text, final String region) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new PhoneNumberRulesFilter(configuration, List.of(region))
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GB | It happened in 1999 and again in 2024.",
            "GB | The FY2024Q3 report is due.",
            "GB | Batch DE2024 shipped.",
            "GB | Code CA90210 was entered.",
            "GB | The ratio was 3.14159 overall.",
            "GB | Values AB-1234 are on file.",
            "GB | Room 123456 is booked.",
            // A real local number without its area code is a cost of the rule, as the docs say.
            "GB | Call 567890 now.",
            "DE | It happened in 1999 and again in 2024.",
            "DE | Code CA90210 was entered.",
            "DE | Call 12345 now.",
            "AU | Code CA90210 was entered.",
            "AU | The ratio was 3.14159 overall.",
    })
    void aShortDigitRunIsNotAPhoneNumber(final String region, final String text) throws Exception {
        Assertions.assertEquals(List.of(), phoneSpans(text, region), region + " " + text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "GB | Values 020 7946 0958 and AB-1234 are on file. | 020 7946 0958",
            "GB | Call 7946 0958 now.                           | 7946 0958",
            "GB | Call +44 1234 now.                            | +44 1234",
            "GB | Call \uFF0B44 1234 now.                       | \uFF0B44 1234",
            "GB | Call 00 44 1234 now.                          | 00 44 1234",
            "US | Call 011 44 73052 now.                        | 011 44 73052",
            "DE | Call 030 123456 now.                          | 030 123456",
            "US | Call 555-0187 now.                            | 555-0187",
            "FK | Call 31234 now.                               | 31234",
            "FK | Call +500 31234 now.                          | +500 31234",
            "NU | Call 7012 now.                                | 7012",
            // A year that is a valid short number of the region is still found, as the docs say.
            "LU | It happened in 2024.                          | 2024",
            "DE | Ticket 891234 closed.                         | 891234",
    })
    void aNumberWithSevenDigitsAPlusOrAValidShortNumberIsFound(final String region, final String text,
                                                               final String expected) throws Exception {
        final List<Span> spans = phoneSpans(text, region);
        Assertions.assertEquals(1, spans.size(), region + " " + text + " " + spans);
        final Span span = spans.get(0);
        Assertions.assertEquals(expected, span.getText(), text);
        Assertions.assertEquals(text.indexOf(expected), span.getCharacterStart(), text);
        Assertions.assertEquals(FilterType.PHONE_NUMBER, span.getFilterType(), text);
    }

}
