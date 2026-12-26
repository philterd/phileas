/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.IbanCodeFilter;
import ai.philterd.phileas.services.strategies.rules.IbanCodeFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class IbanCodeFilterTest extends AbstractFilterTest {

    private Filter getFilter(boolean validate, boolean allowSpaces) {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new IbanCodeFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        return new IbanCodeFilter(filterConfiguration, validate, allowSpaces);

    }

    @Test
    public void filter1() throws Exception {

        final Filter filter = getFilter(true, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of GB33BUKB20201555555555 ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 13, 35, FilterType.IBAN_CODE));
        Assertions.assertEquals("{{{REDACTED-iban-code}}}", filtered.getSpans().get(0).getReplacement());
        Assertions.assertEquals("GB33BUKB20201555555555", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filter2() throws Exception {

        final Filter filter = getFilter(false, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of GB15MIDL40051512345678 ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 13, 35, FilterType.IBAN_CODE));
        Assertions.assertEquals("{{{REDACTED-iban-code}}}", filtered.getSpans().get(0).getReplacement());
        Assertions.assertEquals("GB15MIDL40051512345678", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filter3() throws Exception {

        final Filter filter = getFilter(true, true);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of GB15 MIDL 4005 1512 3456 78 ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 13, 40, FilterType.IBAN_CODE));
        Assertions.assertEquals("{{{REDACTED-iban-code}}}", filtered.getSpans().get(0).getReplacement());
        Assertions.assertEquals("GB15 MIDL 4005 1512 3456 78", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filter4() throws Exception {

        final Filter filter = getFilter(false, true);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of GB15 MIDL 4005 1512 3456 zz ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());

    }

    @Test
    public void invalidIbanCode() throws Exception {

        final Filter filter = getFilter(true, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of AV01AZ ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void invalidButNoValidation() throws Exception {

        final Filter filter = getFilter(false, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of AV01AZ ok?");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());

    }

    @Test
    public void filterWithCandidates1() throws Exception {

        final List<String> candidates = List.of("candidate1", "candidate2");

        final IbanCodeFilterStrategy ibanCodeFilterStrategy = new IbanCodeFilterStrategy();
        ibanCodeFilterStrategy.setStrategy(RANDOM_REPLACE);
        ibanCodeFilterStrategy.setAnonymizationCandidates(candidates);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(ibanCodeFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final IbanCodeFilter filter = new IbanCodeFilter(filterConfiguration, true, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "bank code of GB33BUKB20201555555555 ok?");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(candidates.contains(filtered.getSpans().get(0).getReplacement()));

    }

    private List<String> spanTexts(final boolean validate, final boolean allowSpaces, final String text) throws Exception {
        return getFilter(validate, allowSpaces).filter(contextService, getPolicy(), "context", PIECE, text)
                .getSpans().stream().map(Span::getText).toList();
    }

    // https://github.com/philterd/phileas/issues/614: IBANs run from 15 to 34 characters, and the
    // printed form splits them into groups of four with a last group of one to four characters.
    @ParameterizedTest
    @ValueSource(strings = {
            "DE27 1002 0030 0012 3456 78",
            "GB42 TEST 4005 1531 9268 19",
            "CH03 0070 0110 0001 2345 6",
            "FR95 3000 6000 0100 0123 456X 789",
            "IT07 X054 2811 1010 0000 0654 321",
            "ES60 0049 1500 0512 3456 7892",
            "PL34 1090 1014 0000 0712 1981 2875",
            "NL13 TEST 0123 4567 89",
            "BE53 1234 5678 9012",
            "NO28 1234 5678 901",
            "RO40 TEST 1B31 0075 9384 0000",
            "LC72 TEST 0001 0001 0012 0012 0002 3015",
            "RU30 0445 2522 5408 1781 0538 0913 1041 8"
    })
    public void anIbanOfEveryLengthIsDetected(final String spaced) throws Exception {

        final String compact = spaced.replace(" ", "");

        // allowSpaces on, the default: compact and printed in groups of four.
        Assertions.assertEquals(List.of(compact), spanTexts(true, true, "pay to " + compact + " today"), compact);
        Assertions.assertEquals(List.of(spaced), spanTexts(true, true, "pay to " + spaced + " today"), spaced);

        // allowSpaces off: compact only.
        Assertions.assertEquals(List.of(compact), spanTexts(true, false, "pay to " + compact + " today"), compact);
        Assertions.assertEquals(List.of(), spanTexts(true, false, "pay to " + spaced + " today"), spaced);

    }

    @ParameterizedTest
    @ValueSource(strings = {
            "pay to DE28100200300012345678 today",
            "pay to DE28 1002 0030 0012 3456 78 today",
            "pay to DE271002003000123456789 today",
            "pay to BE53 1234 5678 9013 today"
    })
    public void aValueThatFailsValidationIsNotDetected(final String text) throws Exception {
        Assertions.assertEquals(List.of(), spanTexts(true, true, text), text);
    }

    // A printed IBAN is followed by a word or another group of characters. The span takes only as many
    // characters as the country's IBAN has.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "pay to DE27 1002 0030 0012 3456 78 99 today      | DE27 1002 0030 0012 3456 78",
            "pay to BE53 1234 5678 9012 and keep the receipt  | BE53 1234 5678 9012",
            "pay to BE53 1234 5678 9012 3456 today            | BE53 1234 5678 9012",
            "pay to NO28 1234 5678 901 on Monday              | NO28 1234 5678 901",
            "pay to CH03 0070 0110 0001 2345 6 A              | CH03 0070 0110 0001 2345 6"
    })
    public void aPrintedIbanEndsAtItsCountrysLength(final String text, final String expected) throws Exception {
        Assertions.assertEquals(List.of(expected), spanTexts(true, true, text), text);
        Assertions.assertEquals(List.of(expected), spanTexts(false, true, text), text);
    }

    // Letters in an IBAN are upper case, but one written in lower case is still the account number.
    @ParameterizedTest
    @ValueSource(strings = {
            "de27100200300012345678",
            "fr95 3000 6000 0100 0123 456x 789"
    })
    public void anIbanInLowerCaseIsDetected(final String iban) throws Exception {
        Assertions.assertEquals(List.of(iban), spanTexts(true, true, "pay to " + iban + " today"), iban);
    }

    // No IBAN is shorter than 15 characters, so with allowSpaces on, shorter values that start with two
    // letters and two digits are not candidates, even when onlyValidIBANCodes is off and nothing validates them.
    @ParameterizedTest
    @ValueSource(strings = {
            "results for FY2024Q3 were filed",
            "order AB12C shipped",
            "ship to CA90210 today",
            "part DE2024 is in stock",
            "pay to DE271002 0030 0012 3456 7 today"
    })
    public void aValueShorterThanAnyIbanIsNotDetected(final String text) throws Exception {
        Assertions.assertEquals(List.of(), spanTexts(false, true, text), text);
    }

}