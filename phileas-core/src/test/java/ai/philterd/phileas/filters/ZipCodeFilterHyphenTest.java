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

import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.services.filters.regex.ZipCodeFilter;
import ai.philterd.phileas.services.strategies.rules.ZipCodeFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * A ZIP+4 code whose extension follows a hyphen other than the ASCII one is one span, so the extension is not
 * left in the output. See issue #613.
 */
public class ZipCodeFilterHyphenTest extends AbstractFilterTest {

    // U+2010, U+2011, U+2012, U+2212, the soft hyphen, the small and fullwidth hyphen-minus, and the en dash.
    private static final String[] HYPHENS = {
            "‐", "‑", "‒", "−", "­", "﹣", "－", "–"
    };

    private Filtered filter(final boolean requireDelimiter, final String input) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new ZipCodeFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final ZipCodeFilter filter = new ZipCodeFilter(filterConfiguration, requireDelimiter, false);
        return filter.filter(contextService, getPolicy(), "context", PIECE, input);

    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void zipPlusFourWithAnyHyphenIsOneSpan(final boolean requireDelimiter) throws Exception {

        for (final String hyphen : HYPHENS) {

            final String zipCode = "02116" + hyphen + "1234";
            final Filtered filtered = filter(requireDelimiter, "lives at " + zipCode + " now");

            Assertions.assertEquals(1, filtered.getSpans().size(), zipCode);
            Assertions.assertEquals(zipCode, filtered.getSpans().get(0).getText(),
                    String.format("U+%04X", (int) hyphen.charAt(0)));
            Assertions.assertEquals(9, filtered.getSpans().get(0).getCharacterStart());

        }

    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void asciiHyphenAndFiveDigitsAreUnchanged(final boolean requireDelimiter) throws Exception {

        Filtered filtered = filter(requireDelimiter, "lives at 02116-1234 now");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("02116-1234", filtered.getSpans().get(0).getText());

        filtered = filter(requireDelimiter, "lives at 02116 now");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("02116", filtered.getSpans().get(0).getText());

    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void rangeWithAnyHyphenIsStillTwoSpans(final boolean requireDelimiter) throws Exception {

        for (final String hyphen : HYPHENS) {

            final Filtered filtered = filter(requireDelimiter, "lives at 02116" + hyphen + "02118 now");

            Assertions.assertEquals(2, filtered.getSpans().size(), String.format("U+%04X", (int) hyphen.charAt(0)));
            Assertions.assertEquals("02116", filtered.getSpans().get(0).getText());
            Assertions.assertEquals("02118", filtered.getSpans().get(1).getText());

        }

    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void numberAfterASpaceIsNotTakenAsTheExtension(final boolean requireDelimiter) throws Exception {

        // A ZIP+4 code is written with a hyphen. Four digits after a space are more often another number, such
        // as a year or a count, so they are not taken into the span.
        final Filtered filtered = filter(requireDelimiter, "Boston, MA 02116 2024 census");

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("02116", filtered.getSpans().get(0).getText());

    }

}
