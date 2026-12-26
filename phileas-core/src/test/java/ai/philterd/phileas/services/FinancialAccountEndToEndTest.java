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
package ai.philterd.phileas.services;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Comparator;
import java.util.Properties;
import java.util.stream.Collectors;

/** The financial account filter of a policy, alone and with the filters whose values can overlap an account number. */
public class FinancialAccountEndToEndTest {

    private static final String ALONE = "\"financialAccount\": {}";
    private static final String WITH_ROUTING = ALONE + ", \"bankRoutingNumber\": {}";
    private static final String WITH_OTHERS = WITH_ROUTING + """
            , "creditCard": {}, "ibanCode": {}, "ssn": {}, "itin": {}, "ein": {}, "canadaSin": {}, "phoneNumber": {},
            "date": {}, "zipCode": {}, "npi": {}, "medicalRecordNumber": {}, "healthPlanMemberId": {}
            """;

    private static TextFilterResult filter(final String identifiers, final String text) throws Exception {
        final Policy policy = new Gson().fromJson("{\"crypto\": {\"key\": \"9EE7A356FDFE43F069500B0086758346E66D8583E0CE1CFCA04E50F67ECCE5D1\", "
                + "\"iv\": \"B674D3B8F1C025AEFF8F6D5FA1AEAD3A\"}, "
                + "\"fpe\": {\"key\": \"2DE79D232DF5585D68CE47882AE256D6\", \"tweak\": \"CBD09280979564\"}, "
                + "\"hmac\": {\"key\": \"test-key\"}, \"identifiers\": {" + identifiers + "}}", Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text);
    }

    /** Each span as its type and its text, in order. */
    private static String found(final String identifiers, final String text) throws Exception {
        return filter(identifiers, text).getExplanation().appliedSpans().stream()
                .sorted(Comparator.comparingInt(Span::getCharacterStart))
                .map(span -> span.getFilterType().getType() + " " + span.getText())
                .collect(Collectors.joining("; "));
    }

    private static String strategy(final String strategy, final String extra) {
        return "\"financialAccount\": {\"financialAccountFilterStrategies\": [{\"strategy\": \"" + strategy + "\"" + extra + "}]}";
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "account 8841-22107                | 8841-22107",
            "Account No. 12345678              | 12345678",
            "Account number: 5555666677        | 5555666677",
            "Acct. #884122107                  | 884122107",
            "Acct#884122107                    | 884122107",
            "Acct-884122107                    | 884122107",
            "a/c 884122107                     | 884122107",
            "Loan No. 8841 22107               | 8841 22107",
            "Loan Number 8841 22107            | 8841 22107",
            "Loan #884122107                   | 884122107",
            "Account 123456                    | 123456",
            "Account 12345678901234567         | 12345678901234567"
    })
    void aNumberAfterACueWordIsFound(final String text, final String expected) throws Exception {
        Assertions.assertEquals("financial-account " + expected, found(ALONE, text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Reference 884122107",
            "884122107 is the account",
            "Accounting 884122107",
            "Account 12345",
            "Account 123456789012345678",
            "Account AB884122107",
            "Account 884122107AB",
            "Account AB-884122107",
            "Account one two three four five 884122107",
            "Account balance $1234567",
            "Account balance 1,234,567.89",
            "Account opened 01/02/2024 at 10:30"
    })
    void otherNumbersAreNotFound(final String text) throws Exception {
        Assertions.assertEquals("", found(ALONE, text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // A run of more than 17 digits is several numbers, whatever their spaces and hyphens.
            "account 884122107 5551234567      | financial-account 884122107; financial-account 5551234567",
            "account 8841-22107 5551234567     | financial-account 8841-22107; financial-account 5551234567",
            // Each number takes as many whole groups as fit, which may not be how the text divides them.
            "account 884122107 5551234567 8841-2210-7712 | financial-account 884122107; financial-account 5551234567 8841; financial-account 2210-7712",
            // Fewer than 6 digits left at the end are part of the number before them.
            "account 884122107 555-123-4567    | financial-account 884122107 555-123-4567",
            "account 12345 1234567890123       | financial-account 12345 1234567890123",
            // A group that is too long is not found, and the numbers next to it still are.
            "account 884122107 123456789012345678 5551234567 | financial-account 884122107; financial-account 5551234567",
            // The end of the run belongs to a date, a time, or an amount.
            "account 884122107 12/27           | financial-account 884122107",
            "account 884122107 10:30           | financial-account 884122107",
            "account 884122107 1,200.00        | financial-account 884122107",
            "account 01/02/2024 884122107      | financial-account 884122107",
            "account 884122107, 8841-22107     | financial-account 884122107; financial-account 8841-22107"
    })
    void aRunOfDigitsIsDividedIntoNumbers(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, found(ALONE, text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Account 111000025                 | bank-routing-number 111000025",
            "Account 111000025 8841221         | bank-routing-number 111000025; financial-account 8841221",
            "Account 111000025 884122107       | bank-routing-number 111000025; financial-account 884122107",
            "Account 884122107 111000025       | financial-account 884122107; bank-routing-number 111000025",
            "Account 111000025-8841221         | bank-routing-number 111000025; financial-account 8841221",
            // Too few digits left over to stand alone.
            "account 111000025-01              | financial-account 111000025-01",
            // Not a routing number: it fails the checksum.
            "Account 884122107                 | financial-account 884122107"
    })
    void aRoutingNumberIsSetApartFromAnAccountNumber(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, found(WITH_ROUTING, text));
    }

    @Test
    void withoutTheRoutingNumberFilterBothNumbersAreAccountNumbers() throws Exception {
        Assertions.assertEquals("financial-account 111000025; financial-account 884122107", found(ALONE, "Account 111000025 884122107"));
        Assertions.assertEquals("financial-account 111000025 8841221", found(ALONE, "Account 111000025 8841221"));
        Assertions.assertEquals("financial-account 111000025 8841221",
                found(ALONE + ", \"bankRoutingNumber\": {\"enabled\": false}", "Account 111000025 8841221"));
    }

    @Test
    void aRoutingNumberItsFilterIgnoresIsAnAccountNumber() throws Exception {
        Assertions.assertEquals("financial-account 111000025; financial-account 8841221",
                found(ALONE + ", \"bankRoutingNumber\": {\"ignored\": [\"111000025\"]}", "Account 111000025 8841221"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Account 4111111111111111                          | credit-card 4111111111111111",
            "Account 4111 1111 1111 1111                       | credit-card 4111 1111 1111 1111",
            "Account 4111 1111 1111 1111 884122107             | credit-card 4111 1111 1111 1111; financial-account 884122107",
            "Account 4111 1111 1111 1111 123                   | financial-account 4111 1111 1111 1111 123",
            "Account DE89370400440532013000                    | iban-code DE89370400440532013000",
            "Account DE89 3704 0044 0532 0130 00               | iban-code DE89 3704 0044 0532 0130 00",
            "Account DE89370400440532013000 884122107          | iban-code DE89370400440532013000; financial-account 884122107",
            "Account FR95 3000 6000 0100 0123 456X 789         | iban-code FR95 3000 6000 0100 0123 456X 789",
            "Account 111000025                                 | bank-routing-number 111000025",
            "Account holder SSN 123-45-6789                    | ssn 123-45-6789",
            "Account holder ITIN 912-78-4321                   | itin 912-78-4321",
            "Account holder EIN 82-1234567                     | ein 82-1234567",
            "Account holder SIN 046-454-286                    | canada-sin 046-454-286",
            "Account holder phone 555-867-5309                 | phone-number 555-867-5309",
            "Account opened 2026-06-09                         | date 2026-06-09",
            "Account ZIP 02116-1234                            | zip-code 02116-1234",
            // A plain run of digits is an account number.
            "ACCOUNT 884122107                                 | financial-account 884122107",
            "ACCOUNT 123456789                                 | financial-account 123456789",
            "Account number: 5555666677                        | financial-account 5555666677",
            "Account number: 1234567893                        | financial-account 1234567893",
            "Account number: 046454286                         | financial-account 046454286",
            // So is one written with other groups than a phone number's or ZIP code's.
            "Account number: 8032 0559 10                      | financial-account 8032 0559 10",
            "Account number: 45576-15538                       | financial-account 45576-15538",
            "Account number: 651 947 220 5                     | financial-account 651 947 220 5",
            "Account number: 59148-508                         | financial-account 59148-508",
            // Other filters are not affected without a cue word.
            "Reference 123456789                               | ssn 123456789",
            // Against another cue word filter, the nearest cue word decides.
            "Account MRN 00482913                              | medical-record-number 00482913",
            "MRN on account 00482913                           | financial-account 00482913",
            "Account member ID 12345678                        | health-plan-member-id 12345678"
    })
    void overlapsWithOtherFilters(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, found(WITH_OTHERS, text));
    }

    @Test
    void aNumberSomeFilterFoundIsNeverLostToAThreeWayOverlap() throws Exception {
        // The account number gives way to the nearer MRN cue, and the MRN to the SSN, so the SSN stays.
        Assertions.assertEquals("ssn 123456789", found(WITH_OTHERS, "Account MRN 123456789"));
    }

    @Test
    void everyBaseStrategyWorks() throws Exception {

        final String text = "Account 8841-22107";

        Assertions.assertEquals("Account 2107", filter(strategy("LAST_4", ""), text).getFilteredText());
        Assertions.assertEquals("Account **********", filter(strategy("MASK", ""), text).getFilteredText());
        Assertions.assertEquals("Account X", filter(strategy("STATIC_REPLACE", ", \"staticReplacement\": \"X\""), text).getFilteredText());
        Assertions.assertEquals("Account {{{REDACTED-financial-account}}}", filter(ALONE, text).getFilteredText());

        for (final String strategy : new String[]{"TRUNCATE", "RANDOM_REPLACE", "CRYPTO_REPLACE", "FPE_ENCRYPT_REPLACE",
                "HASH_SHA256_REPLACE", "HMAC_SHA256_REPLACE"}) {
            final String redacted = filter(strategy(strategy, ""), text).getFilteredText();
            Assertions.assertTrue(redacted.startsWith("Account "), strategy + ": " + redacted);
            Assertions.assertFalse(redacted.contains("8841-22107"), strategy + ": " + redacted);
        }

    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "token == \"884122107\"                    | true",
            "token == \"884122108\"                    | false",
            "token startswith \"8841\"                 | true",
            "context == \"context\"                    | true",
            "context != \"context\"                    | false",
            "context == \"other\"                      | false",
            "context != \"other\"                      | true",
            "confidence > 0.5                         | true",
            "confidence < 0.5                         | false",
            "confidence >= 0.9                        | true",
            "confidence <= 0.9                        | true",
            "confidence == 0.9                        | true",
            "confidence != 0.9                        | false",
            "confidence > 0.5 and context == \"other\" | false",
            "confidence > 0.5 and context != \"other\" | true"
    })
    void aStrategyAppliesWhenItsConditionIsSatisfied(final String condition, final boolean applies) throws Exception {
        final String policy = strategy("LAST_4", ", \"condition\": \"" + condition.replace("\"", "\\\"") + "\"");
        Assertions.assertEquals(applies ? "Account 2107" : "Account 884122107", filter(policy, "Account 884122107").getFilteredText());
    }

    @Test
    void lastFourAppliesToEachNumber() throws Exception {
        Assertions.assertEquals("Account {{{REDACTED-bank-routing-number}}} 2107",
                filter(strategy("LAST_4", "") + ", \"bankRoutingNumber\": {}", "Account 111000025 884122107").getFilteredText());
    }

    @Test
    void spacesAndHyphensDoNotChangeTheHmacToken() throws Exception {
        final String policy = strategy("HMAC_SHA256_REPLACE", "");
        final String token = filter(policy, "Account 884122107").getFilteredText();
        Assertions.assertEquals(token, filter(policy, "Account 8841-22107").getFilteredText());
        Assertions.assertEquals(token, filter(policy, "Account 8841 22107").getFilteredText());
    }

    @Test
    void cueWordOptionsAreReadFromThePolicy() throws Exception {
        final String added = "\"financialAccount\": {\"cueWords\": [\"Escrow\"]}";
        Assertions.assertEquals("financial-account 884122107", found(added, "Escrow 884122107"));
        Assertions.assertEquals("financial-account 884122107", found(added, "Account 884122107"));
        final String replaced = "\"financialAccount\": {\"cueWords\": [\"Escrow\"], \"defaultCueWords\": false}";
        Assertions.assertEquals("financial-account 884122107", found(replaced, "Escrow 884122107"));
        Assertions.assertEquals("", found(replaced, "Account 884122107"));
    }

    @Test
    void aPolicysPatternsReplaceTheDefaultAndAreNotDivided() throws Exception {
        final String policy = "\"financialAccount\": {\"patterns\": [\"\\\\b[A-Z]{2}[0-9]{8}\\\\b\", \"\\\\b[0-9]{9} [0-9]{7}\\\\b\"]}, \"bankRoutingNumber\": {}";
        Assertions.assertEquals("financial-account AB12345678", found(policy, "Account AB12345678"));
        Assertions.assertEquals("", found(policy, "Account 12345678"));
        Assertions.assertEquals("financial-account 111000025 8841221", found(policy, "Account 111000025 8841221"));
    }

    @Test
    @Timeout(20)
    void longRunsOfDigitsAreFilteredInBoundedTime() throws Exception {
        for (final String unit : new String[]{"1 ", "1-", "1234 ", "111000025 ", "884122107-", "1"}) {
            final String run = unit.repeat(20000 / unit.length());
            // One unbroken run of digits is too long to be an account number, and 111000025 is a routing number.
            Assertions.assertEquals(!unit.equals("1") && !unit.equals("111000025 "),
                    found(WITH_ROUTING + ", \"ibanCode\": {}", "Account " + run).contains("financial-account"), unit);
            Assertions.assertFalse(found(WITH_ROUTING + ", \"ibanCode\": {}", run).contains("financial-account"), unit);
        }
    }

}
