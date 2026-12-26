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
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.services.filters.regex.PassportNumberFilter;
import ai.philterd.phileas.services.strategies.rules.PassportNumberFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class PassportNumberFilterTest extends AbstractFilterTest {

    @Test
    public void filter1() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the passport number is 036001231.");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 23, 32, FilterType.PASSPORT_NUMBER));
        Assertions.assertEquals("{{{REDACTED-passport-number}}}", filtered.getSpans().get(0).getReplacement());
        Assertions.assertEquals("036001231", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("US", filtered.getSpans().get(0).getClassification());

    }

    @Test
    public void filterAllNumeric() throws Exception {

        // A bare all-numeric 9-digit US passport book number is detected. This number's leading
        // digits ("22") are not one of the specific passport prefixes above, so it is caught only by
        // the all-numeric pattern.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the passport number is 223456789.");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 23, 32, FilterType.PASSPORT_NUMBER));
        Assertions.assertEquals("223456789", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("US", filtered.getSpans().get(0).getClassification());

    }

    @Test
    public void filterPrefixNumberWithoutCueWord() throws Exception {

        // A prefix pattern matches any 6 to 10 character token that starts with its digits, such as an order
        // or invoice number, so the token is identified only after the word "passport".

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered order = filter.filter(contextService, getPolicy(), "context", PIECE, "Order 2012345 shipped");

        showSpans(order.getSpans());

        Assertions.assertEquals(0, order.getSpans().size());

        final Filtered invoice = filter.filter(contextService, getPolicy(), "context", PIECE, "Invoice 0112345678 paid");

        showSpans(invoice.getSpans());

        Assertions.assertEquals(0, invoice.getSpans().size());

    }

    @Test
    public void filterPrefixNumberThatIsTheWholeInput() throws Exception {

        // A CSV field or a spreadsheet cell is detected on its own, so its column's header is not there to be the
        // cue word. A value that is the whole input is identified as it was before cue words were required.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered cell = filter.filter(contextService, getPolicy(), "context", PIECE, " 01234567 ");

        showSpans(cell.getSpans());

        Assertions.assertEquals(1, cell.getSpans().size());
        Assertions.assertEquals("01234567", cell.getSpans().get(0).getText());

        // Not when there is other text, which could have held a cue word.
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "Ref 01234567").getSpans().size());

    }

    @Test
    public void filterPrefixNumberAfterCueWord() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport no. 2012345");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 13, 20, FilterType.PASSPORT_NUMBER));
        Assertions.assertEquals("2012345", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("US", filtered.getSpans().get(0).getClassification());

    }

    @Test
    public void filterPrefixNumberCueWordOutsideWindow() throws Exception {

        // The cue word counts only within windowSize (3 here) tokens before the value.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered outside = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport on file. Order 2012345 shipped");

        showSpans(outside.getSpans());

        Assertions.assertEquals(0, outside.getSpans().size());

        final Filtered inside = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport on file: 2012345");

        showSpans(inside.getSpans());

        Assertions.assertEquals(1, inside.getSpans().size());
        Assertions.assertEquals("2012345", inside.getSpans().get(0).getText());

    }

    @Test
    public void filterPrefixNumberAfterHyphenatedCueWord() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered number = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport-number 2012345");
        showSpans(number.getSpans());
        Assertions.assertEquals(1, number.getSpans().size());
        Assertions.assertEquals("2012345", number.getSpans().get(0).getText());

        final Filtered no = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport-No: 2012345");
        showSpans(no.getSpans());
        Assertions.assertEquals(1, no.getSpans().size());

    }

    @Test
    public void filterPrefixNumberAfterStructuredKey() throws Exception {

        // Keys in JSON, CSV, and logs join the words, so they are cue words too.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        for (final String input : List.of("{\"passport_number\": \"2012345\"}", "passportNumber=2012345",
                "passport_no,2012345", "PassportNo: 2012345", "Passports 2012345", "{\"passportNumber\":\"20AB1234\"}")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            showSpans(filtered.getSpans());
            Assertions.assertEquals(1, filtered.getSpans().size(), input);
            Assertions.assertEquals(input.contains("20AB1234") ? "20AB1234" : "2012345", filtered.getSpans().get(0).getText(), input);
        }

        // A word that only begins with "passport" is not a cue word.
        final Filtered other = filter.filter(contextService, getPolicy(), "context", PIECE, "passportholder 2012345");
        showSpans(other.getSpans());
        Assertions.assertEquals(0, other.getSpans().size());

    }

    @Test
    public void filterNineDigitPrefixNumberWithoutCueWord() throws Exception {

        // A nine-digit number needs no cue word and keeps its own confidence, 0.55, even when its first two
        // digits are a prefix pattern, which would match it at 0.90.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Order 123456789 shipped");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("123456789", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("US", filtered.getSpans().get(0).getClassification());
        Assertions.assertEquals(0.55, filtered.getSpans().get(0).getConfidence(), 0.0001);

    }

    @Test
    public void filterNextGenerationNumberAfterCueWord() throws Exception {

        // The next generation U.S. passport book, issued since 2021, has a letter followed by eight digits.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Passport no. A12345678");

        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 13, 22, FilterType.PASSPORT_NUMBER));
        Assertions.assertEquals("A12345678", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("US", filtered.getSpans().get(0).getClassification());
        // 0.90 for the cue word, and the contextual term boost.
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence(), 0.0001);

        final Map<String, String> inputs = Map.of(
                "passport number Z98765432 issued 2024", "Z98765432",
                "{\"passport_number\": \"A12345678\"}", "A12345678",
                "passportNumber=C12345678", "C12345678",
                "Passport: a12345678", "a12345678");

        for (final Map.Entry<String, String> input : inputs.entrySet()) {
            final Filtered other = filter.filter(contextService, getPolicy(), "context", PIECE, input.getKey());
            showSpans(other.getSpans());
            Assertions.assertEquals(1, other.getSpans().size(), input.getKey());
            Assertions.assertEquals(input.getValue(), other.getSpans().get(0).getText(), input.getKey());
            Assertions.assertEquals("US", other.getSpans().get(0).getClassification(), input.getKey());
        }

    }

    @Test
    public void filterNextGenerationNumberWithoutCueWord() throws Exception {

        // A letter and eight digits is also the shape of order, account, and reference codes, so it counts only
        // after a passport cue word, as the prefix patterns do.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        for (final String input : List.of("Order A12345678 shipped", "Ref Z98765432", "registration A91234563 on file",
                "Passport on file. Order A12345678 shipped", "Order A12345678 shipped with the passport")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            showSpans(filtered.getSpans());
            Assertions.assertEquals(0, filtered.getSpans().size(), input);
        }

    }

    @Test
    public void filterNextGenerationNumberNeedsEightDigits() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        for (final String input : List.of("Passport A1234567", "Passport A123456789", "Passport AB12345678", "Passport A1234567B")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            showSpans(filtered.getSpans());
            Assertions.assertEquals(0, filtered.getSpans().size(), input);
        }

    }

    @Test
    public void filterNextGenerationNumberThatIsTheWholeInput() throws Exception {

        // As for the prefix patterns, a CSV field or a spreadsheet cell has no text around it to hold a cue word.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PassportNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered cell = filter.filter(contextService, getPolicy(), "context", PIECE, "A12345678");

        showSpans(cell.getSpans());

        Assertions.assertEquals(1, cell.getSpans().size());
        Assertions.assertEquals("A12345678", cell.getSpans().get(0).getText());

    }

    @Test
    public void filterWithCandidates1() throws Exception {

        final List<String> candidates = List.of("candidate1", "candidate2");

        final PassportNumberFilterStrategy passportNumberFilterStrategy = new PassportNumberFilterStrategy();
        passportNumberFilterStrategy.setStrategy(RANDOM_REPLACE);
        passportNumberFilterStrategy.setAnonymizationCandidates(candidates);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(passportNumberFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final PassportNumberFilter filter = new PassportNumberFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the passport number is 036001231.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(candidates.contains(filtered.getSpans().get(0).getReplacement()));

    }

}