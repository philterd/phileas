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

import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.TrackingNumberFilter;
import ai.philterd.phileas.services.strategies.rules.TrackingNumberFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * Tracking numbers written in the groups carriers print, with the default allowSpaces of false.
 */
public class TrackingNumberPrintedFormTest extends AbstractFilterTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "tracking number 1Z 999 AA1 01 2345 6784 shipped     | 1Z 999 AA1 01 2345 6784     | ups",
            "tracking number 9400 1000 0000 0000 0000 00 shipped | 9400 1000 0000 0000 0000 00 | usps",
            "tracking number 9400 1000 0000 0000 0000 shipped    | 9400 1000 0000 0000 0000    | usps",
            "tracking number 1234 5678 9012 shipped              | 1234 5678 9012              | fedex",
            "tracking number 1Z999AA10123456784 shipped          | 1Z999AA10123456784          | ups",
            "tracking number 9400100000000000000000 shipped      | 9400100000000000000000      | fedex",
            "1z 999 aa1 01 2345 6784 was the shipment            | 1z 999 aa1 01 2345 6784     | ups",
            "Tracking: 1234 5678 9012.                           | 1234 5678 9012              | fedex",
    })
    void printedFormIsDetectedWhole(final String input, final String expected, final String carrier) throws Exception {

        final List<Span> spans = filter(input);

        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(expected, spans.get(0).getText());
        Assertions.assertEquals(input.indexOf(expected), spans.get(0).getCharacterStart());
        Assertions.assertEquals(input.indexOf(expected) + expected.length(), spans.get(0).getCharacterEnd());
        Assertions.assertEquals(carrier, spans.get(0).getClassification());

    }

    // Without a contextual term near it, a printed UPS or FedEx form is not detected.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "call 1234 5678 9012 now",
            "the years 2019 2020 2021 were busy",
            "reference 1Z 999 AA1 01 2345 6784 on file",
    })
    void printedFormNeedsAContextualTerm(final String input) throws Exception {

        Assertions.assertEquals(List.of(), filter(input));

    }

    // A printed USPS form, with its 92 to 95 prefix and exact length, is detected whole without a
    // contextual term, as the 20-digit form was before printed forms were added.
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "reference 9400 1000 0000 0000 0000 00 on file | 9400 1000 0000 0000 0000 00",
            "reference 9400 1000 0000 0000 0000 on file    | 9400 1000 0000 0000 0000",
            "Ship 9400 1000 0000 0000 0000 today           | 9400 1000 0000 0000 0000",
            "USPS 9400 1000 0000 0000 0000.                | 9400 1000 0000 0000 0000",
    })
    void printedUspsFormNeedsNoContextualTerm(final String input, final String expected) throws Exception {

        final List<Span> spans = filter(input);

        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(expected, spans.get(0).getText());
        Assertions.assertEquals("usps", spans.get(0).getClassification());

    }

    // Without a contextual term, a USPS-prefixed number inside a longer grouped number is not detected either.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "reference 9400 1000 0000 0000 0000 0000 on file",
            "reference 9400 1000 0000 0000 0000 00 12 on file",
            "reference 1111 9400 1000 0000 0000 0000 on file",
    })
    void printedUspsFormInsideALongerNumberIsNotDetected(final String input) throws Exception {

        Assertions.assertEquals(List.of(), filter(input));

    }

    // A printed form inside a longer grouped number is not detected, so no match ends before the
    // number's last group or starts after its first.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "tracking number 1234 5678 9012 3456 shipped",
            "tracking number 1111 1234 5678 9012 shipped",
            "tracking number 9400 1000 0000 0000 0000 0000 shipped",
            "tracking number 9400 1000 0000 0000 0000 00 12 shipped",
            "tracking number 1Z 999 AA1 01 2345 6784 9 shipped",
            "tracking number 5 1Z 999 AA1 01 2345 6784 shipped",
    })
    void noMatchEndsBeforeTheLastGroup(final String input) throws Exception {

        Assertions.assertEquals(List.of(), filter(input));

    }

    private List<Span> filter(final String input) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new TrackingNumberFilterStrategy()))
                .withWindowSize(5)
                .build();

        final TrackingNumberFilter filter = new TrackingNumberFilter(filterConfiguration, true, true, true);

        return filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans();

    }

}
