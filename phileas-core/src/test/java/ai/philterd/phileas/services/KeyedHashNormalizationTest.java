/*
 *     Copyright 2026 Philterd, LLC @ https://www.philterd.ai
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.philterd.phileas.services;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.policy.Hmac;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.PolicySchema;
import ai.philterd.phileas.policy.Tabular;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.CsvFilterService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.filters.regex.IdentifierSeparators;
import ai.philterd.phileas.services.strategies.ai.PhEyeFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.KeyedDateShift;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * The common ways of writing one value give one {@code HMAC_SHA256_REPLACE} token (issue #649). The tokens are the
 * examples in the policy schema's {@code hmac} description, under the key {@code test-key}, where it has one.
 */
public class KeyedHashNormalizationTest {

    private static final String HMAC = "\"hmac\": { \"key\": \"test-key\" }";
    private static final String STRATEGY = "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16 }";

    private static String text(final String identifiers, final String text) throws Exception {
        final Policy policy = new Gson().fromJson("{ " + HMAC + ", \"identifiers\": " + identifiers + " }", Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text).getFilteredText();
    }

    // The replacement of a CSV cell in a redact column with the filter type.
    private static String cell(final String filterType, final String value) throws Exception {
        final Policy policy = new Gson().fromJson("{ " + HMAC + ", \"tabular\": { \"sheets\": [ { \"unlistedColumns\": "
                + "\"ignore\", \"columns\": [ { \"header\": \"value\", \"action\": \"redact\", \"filterType\": \""
                + filterType + "\", \"strategies\": [ " + STRATEGY + " ] } ] } ] } }", Policy.class);
        final String out = new String(new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null).filter(policy, "context",
                ("value,other\n\"" + value + "\",x\n").getBytes(StandardCharsets.UTF_8), MimeType.TEXT_CSV).getDocument(),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        return out.substring("value,other\n\"".length(), out.length() - "\",x\n".length());
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "ssn | 123-45-6789 | e14a1195aad4a72f",
            "ssn | 123 45 6789 | e14a1195aad4a72f",
            "ssn | N/A | e331b5e0d415c0e3",
            "ssn | unknown | c51a22cf34a758d3",
            "creditCard | 4111 1111 1111 1111 | b9a296a413d12fc6",
            "creditCard | 4111-1111-1111-1111 | b9a296a413d12fc6",
            "creditCard | 4111111111111111 | b9a296a413d12fc6",
            "creditCard | XXXX-XXXX-XXXX-1111 | dfa8b780b50256fc",
            "creditCard | 1111 | 520090f85c763e21",
            "zipCode | K1A 0B1 | 678c5b47db5a1616",
            "zipCode | V1C 0D1 | c591c564098d682e",
            "ibanCode | GB82 WEST 1234 5698 7654 32 | b10e95a22aa5a578",
            "ibanCode | gb82west12345698765432 | b10e95a22aa5a578",
            "macAddress | 00:1A:2B:3C:4D:5E | 7337b2b296f83c50",
            "macAddress | 00-1a-2b-3c-4d-5e | 7337b2b296f83c50",
            "macAddress | 001a.2b3c.4d5e | 7337b2b296f83c50",
            "macAddress | 001A2B3C4D5E | 7337b2b296f83c50",
            "emailAddress | Jane.Doe@Example.com | 6d478d476eced4d4",
            "emailAddress | jane.doe@example.com | 6d478d476eced4d4",
            "person | John Smith | c7d05f56f228f568",
            "person | JOHN SMITH | c7d05f56f228f568",
            "person | John  Smith | c7d05f56f228f568",
            "person | John\u00A0Smith | c7d05f56f228f568",
            "person | Smith, John | c769d0b887588682",
            "surname | ΝΙΚΟΣ | 6a8626f5941efcc7",
            "surname | νικος | 6a8626f5941efcc7",
            "surname | νικοσ | 6a8626f5941efcc7",
            "city | New York | f01cc9d6ac9e6acb",
            "city | NEW YORK | f01cc9d6ac9e6acb",
            "medicalRecordNumber | ß-12345 | 61361b394a2cd551",
            "medicalRecordNumber | SS12345 | 61361b394a2cd551"})
    void aCellGetsTheSchemasToken(final String filterType, final String value, final String token) throws Exception {
        Assertions.assertEquals(token, cell(filterType, value));
        final String description = JsonParser.parseString(PolicySchema.getSchema()).getAsJsonObject()
                .getAsJsonObject("$defs").getAsJsonObject("hmac").get("description").getAsString();
        Assertions.assertTrue(description.contains(token), "The bundled schema has no example token " + token);
    }

    @ParameterizedTest(name = "{0} {2}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "creditCard | creditCardFilterStrategies | 4111 1111 1111 1111 | b9a296a413d12fc6",
            "creditCard | creditCardFilterStrategies | 4111-1111-1111-1111 | b9a296a413d12fc6",
            "creditCard | creditCardFilterStrategies | 4111111111111111 | b9a296a413d12fc6",
            "ibanCode | ibanCodeFilterStrategies | GB82 WEST 1234 5698 7654 32 | b10e95a22aa5a578",
            "ibanCode | ibanCodeFilterStrategies | gb82west12345698765432 | b10e95a22aa5a578",
            "macAddress | macAddressFilterStrategies | 00:1A:2B:3C:4D:5E | 7337b2b296f83c50",
            "macAddress | macAddressFilterStrategies | 001a.2b3c.4d5e | 7337b2b296f83c50",
            "emailAddress | emailAddressFilterStrategies | Jane.Doe@Example.com | 6d478d476eced4d4",
            "emailAddress | emailAddressFilterStrategies | jane.doe@example.com | 6d478d476eced4d4",
            "city | cityFilterStrategies | New York | f01cc9d6ac9e6acb",
            "city | cityFilterStrategies | NEW YORK | f01cc9d6ac9e6acb"})
    void aValueFoundInTextGetsTheSchemasToken(final String key, final String strategies, final String value,
                                              final String token) throws Exception {
        // "network" is a cue word that a MAC address with dots needs.
        Assertions.assertEquals("Network: " + token + " today.",
                text("{ \"" + key + "\": { \"" + strategies + "\": [ " + STRATEGY + " ] } }", "Network: " + value + " today."));
    }

    @Test
    void anEinAndAZipCodeGetOneTokenWithAndWithoutTheirHyphen() throws Exception {
        final String ein = "{ \"ein\": { \"einFilterStrategies\": [ " + STRATEGY + " ] } }";
        final String token = text(ein, "EIN 12-3456789").substring("EIN ".length());
        Assertions.assertEquals(token, cell("ein", "123456789"));
        Assertions.assertEquals(token, cell("ein", "12.3456789"));
        Assertions.assertEquals(cell("zipCode", "12345-6789"), cell("zipCode", "123456789"));
        Assertions.assertNotEquals(cell("zipCode", "12345-6789"), cell("zipCode", "12345"));
    }

    // Each filter's own rule, for a cell written another way than the filter finds it.
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "ssn | 123.45.6789 | 123456789",
            "itin | 912-70-1234 | 912701234",
            "canadaSin | 046 454 286 | 046454286",
            "creditCard | 4111.1111.1111.1111 | 4111111111111111",
            "ein | 12-3456789 | 123456789",
            "zipCode | 12345-6789 | 123456789",
            "bankRoutingNumber | 0210-0002-1 | 021000021",
            "npi | 1234 567 893 | 1234567893",
            "ibanCode | gb82-west-1234 | GB82WEST1234",
            "vin | 1hgcm82633a004352 | 1HGCM82633A004352",
            "trackingNumber | 1z 999 aa1 01 2345 6784 | 1Z999AA10123456784",
            "deaNumber | ab-1234563 | AB1234563",
            "macAddress | 00-1A-2B-3C-4D-5E | 001a2b3c4d5e",
            "emailAddress | JO@EXAMPLE.COM | jo@example.com",
            "person | ANN  LEE | ann lee",
            "firstName | ANN | ann",
            "surname | LEE | lee",
            "city | NEW  YORK | new york",
            "county | COOK | cook",
            "state | NEW  YORK | new york",
            "hospital | MERCY  HOSPITAL | mercy hospital"})
    void aCellGetsTheTokenOfItsNormalizedValue(final String filterType, final String value, final String normalized)
            throws Exception {
        Assertions.assertEquals(hmac16(normalized), cell(filterType, value));
    }

    // A misspelling is hashed as it is written, so a false match does not get the term's token.
    @Test
    void aFuzzyDictionaryMatchIsHashedAsTheTextFound() throws Exception {
        final String dictionary = "{ \"dictionaries\": [ { \"terms\": [ \"Washington\" ], \"fuzzy\": true, "
                + "\"sensitivity\": \"low\", \"customFilterStrategies\": [ " + STRATEGY + " ] } ] }";
        Assertions.assertEquals("From " + hmac16("washingtom") + ".", text(dictionary, "From WASHINGTOM."));
        Assertions.assertEquals("From " + hmac16("washington") + ".", text(dictionary, "From Washington."));
    }

    // Computed here with the JDK rather than the code under test.
    private static String hmac16(final String value) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-key".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACME Corp", "acme corp", "ACME  Corp"})
    void aCustomDictionaryTermGetsTheSchemasToken(final String value) throws Exception {
        final String dictionary = "{ \"dictionaries\": [ { \"terms\": [ \"Acme Corp\" ], "
                + "\"customFilterStrategies\": [ " + STRATEGY + " ] } ] }";
        Assertions.assertEquals("From f602f85bdcbdc398.", text(dictionary, "From " + value + "."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456", "１２３４５６"})
    void aCustomIdentifierInFullwidthDigitsGetsTheTokenOfItsAsciiForm(final String value) throws Exception {
        final String identifier = "{ \"identifiers\": [ { \"classification\": \"member\", \"pattern\": \"[0-9０-９]{6}\", "
                + "\"identifierFilterStrategies\": [ " + STRATEGY + " ] } ] }";
        Assertions.assertEquals("Member 3208c5c65614f51a.", text(identifier, "Member " + value + "."));
    }

    // The strategy's own filter type is OTHER, so the label decides which rule applies.
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "name | John Smith | c7d05f56f228f568",
            "Person | JOHN SMITH | c7d05f56f228f568",
            "PERSON | John  Smith | c7d05f56f228f568",
            "NAME | john smith | c7d05f56f228f568"})
    void aNameAPhEyeModelFindsGetsTheSchemasToken(final String label, final String value, final String token)
            throws Exception {
        Assertions.assertEquals(token, phEye(label, value));
        Assertions.assertEquals(token, cell("person", value));
    }

    @Test
    void aValueWithAnotherPhEyeLabelIsOnlyTrimmed() throws Exception {
        Assertions.assertEquals(phEye("location", "Mercy"), phEye("location", " Mercy "));
        Assertions.assertNotEquals(phEye("location", "Mercy"), phEye("location", "MERCY"));
    }

    private static String phEye(final String label, final String value) throws Exception {
        final PhEyeFilterStrategy strategy = new PhEyeFilterStrategy();
        strategy.setStrategy("HMAC_SHA256_REPLACE");
        strategy.setHmacLength(16);
        strategy.setHmac(new Gson().fromJson("{ \"key\": \"test-key\" }", Hmac.class));
        return strategy.getReplacement(new DefaultContextService(), label, "context", value, new String[0], null, null,
                null, null).getReplacement();
    }

    // Every space, hyphen, dash, and line break the filters' patterns accept, and the period and the colon.
    @Test
    void theRuleAppliesWithEverySeparator() {
        final Pattern matched = Pattern.compile(
                "[" + IdentifierSeparators.HYPHENS + "\\h\\s.:]|\\R");
        int separators = 0;
        for (int c = 0; c <= Character.MAX_VALUE; c++) {
            final String separator = String.valueOf((char) c);
            if (matched.matcher(separator).matches()) {
                separators++;
                Assertions.assertEquals("123456789",
                        KeyedDateShift.normalize("12" + separator + "3456789", FilterType.EIN, false),
                        String.format("U+%04X", c));
            }
        }
        Assertions.assertTrue(separators > 30, "only " + separators + " separators");
    }

    // A cell that does not fit a rule keeps its case too.
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "CREDIT_CARD | card 4111 | card 4111",
            "SSN | -- | --",
            "NPI | **** | ****",
            "VIN | n/a | n/a",
            "IBAN_CODE | GB82 ß | GB82 ß",
            "MAC_ADDRESS | None | None",
            "MAC_ADDRESS | N/A | N/A"})
    void aValueThatDoesNotFitItsRuleIsOnlyTrimmed(final FilterType type, final String value, final String expected) {
        Assertions.assertEquals(expected, KeyedDateShift.normalize(" " + value + "\t", type, false));
    }

    @ParameterizedTest
    @EnumSource(value = FilterType.class, names = {"PERSON", "FIRST_NAME", "SURNAME", "LOCATION_CITY",
            "LOCATION_COUNTY", "LOCATION_STATE", "HOSPITAL", "CUSTOM_DICTIONARY"})
    void namesIgnoreCaseAndSpacing(final FilterType type) {
        Assertions.assertEquals("new york", KeyedDateShift.normalize("  NEW \n York ", type, false));
        Assertions.assertEquals("i\u0307zmir", KeyedDateShift.normalize("\u0130zmir", type, false));
        for (char c = 0x1C; c <= 0x1F; c++) {
            Assertions.assertEquals("a b", KeyedDateShift.normalize("A" + c + c + "B" + c, type, false));
        }
        // U+0085 is not whitespace.
        Assertions.assertEquals("a\u0085b", KeyedDateShift.normalize("A\u0085B", type, false));
    }

    @Test
    void aFinalSigmaInACaseInsensitiveCustomIdentifierIsASigma() {
        for (final String value : new String[]{"ΝΙΚΟΣ", "Νικος", "νικοσ"}) {
            Assertions.assertEquals("νικοσ", KeyedDateShift.normalize(value, FilterType.IDENTIFIER, true));
        }
        Assertions.assertEquals("νικος", KeyedDateShift.normalize("νικος", FilterType.IDENTIFIER, false));
    }

    // These have ways of writing one value that cannot be merged safely by removing characters.
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "PHONE_NUMBER | (555) 123-4567",
            "IP_ADDRESS | 2001:DB8::1",
            "BITCOIN_ADDRESS | 1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2",
            "URL | https://Example.com/A",
            "STREET_ADDRESS | 12 Main St",
            "DEVICE_IDENTIFIER | Ab-12",
            "DATE | 01-02-2020",
            "AGE | 61 Years Old",
            "CURRENCY | $1,000.00",
            "PHONE_NUMBER_EXTENSION | x-123",
            "SECTION | Some Text",
            "OTHER | Some Text"})
    void otherTypesAreOnlyTrimmed(final FilterType type, final String value) {
        Assertions.assertEquals(value, KeyedDateShift.normalize(" " + value + " ", type, false));
    }

    // A filter added later must be given a rule here on purpose.
    @Test
    void everyColumnFilterTypeIsCoveredByThisTestsRules() {
        Assertions.assertEquals(37, Tabular.COLUMN_FILTER_TYPES.size(),
                "Decide how a new filter type is normalized, in the policy schema first");
    }

}
