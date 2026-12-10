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
import ai.philterd.phileas.services.filters.regex.CreditCardFilter;
import ai.philterd.phileas.services.strategies.rules.CreditCardFilterStrategy;
import ai.philterd.phileas.utils.LuhnCheck;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class CreditCardFilterTest extends AbstractFilterTest {
    
    @Test
    public void filterCreditCardOnlyValid() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CreditCardFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final CreditCardFilter filter = new CreditCardFilter(filterConfiguration, true, false, true);

        // VISA

        Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4532613702852251 visa.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));
        Assertions.assertEquals("4532613702852251", filtered.getSpans().get(0).getText());

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4556662764258031");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4929081870602661");
        Assertions.assertEquals(1, filtered.getSpans().size());

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4716-4366-8767-7438");
        Assertions.assertEquals(1, filtered.getSpans().size());

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4556 5849 8186 7933");
        Assertions.assertEquals(1, filtered.getSpans().size());

        // AMEX

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 376454057275914");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 37, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 346009657106278.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 37, FilterType.CREDIT_CARD));

        // MASTERCARD

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 5567408136464012");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 5100170632668801.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        // DISCOVER

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 6011485579364263");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 6011792597726344.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

    }


    @Test
    public void filterCreditCardValidAndInvalid() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CreditCardFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final CreditCardFilter filter = new CreditCardFilter(filterConfiguration, false, false, true);

        // VISA

        Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 1234567812345678 visa.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 0000000000000000");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 9876543219876543");
        Assertions.assertEquals(1, filtered.getSpans().size());

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 9876-5432-1987-6543");
        Assertions.assertEquals(1, filtered.getSpans().size());

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4556 6627 6425 8000");
        Assertions.assertEquals(1, filtered.getSpans().size());

        // AMEX

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 376454057005914");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 37, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 346119657106278.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 37, FilterType.CREDIT_CARD));

        // MASTERCARD

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 5567408136464000");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 5100170632668000.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        // DISCOVER

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 6011485579364000");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 6011792597726000.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

    }

    @Test
    public void filterCreditCardBorderedByDashes() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CreditCardFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final CreditCardFilter filter = new CreditCardFilter(filterConfiguration, false, false, true);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 1234567812345678- visa.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals(0.6, filtered.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));

        final Filtered filtered2 = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is -1234567812345678 visa.");
        Assertions.assertEquals(1, filtered2.getSpans().size());
        Assertions.assertEquals(0.6, filtered2.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered2.getSpans().get(0), 23, 39, FilterType.CREDIT_CARD));

        final Filtered filtered3 = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is -1234567812345678- visa.");
        Assertions.assertEquals(1, filtered3.getSpans().size());
        Assertions.assertEquals(0.5, filtered3.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered3.getSpans().get(0), 23, 39, FilterType.CREDIT_CARD));

        final Filtered filtered4 = filter.filter(contextService, getPolicy(), "context", PIECE, "1234567812345678- visa.");
        Assertions.assertEquals(1, filtered4.getSpans().size());
        Assertions.assertEquals(0.6, filtered4.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered4.getSpans().get(0), 0, 16, FilterType.CREDIT_CARD));

        final Filtered filtered5 = filter.filter(contextService, getPolicy(), "context", PIECE, "-1234567812345678");
        Assertions.assertEquals(1, filtered5.getSpans().size());
        Assertions.assertEquals(0.6, filtered5.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered5.getSpans().get(0), 1, 17, FilterType.CREDIT_CARD));

        final Filtered filtered6 = filter.filter(contextService, getPolicy(), "context", PIECE, "-1234567812345678-");
        Assertions.assertEquals(1, filtered6.getSpans().size());
        Assertions.assertEquals(0.5, filtered6.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered6.getSpans().get(0), 1, 17, FilterType.CREDIT_CARD));
    }

    @Test
    public void filterCreditCardPrecedingDigits() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CreditCardFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final CreditCardFilter filter = new CreditCardFilter(filterConfiguration, true, false, false);

        Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "00752457000200000007230041111111111111116");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals(0.7, filtered.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 24, 40, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "0075245700020000000133004111-1111-1111-11116");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals(0.7, filtered.getSpans().get(0).getConfidence(), 0.01);
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 24, 43, FilterType.CREDIT_CARD));

        filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4111111111111111 visa.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals(0.9, filtered.getSpans().get(0).getConfidence(), 0.01);
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 22, 38, FilterType.CREDIT_CARD));
    }

    @Test
    public void filterWithCandidates1() throws Exception {

        final List<String> candidates = List.of("candidate1", "candidate2");

        final CreditCardFilterStrategy creditCardFilterStrategy = new CreditCardFilterStrategy();
        creditCardFilterStrategy.setStrategy(RANDOM_REPLACE);
        creditCardFilterStrategy.setAnonymizationCandidates(candidates);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(creditCardFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final CreditCardFilter filter = new CreditCardFilter(filterConfiguration, true, false, true);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the payment method is 4532613702852251 visa.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(candidates.contains(filtered.getSpans().get(0).getReplacement()));

    }


    /** The text of each span the filter finds. */
    private List<String> find(final boolean onlyValid, final boolean ignoreUnixTimestamps, final boolean onlyWordBoundaries,
                              final String input) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CreditCardFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        return new CreditCardFilter(filterConfiguration, onlyValid, ignoreUnixTimestamps, onlyWordBoundaries)
                .filter(contextService, getPolicy(), "context", PIECE, input)
                .getSpans().stream().map(Span::getText).toList();

    }

    // Invented numbers that pass the Luhn check, at the edges of each network's ranges and lengths.
    @ParameterizedTest
    @ValueSource(strings = {
            // Discover
            "6440000000000005", "6499999999999996", "6500000000000000003", "60110000000000001",
            // Mir
            "2200000000000004", "2204999999999991", "2200000000000000004",
            // Maestro
            "675900000000", "501800000009", "5020000000003", "50380000000005", "589300000000003", "6304000000000000",
            "63900000000000009", "670000000000000000", "6799990100000000019",
            // RuPay
            "6080000000000000", "5080000000000002", "8100000000000002", "8200000000000001",
            // Diners Club
            "39000000000005", "30950000000000", "3600000000000000004",
            // UnionPay
            "6200000000000005", "6211111111111111116",
            // Visa and JCB
            "4111111111111111110", "3530111333300000", "3530000000000000003"})
    public void filterCreditCardOfEachNetwork(final String card) throws Exception {
        Assertions.assertTrue(LuhnCheck.isValid(card));
        Assertions.assertEquals(List.of(card), find(true, false, true, "Paid with " + card + " today."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Fails the Luhn check.
            "6440000000000001", "2200000000000001", "675900000001", "6080000000000001", "39000000000001",
            "6200000000000001", "4111111111111111111",
            // Passes the Luhn check, but is outside the network's ranges or lengths.
            "6430000000000007", "2205000000000009", "41111111111111113", "62000000000005", "50800000000000007",
            // 11 and 20 digits.
            "67590000005", "41111111111111111107"})
    public void filterNumberThatIsNotACreditCard(final String number) throws Exception {
        Assertions.assertEquals(List.of(), find(true, false, true, "Paid with " + number + " today."));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "4111 1111 1111 1111 110", "4111-1111-1111-1111-110", "6211 1111 1111 1111 116", "621111 1111111111116",
            "6 2 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 1 6", "6759 0000 0000", "6763-0000-00007", "6200 0000 0000 0005",
            "3600-000000-0008", "4111 1111 1111 1111"})
    public void filterCreditCardWithSeparators(final String card) throws Exception {
        Assertions.assertEquals(List.of(card), find(true, false, true, "Paid with " + card + " today."));
    }

    // The digits next to a card are not taken as part of it, so they do not keep it from being detected.
    @ParameterizedTest
    @CsvSource({
            "4111 1111 1111 1111, 123", "4111 1111 1111 1111, 1227", "4111 1111 1111 1111, 12/27 123",
            "4111111111111111, 12/27", "4111-1111-1111-1111, 123", "3782 822463 10005, 1234", "36000000000008, 12/27",
            "6200 0000 0000 0005, 12/27", "6211111111111111116, 12/27", "6211 1111 1111 1111 116, 12/27",
            "675900000000, 12/27", "60110000000000001, 12/27"})
    public void filterCreditCardBeforeAnExpirationDateOrSecurityCode(final String card, final String after) throws Exception {
        Assertions.assertEquals(List.of(card), find(true, false, true, "Paid with " + card + " " + after + " today."));
    }

    @Test
    public void filterTwoCreditCardsSideBySide() throws Exception {
        Assertions.assertEquals(List.of("4111 1111 1111 1111", "6200 0000 0000 0005"),
                find(true, false, true, "4111 1111 1111 1111 6200 0000 0000 0005"));
    }

    // The first 16 digits pass the checks for Visa, but end in the middle of the second phone number.
    @Test
    public void filterPhoneNumbersSideBySide() throws Exception {
        Assertions.assertEquals(List.of(), find(true, false, true, "Call 404-555-0105 404-555-0199 today."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456789012", "1234 5678 9012", "1234567890123456789", "1234-5678-9012-3456-789"})
    public void filterInvalidCreditCardOf12Or19Digits(final String number) throws Exception {
        Assertions.assertEquals(List.of(), find(true, false, true, "the payment method is " + number + "."));
        Assertions.assertEquals(List.of(number), find(false, false, true, "the payment method is " + number + "."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1730000000000", "1730000000000 200", "1730000000000 200 15"})
    public void filterUnixTimestampBeforeOtherNumbers(final String log) throws Exception {
        Assertions.assertEquals(List.of(), find(false, true, true, "at " + log + " ms"));
    }

    @Test
    public void filterLongCreditCardWithoutWordBoundaries() throws Exception {
        Assertions.assertEquals(List.of("4111111111111111110"), find(true, false, false, "card 4111111111111111110."));
    }

}
