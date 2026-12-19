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
import ai.philterd.phileas.services.filters.regex.ZipCodeFilter;
import ai.philterd.phileas.services.strategies.rules.ZipCodeFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * The digits after a decimal point are not a ZIP code, but a ZIP code after a period with no digit before it is. Each
 * case runs with and without a required delimiter, the two forms of the filter's pattern. See issue #660.
 */
class ZipCodeDecimalTest extends AbstractFilterTest {

    private List<Span> zipSpans(final String text, final boolean requireDelimiter) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new ZipCodeFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new ZipCodeFilter(configuration, requireDelimiter, false)
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "The ratio was 3.14159 overall.",
            "The ratio was 0.50000 overall.",
            "The total was 1,234.56789 overall.",
            "The ratio was 3.14159-1234 overall.",
    })
    void theDigitsAfterADecimalPointAreNotAZipCode(final String text) throws Exception {
        Assertions.assertEquals(List.of(), zipSpans(text, true), text);
        Assertions.assertEquals(List.of(), zipSpans(text, false), text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Ship to Apt. 90210                 | 90210",
            "It is in Beverly Hills.90210       | 90210",
            "Version 2. 90210 is the zip code   | 90210",
            "The zip code is 90210.             | 90210",
            "Zip codes 90210.5 and so on        | 90210",
            // A ZIP code next to a decimal, or after a digit and a space, is still found.
            "Zip 90210 and ratio 3.14159        | 90210",
            "The codes 90210.12345 are listed   | 90210",
            "Ship to Unit 4 90210               | 90210",
    })
    void aZipCodeNextToAPeriodWithNoDigitBeforeItIsFound(final String text, final String zip) throws Exception {
        for(final boolean requireDelimiter : new boolean[] {true, false}) {
            final List<Span> spans = zipSpans(text, requireDelimiter);
            Assertions.assertEquals(1, spans.size(), text + " " + spans);
            Assertions.assertEquals(zip, spans.get(0).getText(), text);
            Assertions.assertEquals(text.indexOf(zip), spans.get(0).getCharacterStart(), text);
            Assertions.assertEquals(FilterType.ZIP_CODE, spans.get(0).getFilterType(), text);
        }
    }

}
