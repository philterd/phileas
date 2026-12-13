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
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.policy.Hmac;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.CsvFilterService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.ai.PhEyeFilterStrategy;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Properties;

public class HmacSha256ReplaceTest {

    private static final String HMAC = "\"hmac\": { \"key\": \"test-key\" }";

    // The policy schema's example: under the key test-key, 123-45-6789 and 123456789 (both normalized 123456789).
    private static final String SSN_TOKEN = "e14a1195aad4a72f97667b742568d0ee633965278be016a958608e486e3dc662";
    private static final String OTHER_SSN_TOKEN = "9fa2a63f39129006175d3eff246f2297260701ac15fe21e066c6e3921021f17a";

    private static String filter(final String policyJson, final String text) throws Exception {
        final Policy policy = new Gson().fromJson(policyJson, Policy.class);
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(policy, "context", text).getFilteredText();
    }

    private static String ssnPolicy(final String hmac, final String strategy) {
        return "{ " + hmac + "\"identifiers\": { \"ssn\": { \"ssnFilterStrategies\": [ " + strategy + " ] } } }";
    }

    // Computed here with the JDK rather than the code under test.
    private static String hmacHex(final String key, final String value) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anSsnIsReplacedWithTheSchemasExampleTokenWhateverItsFormat() throws Exception {
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        Assertions.assertEquals("SSN " + SSN_TOKEN + " on file.", filter(policy, "SSN 123-45-6789 on file."));
        Assertions.assertEquals("SSN " + SSN_TOKEN + " on file.", filter(policy, "SSN 123456789 on file."));
        Assertions.assertEquals("SSN " + OTHER_SSN_TOKEN + " on file.", filter(policy, "SSN 234-56-7890 on file."));
        Assertions.assertEquals(SSN_TOKEN, hmacHex("test-key", "123456789"));
    }

    @Test
    void hmacLengthKeepsThatManyCharacters() throws Exception {
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16 }");
        Assertions.assertEquals("SSN e14a1195aad4a72f on file.", filter(policy, "SSN 123-45-6789 on file."));
    }

    @Test
    void theTokenIsTheSameInEveryDocumentAndContext() throws Exception {
        final String json = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        final Policy policy = new Gson().fromJson(json, Policy.class);
        final String a = new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "first", "SSN 123-45-6789.").getFilteredText();
        final String b = new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "second", "SSN 123-45-6789.").getFilteredText();
        Assertions.assertEquals("SSN " + SSN_TOKEN + ".", a);
        Assertions.assertEquals(a, b);
    }

    @Test
    void aDifferentKeyGivesADifferentToken() throws Exception {
        final String policy = ssnPolicy("\"hmac\": { \"key\": \"another-key\" }, ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        Assertions.assertEquals("SSN " + hmacHex("another-key", "123456789") + ".", filter(policy, "SSN 123-45-6789."));
        Assertions.assertNotEquals(SSN_TOKEN, hmacHex("another-key", "123456789"));
    }

    @Test
    void theKeyCanBeReadFromTheEnvironment() throws Exception {
        final String home = System.getenv("HOME");
        Assertions.assertNotNull(home);
        final String policy = ssnPolicy("\"hmac\": { \"key\": \"env:HOME\" }, ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        Assertions.assertEquals("SSN " + hmacHex(home, "123456789") + ".", filter(policy, "SSN 123-45-6789."));
    }

    @Test
    void aPolicyWithoutTheHmacKeyIsRefused() {
        final String policy = ssnPolicy("", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        final Exception ex = Assertions.assertThrows(Exception.class, () -> filter(policy, "SSN 123-45-6789."));
        Assertions.assertTrue(ex.getMessage().contains("needs the policy's hmac key"), ex.getMessage());
    }

    @Test
    void aKeyNamingAnUnsetVariableIsRefusedWithoutItsValue() {
        final String policy = ssnPolicy("\"hmac\": { \"key\": \"env:PHILEAS_UNSET_HMAC_KEY_FOR_TEST\" }, ",
                "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        final Exception ex = Assertions.assertThrows(Exception.class, () -> filter(policy, "SSN 123-45-6789."));
        Assertions.assertTrue(ex.getMessage().contains("PHILEAS_UNSET_HMAC_KEY_FOR_TEST, which is not set or is empty"),
                ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 65, 0})
    void anHmacLengthOutsideSixteenToSixtyFourIsRefused(final int length) {
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": " + length + " }");
        final Exception ex = Assertions.assertThrows(Exception.class, () -> filter(policy, "SSN 123-45-6789."));
        Assertions.assertTrue(ex.getMessage().contains("hmacLength is " + length), ex.getMessage());
    }

    @Test
    void mapReplaceFallsBackToTheToken() throws Exception {
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"MAP_REPLACE\", \"mappings\": { \"111-22-3333\": \"mapped\" }, "
                + "\"fallbackStrategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16 }");
        Assertions.assertEquals("SSN mapped and e14a1195aad4a72f.", filter(policy, "SSN 111-22-3333 and 123-45-6789."));
    }

    @Test
    void mapReplaceFallingBackToTheTokenWithoutTheKeyIsRefused() {
        final String policy = ssnPolicy("", "{ \"strategy\": \"MAP_REPLACE\", \"mappings\": { \"111-22-3333\": \"mapped\" }, "
                + "\"fallbackStrategy\": \"HMAC_SHA256_REPLACE\" }");
        final Exception ex = Assertions.assertThrows(Exception.class, () -> filter(policy, "SSN 123-45-6789."));
        Assertions.assertTrue(ex.getMessage().contains("needs the policy's hmac key"), ex.getMessage());
    }

    @Test
    void aCaseInsensitiveCustomIdentifierIsLowercasedFirst() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { \"identifiers\": [ { \"classification\": \"subject\", "
                + "\"pattern\": \"\\\\bS-[A-Za-z0-9]+\\\\b\", \"caseSensitive\": false, "
                + "\"identifierFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] } ] } }";
        final String expected = "Subject " + hmacHex("test-key", "s-abc") + ".";
        Assertions.assertEquals(expected, filter(policy, "Subject S-ABC."));
        Assertions.assertEquals(expected, filter(policy, "Subject s-abc."));
    }

    @Test
    void aClassificationWithACaseSensitiveIdentifierIsNotLowercased() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { \"identifiers\": [ "
                + "{ \"classification\": \"subject\", \"pattern\": \"\\\\bS-[A-Za-z0-9]+\\\\b\", \"caseSensitive\": false, "
                + "\"identifierFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] }, "
                + "{ \"classification\": \"subject\", \"pattern\": \"\\\\bT-[0-9]+\\\\b\", \"caseSensitive\": true, "
                + "\"identifierFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] } ] } }";
        Assertions.assertEquals("Subject " + hmacHex("test-key", "S-ABC") + ".", filter(policy, "Subject S-ABC."));
    }

    @Test
    void zipCodesAndDatesAreHashedAsFound() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { "
                + "\"zipCode\": { \"zipCodeFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] }, "
                + "\"date\": { \"dateFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] } } }";
        Assertions.assertEquals("Zip " + hmacHex("test-key", "90210") + " on " + hmacHex("test-key", "01/05/2020") + ".",
                filter(policy, "Zip 90210 on 01/05/2020."));
    }

    // Every filter is given the policy's key, so a filter added later without the wiring fails here.
    @ParameterizedTest(name = "{0}")
    @MethodSource("ai.philterd.phileas.services.FpeWiringTest#filters")
    void everyFilterLoadsWithTheKeyAndIsRefusedWithoutIt(final String key, final boolean list, final String strategiesKey)
            throws Exception {

        final String body = "{ " + FpeWiringTest.required(key) + "\"" + strategiesKey
                + "\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] }";
        final String identifiers = "\"identifiers\": { \"" + key + "\": " + (list ? "[ " + body + " ]" : body) + " } }";
        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);

        final Policy with = new Gson().fromJson("{ " + HMAC + ", " + identifiers, Policy.class);
        Assertions.assertTrue(loader.getFiltersForPolicy(with, new HashMap<>()).stream()
                .flatMap(filter -> filter.getStrategies().stream())
                .allMatch(strategy -> strategy.getHmac() != null), key);

        final Policy without = new Gson().fromJson("{ " + identifiers, Policy.class);
        final Exception ex = Assertions.assertThrows(Exception.class,
                () -> loader.getFiltersForPolicy(without, new HashMap<>()), key);
        Assertions.assertTrue(String.valueOf(ex.getMessage()).contains("needs the policy's hmac key"),
                key + ": " + ex.getMessage());

    }

    @Test
    void aCsvColumnRuleReplacesEachCellWithItsToken() throws Exception {
        final String json = "{ " + HMAC + ", \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"ignore\", "
                + "\"columns\": [ { \"header\": \"member\", \"action\": \"redact\", "
                + "\"strategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16 } ] } ] } ] } }";
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] csv = "member,visit\nA-100 ,x\nA-100,y\n".getBytes(StandardCharsets.UTF_8);
        final String out = new String(service.filter(new Gson().fromJson(json, Policy.class), "context", csv,
                MimeType.TEXT_CSV).getDocument(), StandardCharsets.UTF_8);
        final String token = hmacHex("test-key", "A-100").substring(0, 16);
        Assertions.assertEquals("member,visit\n" + token + ",x\n" + token + ",y\n", out.replace("\r\n", "\n"));
    }

    @Test
    void aColumnRuleWithoutTheKeyIsRefusedWhenThePolicyLoads() {
        final String json = "{ \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"redact\", "
                + "\"unlistedStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\" } ] } ] } }";
        final Policy policy = new Gson().fromJson(json, Policy.class);
        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);
        final Exception ex = Assertions.assertThrows(Exception.class,
                () -> loader.getFiltersForPolicy(policy, new HashMap<>()));
        Assertions.assertTrue(ex.getMessage().contains("needs the policy's hmac key"), ex.getMessage());
    }

    @Test
    void theKeyIsNotSerializedWithTheStrategiesItIsGivenTo() throws Exception {
        final Policy policy = new Gson().fromJson(ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }"),
                Policy.class);
        new FilterPolicyLoader(new PhileasConfiguration(new Properties()), new SecureRandom(), null)
                .getFiltersForPolicy(policy, new HashMap<>());
        final String json = new Gson().toJson(policy);
        Assertions.assertEquals(json.indexOf("test-key"), json.lastIndexOf("test-key"), json);
        Assertions.assertFalse(json.contains("hmacCaseInsensitive"), json);
    }

    @Test
    void phiSqlCompilesTheKeyAndLength() {
        final Policy policy = Policy.fromPhiSQL("""
                CONFIGURE HMAC KEY FROM ENV 'HMAC_KEY';
                REDACT SSN WITH HMAC_SHA256(length=16);
                """);
        Assertions.assertEquals("env:HMAC_KEY", policy.getHmac().getKeyAsWritten());
        final AbstractFilterStrategy strategy = policy.getIdentifiers().getSsn().getSsnFilterStrategies().get(0);
        Assertions.assertEquals(AbstractFilterStrategy.HMAC_SHA256_REPLACE, strategy.getStrategy());
        Assertions.assertEquals(16, strategy.getHmacLength());
    }

    private static final String SSN_TOKEN_16 = SSN_TOKEN.substring(0, 16);

    private static String formatted(final String format) {
        return ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \""
                + format + "\" }");
    }

    @Test
    void hmacFormatWritesTheSchemasTestVector() throws Exception {
        Assertions.assertEquals("SSN [ssn-e14a1195aad4a72f].", filter(formatted("[%t-%h]"), "SSN 123-45-6789."));
    }

    @Test
    void theDefaultHmacFormatIsTheTokenAlone() throws Exception {
        Assertions.assertEquals("%h", new PhEyeFilterStrategy().getHmacFormat());
        Assertions.assertEquals(filter(ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16 }"),
                "SSN 123-45-6789."), filter(formatted("%h"), "SSN 123-45-6789."));
    }

    @Test
    void percentTIsTheFilterType() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { \"emailAddress\": { \"emailAddressFilterStrategies\": [ "
                + "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"<%t:%h>\" } ] } } }";
        final String token = hmacHex("test-key", "jo@example.com").substring(0, 16);
        Assertions.assertEquals("Mail <email-address:" + token + ">.", filter(policy, "Mail jo@example.com."));
    }

    @Test
    void percentLIsTheLabelOrNothing() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { \"identifiers\": [ { \"classification\": \"subject\", "
                + "\"pattern\": \"\\\\bS-[0-9]+\\\\b\", \"identifierFilterStrategies\": [ { \"strategy\": "
                + "\"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%l-%h]\" } ] } ] } }";
        final String token = hmacHex("test-key", "S-100").substring(0, 16);
        Assertions.assertEquals("Subject [subject-" + token + "].", filter(policy, "Subject S-100."));
        Assertions.assertEquals("SSN [-" + SSN_TOKEN_16 + "].", filter(formatted("[%l-%h]"), "SSN 123-45-6789."));
    }

    @Test
    void aLabelContainingPercentHIsNotScannedAgain() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { \"identifiers\": [ { \"classification\": \"x%hx\", "
                + "\"pattern\": \"\\\\bS-[0-9]+\\\\b\", \"identifierFilterStrategies\": [ { \"strategy\": "
                + "\"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"%l %h\" } ] } ] } }";
        final String token = hmacHex("test-key", "S-100").substring(0, 16);
        Assertions.assertEquals("Subject x%hx " + token + ".", filter(policy, "Subject S-100."));
    }

    @Test
    void anUnknownPercentSequenceIsWrittenAsItIs() throws Exception {
        Assertions.assertEquals("SSN %x%" + SSN_TOKEN_16 + "%%T%.", filter(formatted("%x%%h%%T%"), "SSN 123-45-6789."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[%t]", "%v-%h", "%H", ""})
    void anHmacFormatWithoutTheTokenOrWithTheValueIsRefused(final String format) {
        final Exception ex = Assertions.assertThrows(Exception.class, () -> filter(formatted(format), "SSN 123-45-6789."));
        Assertions.assertTrue(ex.getMessage().contains("it must contain %h and must not contain %v"), ex.getMessage());
    }

    @Test
    void mapReplaceFallsBackToTheFormattedToken() throws Exception {
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"MAP_REPLACE\", \"mappings\": { \"111-22-3333\": \"mapped\" }, "
                + "\"fallbackStrategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" }");
        Assertions.assertEquals("SSN mapped and [ssn-" + SSN_TOKEN_16 + "].", filter(policy, "SSN 111-22-3333 and 123-45-6789."));
    }

    @Test
    void zipCodesAndDatesUseTheirFormat() throws Exception {
        final String policy = "{ " + HMAC + ", \"identifiers\": { "
                + "\"zipCode\": { \"zipCodeFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" } ] }, "
                + "\"date\": { \"dateFilterStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" } ] } } }";
        Assertions.assertEquals("Zip [zip-code-" + hmacHex("test-key", "90210").substring(0, 16) + "] on [date-"
                + hmacHex("test-key", "01/05/2020").substring(0, 16) + "].", filter(policy, "Zip 90210 on 01/05/2020."));
    }

    @Test
    void aCsvColumnRuleWritesItsFormatWithTheColumnType() throws Exception {
        final String json = "{ " + HMAC + ", \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"ignore\", "
                + "\"columns\": [ { \"header\": \"member\", \"action\": \"redact\", \"strategies\": [ { \"strategy\": "
                + "\"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" } ] } ] } ] } }";
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] csv = "member,visit\nA-100,x\n".getBytes(StandardCharsets.UTF_8);
        final String out = new String(service.filter(new Gson().fromJson(json, Policy.class), "context", csv,
                MimeType.TEXT_CSV).getDocument(), StandardCharsets.UTF_8);
        final String token = hmacHex("test-key", "A-100").substring(0, 16);
        Assertions.assertEquals("member,visit\n[full-column-" + token + "],x\n", out.replace("\r\n", "\n"));
    }

    @Test
    void aColumnRuleWithAnInvalidFormatIsRefusedWhenThePolicyLoads() {
        final String json = "{ " + HMAC + ", \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"redact\", "
                + "\"unlistedStrategies\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacFormat\": \"%v\" } ] } ] } }";
        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);
        final Policy policy = new Gson().fromJson(json, Policy.class);
        final Exception ex = Assertions.assertThrows(Exception.class,
                () -> loader.getFiltersForPolicy(policy, new HashMap<>()));
        Assertions.assertTrue(ex.getMessage().contains("hmacFormat is %v"), ex.getMessage());
    }

    @Test
    void aPhEyeSpanUsesItsLabelForTheType() throws Exception {
        final PhEyeFilterStrategy strategy = new PhEyeFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.HMAC_SHA256_REPLACE);
        strategy.setHmac(new Hmac("test-key"));
        strategy.setHmacLength(16);
        strategy.setHmacFormat("[%t|%l-%h]");
        final String replacement = strategy.getReplacement(new DefaultContextService(), "PERSON", "context", "Jo Doe",
                new String[0], null, null, null, null).getReplacement();
        Assertions.assertEquals("[person|person-" + hmacHex("test-key", "Jo Doe").substring(0, 16) + "]", replacement);
    }

    // Every filter checks its format when it is built, so a filter added later without the check fails here.
    @ParameterizedTest(name = "{0}")
    @MethodSource("ai.philterd.phileas.services.FpeWiringTest#filters")
    void everyFilterRefusesAnInvalidFormatWhenThePolicyLoads(final String key, final boolean list,
                                                             final String strategiesKey) {

        final String body = "{ " + FpeWiringTest.required(key) + "\"" + strategiesKey
                + "\": [ { \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacFormat\": \"[%t-%v]\" } ] }";
        final Policy policy = new Gson().fromJson("{ " + HMAC + ", \"identifiers\": { \"" + key + "\": "
                + (list ? "[ " + body + " ]" : body) + " } }", Policy.class);
        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);
        final Exception ex = Assertions.assertThrows(Exception.class,
                () -> loader.getFiltersForPolicy(policy, new HashMap<>()), key);
        Assertions.assertTrue(String.valueOf(ex.getMessage()).contains("hmacFormat is [%t-%v]"),
                key + ": " + ex.getMessage());

    }

    // PhiSQL's conformance cases and the messages they expect.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "HMAC_SHA256(format='[%t]')|must contain %h",
            "HMAC_SHA256(format='%h-%v')|must not contain %v",
            "HASH_SHA256(hmacFormat='[%t-%h]')|HMAC format"})
    void phiSqlRefusesAnInvalidFormat(final String strategy, final String message) {
        final Exception ex = Assertions.assertThrows(Exception.class, () -> Policy.fromPhiSQL("""
                CONFIGURE HMAC KEY FROM ENV 'HMAC_KEY';
                REDACT SSN WITH %s;
                """.formatted(strategy)));
        Assertions.assertTrue(String.valueOf(ex.getMessage()).contains(message), ex.getMessage());
    }

    @Test
    void phiSqlCompilesTheFormat() {
        final Policy policy = Policy.fromPhiSQL("""
                CONFIGURE HMAC KEY FROM ENV 'HMAC_KEY';
                REDACT SSN WITH HMAC_SHA256(length=16, format='[%t-%h]');
                """);
        Assertions.assertEquals("[%t-%h]", policy.getIdentifiers().getSsn().getSsnFilterStrategies().get(0).getHmacFormat());
    }


    @Test
    void eachSsnInARunGetsItsOwnToken() throws Exception {
        // https://github.com/philterd/phileas/issues/642: two different SSNs written together get different
        // tokens, and an SSN gets the same token in a run as on its own.
        final String policy = ssnPolicy(HMAC + ", ", "{ \"strategy\": \"HMAC_SHA256_REPLACE\" }");
        final String first = hmacHex("test-key", "123456789");
        final String second = hmacHex("test-key", "456789012");
        Assertions.assertNotEquals(first, second);
        Assertions.assertEquals("SSNs " + first + second + ".", filter(policy, "SSNs 123-45-6789456-78-9012."));
        Assertions.assertEquals("SSN " + second + ".", filter(policy, "SSN 456-78-9012."));
        Assertions.assertEquals("SSN " + first + ".", filter(policy, "SSN 123-45-6789."));
    }

}
