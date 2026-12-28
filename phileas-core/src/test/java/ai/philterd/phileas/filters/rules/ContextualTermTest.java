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
package ai.philterd.phileas.filters.rules;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A contextual term within the window of a rules-based match raises its confidence by
 * {@link RulesFilter#CONTEXTUAL_TERM_BOOST}, capped at 1.0. The cases match phileas-dotnet's ContextualTermTests.
 */
public class ContextualTermTest {

    private static List<Span> spans(final String identifiersJson, final String input) throws Exception {
        final Policy policy = new Gson().fromJson("{\"identifiers\": {" + identifiersJson + "}}", Policy.class);
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(policy, "context", input).getExplanation().appliedSpans();
    }

    private static Span one(final String identifiersJson, final String input) throws Exception {
        final List<Span> spans = spans(identifiersJson, input);
        Assertions.assertEquals(1, spans.size(), input + " -> " + spans);
        return spans.get(0);
    }

    private static double ssn(final String input) throws Exception {
        return one("\"ssn\": {}", input).getConfidence();
    }

    @Test
    public void boostIsFivePoints() {
        Assertions.assertEquals(0.05, RulesFilter.CONTEXTUAL_TERM_BOOST);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SSN 123-45-6789 on file",          // before
            "number 123-45-6789 is my ssn",     // after
            "ssn 123-45-6789",                  // lowercase
            "SsN 123-45-6789",                  // mixed case
            "SSN: 123-45-6789",                 // punctuation trimmed from the word
            "(SSN) 123-45-6789",
            "SSN:123-45-6789",                  // butted against the match
            "SSN:\n123-45-6789",                // on the line before
            "a b c d SSN 123-45-6789",          // the fifth word before
            "123-45-6789 a b c d SSN"           // the fifth word after
    })
    public void aTermInTheWindowRaisesConfidence(final String input) throws Exception {
        Assertions.assertEquals(0.95, ssn(input), 0.000001);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "number 123-45-6789 on file",       // no term
            "SSN a b c d e 123-45-6789",        // the sixth word before
            "123-45-6789 a b c d e SSN",        // the sixth word after
            "SSNs 123-45-6789",                 // a longer word
            "mySSN 123-45-6789",
            "social-security 123-45-6789"       // a hyphen inside a word is kept
    })
    public void noTermInTheWindowLeavesConfidence(final String input) throws Exception {
        Assertions.assertEquals(0.90, ssn(input), 0.000001);
    }

    @Test
    public void aWordLongerThan64CharactersEndsTheSearch() throws Exception {
        final String word64 = "x".repeat(64);
        final String word65 = "x".repeat(65);
        Assertions.assertEquals(0.95, ssn("SSN " + word64 + " 123-45-6789"), 0.000001);
        Assertions.assertEquals(0.90, ssn("SSN " + word65 + " 123-45-6789"), 0.000001);
        Assertions.assertEquals(0.95, ssn("123-45-6789 " + word64 + " SSN"), 0.000001);
        Assertions.assertEquals(0.90, ssn("123-45-6789 " + word65 + " SSN"), 0.000001);
    }

    @Test
    public void aTermStartingALongLineWithNoWhitespaceBoostsOnlyTheFirstMatch() throws Exception {
        final String input = "ssn," + IntStream.range(0, 10).mapToObj(i -> "123-45-678" + i).collect(Collectors.joining(","));
        final List<Span> spans = spans("\"ssn\": {}", input).stream()
                .sorted(Comparator.comparingInt(Span::getCharacterStart)).toList();
        Assertions.assertEquals(10, spans.size());
        Assertions.assertEquals(0.95, spans.get(0).getConfidence(), 0.000001); // "ssn," is the word before it
        spans.stream().skip(1).forEach(span -> Assertions.assertEquals(0.90, span.getConfidence(), 0.000001));
    }

    @Test
    public void severalTermsBoostOnce() throws Exception {
        Assertions.assertEquals(0.95, ssn("SSN social security number 123-45-6789 ssn"), 0.000001);
    }

    @Test
    public void boostIsExactlyTheDecimalSum() throws Exception {
        // 0.90 + 0.05 in binary floating point is 0.9500000000000001.
        Assertions.assertEquals(0.95, ssn("SSN 123-45-6789"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Phone: (555) 867-5309 | 1.0",      // 0.95, capped
            "Call (555) 867-5309 | 0.95"
    })
    public void boostIsCappedAtOne(final String input, final double expected) throws Exception {
        Assertions.assertEquals(expected, one("\"phoneNumber\": {}", input).getConfidence(), 0.000001);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Card: American Express 4111111111111111 | 0.95",  // a term of two words
            "American x Express 4111111111111111 | 0.90",      // not in a row
            "Express 4111111111111111 American | 0.90"         // split across the match
    })
    public void aTermOfSeveralWordsMatchesThoseWordsInARow(final String input, final double expected) throws Exception {
        Assertions.assertEquals(expected, one("\"creditCard\": {\"onlyValidCreditCardNumbers\": false}", input).getConfidence(), 0.000001);
    }

    @Test
    public void windowSizeSetsHowFarTheTermsAreSought() throws Exception {
        Assertions.assertEquals(0.90, one("\"ssn\": {\"windowSize\": 1}", "SSN is 123-45-6789").getConfidence(), 0.000001);
        Assertions.assertEquals(0.95, one("\"ssn\": {\"windowSize\": 2}", "SSN is 123-45-6789").getConfidence(), 0.000001);
        Assertions.assertEquals(0.95, one("\"ssn\": {\"windowSize\": 10}", "SSN a b c d e f g h 123-45-6789").getConfidence(), 0.000001);
    }

    @Test
    public void aBoostedConfidenceCanSatisfyAStrategyCondition() throws Exception {
        final String json = "\"ssn\": {\"ssnFilterStrategies\": ["
                + "{\"strategy\": \"LAST_4\", \"condition\": \"confidence > 0.92\"}, {\"strategy\": \"REDACT\"}]}";
        Assertions.assertEquals("6789", one(json, "SSN 123-45-6789").getReplacement());
        Assertions.assertEquals("{{{REDACTED-ssn}}}", one(json, "number 123-45-6789").getReplacement());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "SSN 123456782 on file. | SSN",
            "Social Security number: 123456782. | SSN",
            "SIN 123456782 on file. | CANADA_SIN",
            "NAS 123456782 | CANADA_SIN",
            "social insurance number 123456782 | CANADA_SIN",
            "Social Security number 123456782 | SSN",
            "Social: 123456782 | SSN",                   // no term for either: a tie
            "Ref 123456782 on file. | SSN"              // a tie, decided by filter order
    })
    public void aTermDecidesANumberBothSsnAndSinMatch(final String input, final FilterType expected) throws Exception {
        // 123456782 passes the SIN's Luhn check. The result does not depend on the order in the policy.
        Assertions.assertEquals(expected, one("\"canadaSin\": {}, \"ssn\": {}", input).getFilterType());
        Assertions.assertEquals(expected, one("\"ssn\": {}, \"canadaSin\": {}", input).getFilterType());
    }

    // https://github.com/philterd/phileas/issues/674
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EIN 821234567 | EIN",
            "Tax ID: 821234567 | EIN",
            "TIN 821234567 | EIN",
            "Taxpayer Identification Number 821234567 | EIN",
            "Taxpayer ID 821234567 (SSN on file) | EIN",
            "Taxpayer ID 912701234 | ITIN",
            "TaxID 821234567 (SSN on file) | EIN",
            "Tax-ID 821234567 (SSN on file) | EIN",
            "SSN or EIN 821234567 | EIN",               // both terms, the EIN's nearer
            "EIN 821234567 is not an SSN | EIN",        // the SSN's after the number
            "SSN 821234567 | SSN",
            "EIN or SSN 821234567 | SSN",               // both terms, the SSN's nearer
            "SSN 821234567 for tax use | SSN",
            "Employer record, SSN 821234567 | SSN",
            "Ref 821234567 | SSN",                      // no term for either
            "EIN on file, SS# 512345678 | SSN",
            "EIN on file, employee 512345678 (SSN) | SSN",
            "EIN 912701234 | EIN",
            "ITIN 912701234 | ITIN",
            "Individual Taxpayer Identification Number 912701234 | ITIN",
            "TIN 912701234 | ITIN"                      // a term for both, and the shape of an ITIN
    })
    public void aCueWordDecidesANumberBothEinAndAnotherFilterMatch(final String input, final FilterType expected) throws Exception {
        // The result does not depend on the order in the policy.
        Assertions.assertEquals(expected, one("\"ein\": {}, \"ssn\": {}, \"itin\": {}", input).getFilterType());
        Assertions.assertEquals(expected, one("\"itin\": {}, \"ssn\": {}, \"ein\": {}", input).getFilterType());
    }

    // Both filters find the number by a cue word, and the nearer one decides. Neither may leave part of it.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "EIN Account 82 1234567 | FINANCIAL_ACCOUNT | 82 1234567",
            "Tax ID on file, account 82 1234567 89 | FINANCIAL_ACCOUNT | 82 1234567 89",
            "Account on file, EIN 82 1234567 | EIN | 82 1234567",
            "Account on file, EIN 821234567 | EIN | 821234567"
    })
    public void theNearerCueWordDecidesBetweenEinAndFinancialAccount(final String input, final FilterType expected, final String text) throws Exception {
        for (final String json : List.of("\"ein\": {}, \"financialAccount\": {}, \"phoneNumber\": {}", "\"phoneNumber\": {}, \"financialAccount\": {}, \"ein\": {}")) {
            Assertions.assertEquals(expected, one(json, input).getFilterType());
            Assertions.assertEquals(text, one(json, input).getText());
        }
    }

    @Test
    public void aRoutingNumberChecksumOutranksAnEinCueWord() throws Exception {
        // 123456780 passes the routing number checksum and 821234567 does not.
        for (final String json : List.of("\"ein\": {}, \"bankRoutingNumber\": {}", "\"bankRoutingNumber\": {}, \"ein\": {}")) {
            Assertions.assertEquals(FilterType.BANK_ROUTING_NUMBER, one(json, "EIN 123456780").getFilterType());
            Assertions.assertEquals(FilterType.EIN, one(json, "EIN 821234567").getFilterType());
        }
    }

    // One row per identifier with contextual terms, so a filter whose analyzer lost its terms fails here. The passport
    // filter is left out: its cue words also set its confidence, so PassportNumberFilterTest covers it.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "age | he is 42 years old today | age: he is 42 years old",
            "bankRoutingNumber | ref 111000025 x | routing 111000025 x",
            "bitcoinAddress | ref 1BoatSLRHtKNngkdXEeobR76b53LETtpyT x | wallet 1BoatSLRHtKNngkdXEeobR76b53LETtpyT x",
            "canadaSin | ref 046 454 286 x | SIN 046 454 286 x",
            "creditCard | ref 4111111111111111 x | card 4111111111111111 x",
            "currency | total $1,234.56 x | balance $1,234.56 x",
            "date | seen 2026-03-15 x | dob 2026-03-15 x",
            "driversLicense | ref A1234567 x | license A1234567 x",
            "ein | ref 12-3456789 x | EIN 12-3456789 x",
            "emailAddress | mail jane@example.com x | email jane@example.com x",
            "ibanCode | ref GB82WEST12345698765432 x | IBAN GB82WEST12345698765432 x",
            "ipAddress | host 192.0.2.10 x | ip 192.0.2.10 x",
            "macAddress | seen 00:1A:2B:3C:4D:5E x | mac 00:1A:2B:3C:4D:5E x",
            "phoneNumber | call +44 20 7946 0958 x | phone +44 20 7946 0958 x",
            "phoneNumberExtension | call 555-0199 x1234 now | call 555-0199 x1234 extension",
            "ssn | ref 123-45-6789 x | SSN 123-45-6789 x",
            "streetAddress | at 123 Main Street now | address: 123 Main Street now",
            "trackingNumber | ref 1Z999AA10123456784 x | tracking 1Z999AA10123456784 x",
            "url | see https://www.example.com/path x | website https://www.example.com/path x",
            "vin | ref 1HGCM82633A004352 x | VIN 1HGCM82633A004352 x",
            "zipCode | in 90210 now | zip 90210 now",
            // Identifiers phileas-dotnet does not have.
            "itin | ref 912-70-1234 x | ITIN 912-70-1234 x",
            "npi | ref 1234567893 x | NPI 1234567893 x",
            "deaNumber | ref AB1234563 x | DEA AB1234563 x",
            "mbi | ref 1EG4TE5MK73 x | MBI 1EG4TE5MK73 x"
    })
    public void everyIdentifierWithTermsIsBoosted(final String filter, final String plain, final String withTerm) throws Exception {
        final double without = one("\"" + filter + "\": {}", plain).getConfidence();
        final double with = one("\"" + filter + "\": {}", withTerm).getConfidence();
        final double expected = Math.min(1.0, BigDecimal.valueOf(without + RulesFilter.CONTEXTUAL_TERM_BOOST)
                .setScale(6, RoundingMode.HALF_EVEN).doubleValue());
        Assertions.assertEquals(expected, with, 0.000001, filter);
    }

    @Test
    public void priorityDecidesOnlyWhereTheConfidencesAreEqual() throws Exception {
        Assertions.assertEquals(FilterType.CANADA_SIN, one("\"canadaSin\": {\"priority\": 5}, \"ssn\": {}", "Ref 123456782").getFilterType());
        Assertions.assertEquals(FilterType.SSN, one("\"canadaSin\": {\"priority\": 5}, \"ssn\": {}", "SSN 123456782").getFilterType());
        Assertions.assertEquals(FilterType.CANADA_SIN, one("\"canadaSin\": {}, \"ssn\": {\"priority\": 5}", "SIN 123456782").getFilterType());
    }

    @Test
    public void spaceGroupedSinIsNotAnSsn() throws Exception {
        Assertions.assertEquals(FilterType.CANADA_SIN, one("\"canadaSin\": {}, \"ssn\": {}", "SSN 123 456 782").getFilterType());
    }

}
