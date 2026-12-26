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
import ai.philterd.phileas.services.filters.regex.StreetAddressFilter;
import ai.philterd.phileas.services.strategies.rules.StreetAddressFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

/**
 * Whether a street address span takes the period after its street type: the period after an abbreviation is part of
 * the word, and the period after a full word ends the sentence. See issue #658.
 */
class StreetAddressPeriodTest extends AbstractFilterTest {

    private List<Span> addressSpans(final String text) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new StreetAddressFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new StreetAddressFilter(configuration).filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private void assertAddress(final String text, final String expected) throws Exception {
        final List<Span> spans = addressSpans(text);
        Assertions.assertEquals(1, spans.size(), text + " " + spans);
        final Span span = spans.get(0);
        final int start = text.indexOf(expected);
        Assertions.assertEquals(expected, span.getText(), text);
        Assertions.assertEquals(start, span.getCharacterStart(), text);
        Assertions.assertEquals(start + expected.length(), span.getCharacterEnd(), text);
        Assertions.assertEquals(FilterType.STREET_ADDRESS, span.getFilterType(), text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Please use 123 Main Street.                 | 123 Main Street",
            "Please use 1600 North Elm Road.             | 1600 North Elm Road",
            "Please use 77 Lakeview Avenue. Thank you.   | 77 Lakeview Avenue",
            "Please use 123 Main Street NW.              | 123 Main Street NW",
            "Please use 9 Pine Way.\\nThanks             | 9 Pine Way",
            // A sentence that starts with a directional or a unit word is not part of the address.
            "Go to 123 Main Street. East of there.      | 123 Main Street",
            "Go to 123 Main Street. Unit tests pass.    | 123 Main Street",
            "Go to 123 Main Street. Room for all.       | 123 Main Street",
            "Go to 123 Main Street. Steve lives there.  | 123 Main Street",
            "Go to 123 Main Street. NW corner.          | 123 Main Street",
    })
    void aFullStreetTypeDoesNotTakeTheSentencePeriod(final String text, final String expected) throws Exception {
        assertAddress(unescape(text), expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // At the end of a sentence, the period is both the abbreviation's and the sentence's, and is kept.
            "Please use 4567 Oak Ave.                    | 4567 Oak Ave.",
            "Please use 291 6th Dr. Thank you.           | 291 6th Dr.",
            // In the middle of a sentence it is the abbreviation's alone.
            "Mail it to 4567 Oak Ave. by Friday.         | 4567 Oak Ave.",
            "Mail it to 656 S. Inverness St., Denver.    | 656 S. Inverness St.",
            "Mail it to 12 Elm Rd. NE by Friday.         | 12 Elm Rd. NE",
    })
    void anAbbreviatedStreetTypeKeepsItsPeriod(final String text, final String expected) throws Exception {
        assertAddress(text, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Send it to 123 Main Street. Apt 4B         | 123 Main Street. Apt 4B",
            "Send it to 123 Main Street. #12            | 123 Main Street. #12",
            "Send it to 123 Main Street. Suite 100      | 123 Main Street. Suite 100",
            // A unit alone on the next line.
            "Ship to:\\n123 Main Street.\\nApt 4B\\nBoston  | 123 Main Street.\\nApt 4B",
            "Ship to:\\n123 Main Street.\\r\\n#12\\nBoston  | 123 Main Street.\\r\\n#12",
    })
    void aPeriodAfterAFullStreetTypeIsKeptWhenAUnitFollows(final String text, final String expected) throws Exception {
        assertAddress(unescape(text), unescape(expected));
    }

    private static String unescape(final String text) {
        return text.replace("\\r", "\r").replace("\\n", "\n");
    }

}
