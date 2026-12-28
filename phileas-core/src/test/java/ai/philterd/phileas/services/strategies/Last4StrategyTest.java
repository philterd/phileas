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
package ai.philterd.phileas.services.strategies;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.strategies.rules.IdentifierFilterStrategy;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Properties;

/**
 * LAST_4 keeps the last four letters or digits, not counting separators.
 * https://github.com/philterd/phileas/issues/673
 */
class Last4StrategyTest {

    private static String filter(final String filter, final String strategies, final String input) throws Exception {
        final Policy policy = new Gson().fromJson("{\"identifiers\": {\"" + filter + "\": {\"" + strategies
                + "\": [{\"strategy\": \"LAST_4\"}]}}}", Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", input).getFilteredText();
    }

    private static Replacement last4(final String token) throws Exception {
        final AbstractFilterStrategy strategy = new IdentifierFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.LAST_4);
        return strategy.getReplacement(new DefaultContextService(), "name", "context", token, new String[0],
                new Crypto(), new FPE(), null, null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ibanCode | IBAN GB82 WEST 1234 5698 7654 32 | IBAN 5432",
            "ibanCode | IBAN GB82WEST12345698765432 | IBAN 5432",
            "ibanCode | IBAN DE89 3704 0044 0532 0130 00 | IBAN 3000",
            "ibanCode | IBAN DE89370400440532013000 | IBAN 3000",
            "ssn | SSN 123-45-6789 | SSN 6789",
            "ssn | SSN 123456789 | SSN 6789",
            "ssn | SSN 5 1 2 4 8 7 3 2 9 | SSN 7329",
            "ein | EIN 12-3456789 | EIN 6789",
            "itin | ITIN 912-70-1234 | ITIN 1234",
            "creditCard | Card 4111 1111 1111 1111 | Card 1111",
            "creditCard | Card 4111111111111111 | Card 1111"
    })
    void keepsTheSameLastFourWithAndWithoutSeparators(final String filter, final String input, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(filter, filter + "FilterStrategies", input));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12-34-56-78 | 5678",
            "12.34.56.78 | 5678",
            "1234567-8 | 5678",
            "AB-123-C-45 | 3C45",
            "12345678- | 5678",
            "12345 | 2345"
    })
    void leavesOutSeparators(final String token, final String expected) throws Exception {
        final Replacement replacement = last4(token);
        Assertions.assertEquals(expected, replacement.getReplacement());
        Assertions.assertEquals(AbstractFilterStrategy.LAST_4, replacement.getStrategy());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234", "12-34", "1 2 3 4", "123", "7", "--", "AB-12-C-3", "ABCDEF12", "abcd", "a-b"})
    void redactsAValueOfFourOrFewer(final String token) throws Exception {
        final Replacement replacement = last4(token);
        Assertions.assertEquals("{{{REDACTED-id}}}", replacement.getReplacement());
        Assertions.assertEquals(AbstractFilterStrategy.REDACT, replacement.getStrategy());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "currency | currencyFilterStrategies | Paid $1,234.56 today | Paid 3456 today",
            "currency | currencyFilterStrategies | Paid $5.00 today | Paid {{{REDACTED-currency}}} today",
            "emailAddress | emailAddressFilterStrategies | Write to jane.doe@example.com now | Write to ecom now",
            "emailAddress | emailAddressFilterStrategies | Write to a@b.co now | Write to {{{REDACTED-email-address}}} now",
            "emailAddress | emailAddressFilterStrategies | Write to jane.doe2@example.com now | Write to {{{REDACTED-email-address}}} now"
    })
    void appliesToOtherFilters(final String filter, final String strategies, final String input, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(filter, strategies, input));
    }

    // https://github.com/philterd/phileas/issues/681
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "age | Seen at age 39 today | Seen at {{{REDACTED-age}}} today",
            "age | Seen at ages 39-41 today | Seen at {{{REDACTED-age}}} today",
            "currency | Paid USD 12.50 today | Paid {{{REDACTED-currency}}} today",
            "currency | Paid USD 1,234.56 today | Paid 3456 today",
            "phoneNumberExtension | dial x1234 now | dial {{{REDACTED-phone-number-extension}}} now",
            "phoneNumberExtension | dial x12345 now | dial 2345 now"
    })
    void doesNotCountLettersMatchedWithTheDigits(final String filter, final String input, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(filter, filter + "FilterStrategies", input));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Mu\u00F1oz | u\u00F1oz",                    // one character for the n and its tilde
            "Mun\u0303oz | un\u0303oz",                  // the tilde as a combining mark
            "\u0928\u0930\u0947\u0902\u0926\u094D\u0930 \u092E\u094B\u0926\u0940 | \u0926\u094D\u0930\u092E\u094B\u0926\u0940"
    })
    void keepsCombiningMarksWithTheirLetters(final String token, final String expected) throws Exception {
        Assertions.assertEquals(expected, last4(token).getReplacement());
    }

    @Test
    void doesNotSplitACharacterOutsideTheBasicPlane() throws Exception {
        // Mathematical digits, two chars each.
        final String digits = new String(Character.toChars(0x1D7CF)).repeat(5);
        Assertions.assertEquals(digits.substring(2), last4(digits).getReplacement());
    }

}
