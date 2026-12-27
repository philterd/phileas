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
import ai.philterd.phileas.services.filters.regex.PhoneNumberExtensionFilter;
import ai.philterd.phileas.services.strategies.rules.PhoneNumberExtensionFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/** The forms of an extension. https://github.com/philterd/phileas/issues/621 */
public class PhoneNumberExtensionFormsTest extends AbstractFilterTest {

    private List<Span> spans(final String input) throws Exception {
        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberExtensionFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
        return new PhoneNumberExtensionFilter(filterConfiguration)
                .filter(contextService, getPolicy(), "context", PIECE, input).getSpans();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "call 555-0100 ext. 1234 today | ext. 1234",
            "call 555-0100 x1234 today | x1234",
            "call 555-0100 ext: 1234 today | ext: 1234",
            "call 555-0100 Ext.: 1234 today | Ext.: 1234",
            "call 555-0100 extn. 1234 today | extn. 1234",
            "call 555-0100 extension: 1234 today | extension: 1234",
            "call 555-0100 ext#1234 today | ext#1234",
            "call 555-0100 EXT 1234 today | EXT 1234",
            "call 555-0100 ext1234 today | ext1234",
            "reach me at extension 7. | extension 7",
            "call 555-0100, ext. 1234, today | ext. 1234",
            "call 555-0100-ext.1234 today | ext.1234",
            "call 555-0100 ext:7 today | ext:7",
            // More than six digits after an x, as before.
            "call 555-0100 x1234567 today | x1234567"
    })
    void detects(final String input, final String expected) throws Exception {
        final List<Span> spans = spans(input);
        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(expected, spans.get(0).getText());
        Assertions.assertEquals(FilterType.PHONE_NUMBER_EXTENSION, spans.get(0).getFilterType());
        Assertions.assertEquals(input.indexOf(expected), spans.get(0).getCharacterStart());
        Assertions.assertEquals(input.indexOf(expected) + expected.length(), spans.get(0).getCharacterEnd());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "the next 1234 steps",
            "text 1234 to vote",
            "PO box 1234",
            "a 6x4 board",
            "take 2 x 500 mg daily",
            "a 1920 x 1080 screen",
            "at x: 100, y: 200",
            "call 555-0100 x 1234 today",
            "the X1234 model",
            "ext. 1234567",
            "ext.\n1234",
            "an extension of 30 days",
            "ext. A1234",
            // Digits that go on after punctuation are another value, and are not cut in the middle.
            "extension 555-123-4567",
            "extension 555.123.4567",
            "extension 12/31/2026",
            "extension 123-45-6789",
            "extension 2.5",
            "extension 1,250",
            "extension 10:30",
            // File systems, and the end of a longer name.
            "format it as ext4",
            "an ext3 disk",
            "connect to host-ext:8080",
            "connect to host1-ext:8080",
            "file.ext 12"
    })
    void doesNotDetect(final String input) throws Exception {
        Assertions.assertEquals(List.of(), spans(input));
    }

}
