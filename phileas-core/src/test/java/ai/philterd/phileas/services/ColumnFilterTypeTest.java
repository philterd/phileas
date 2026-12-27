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
import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.Tabular;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.CsvFilterService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.ColumnFilterStrategy;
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
import java.util.List;
import java.util.Properties;

/** A {@code redact} column rule's {@code filterType}. */
public class ColumnFilterTypeTest {

    private static final String HMAC = "\"hmac\": { \"key\": \"test-key\" }";
    private static final String HMAC_16 = "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" }";

    private static String columnPolicy(final String identifiers, final String filterType, final String strategy) {
        return "{ " + HMAC + ", \"identifiers\": " + identifiers + ", \"tabular\": { \"sheets\": [ { "
                + "\"unlistedColumns\": \"ignore\", \"columns\": [ { \"header\": \"value\", \"action\": \"redact\", "
                + (filterType == null ? "" : "\"filterType\": \"" + filterType + "\", ")
                + "\"strategies\": [ " + strategy + " ] } ] } ] } }";
    }

    // The replacement of the one data cell of a CSV with the column "value".
    private static String cell(final String policyJson, final String value) throws Exception {
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] csv = ("value,other\n\"" + value + "\",x\n").getBytes(StandardCharsets.UTF_8);
        final String out = new String(service.filter(new Gson().fromJson(policyJson, Policy.class), "context", csv,
                MimeType.TEXT_CSV).getDocument(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        Assertions.assertTrue(out.startsWith("value,other\n") && out.endsWith(",x\n"), out);
        final String field = out.substring("value,other\n".length(), out.length() - ",x\n".length());
        // The input's field is quoted, and the output keeps its quotes.
        Assertions.assertTrue(field.startsWith("\"") && field.endsWith("\""), field);
        return field.substring(1, field.length() - 1);
    }

    private static String text(final String policyJson, final String text) throws Exception {
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(new Gson().fromJson(policyJson, Policy.class), "context", text).getFilteredText();
    }

    // Computed here with the JDK rather than the code under test.
    private static String hmac16(final String value) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-key".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        final StringBuilder hex = new StringBuilder();
        for (final byte b : mac.doFinal(value.getBytes(StandardCharsets.UTF_8))) {
            hex.append(String.format("%02x", b));
        }
        return hex.substring(0, 16);
    }

    @Test
    void theSchemasTestVector() throws Exception {
        // The ssn filter is not defined in identifiers: a redact rule runs no detection.
        Assertions.assertEquals("[ssn-e14a1195aad4a72f]", cell(columnPolicy("{}", "ssn", HMAC_16), "123-45-6789"));
    }

    @Test
    void theColumnsTokenIsTheSsnFiltersTokenInText() throws Exception {
        final String policy = columnPolicy("{ \"ssn\": { \"ssnFilterStrategies\": [ " + HMAC_16 + " ] } }", "ssn", HMAC_16);
        final String column = cell(policy, "123-45-6789");
        Assertions.assertEquals("SSN " + column + ".", text(policy, "SSN 123-45-6789."));
        Assertions.assertEquals(column, cell(policy, "123456789"));
    }

    // The example in word_and_excel.md.
    @Test
    void theDocumentedExample() throws Exception {
        final String json = "{ " + HMAC + ", \"identifiers\": { \"ssn\": { \"ssnFilterStrategies\": [ " + HMAC_16
                + " ] } }, \"tabular\": { \"sheets\": [ { \"columns\": [ { \"header\": \"SSN\", \"action\": \"redact\", "
                + "\"filterType\": \"ssn\", \"strategies\": [ " + HMAC_16 + " ] } ] } ] } }";
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final String out = new String(service.filter(new Gson().fromJson(json, Policy.class), "context",
                "SSN,Notes\n123-45-6789,SSN 123-45-6789\n".getBytes(StandardCharsets.UTF_8), MimeType.TEXT_CSV)
                .getDocument(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        Assertions.assertEquals("SSN,Notes\n[ssn-e14a1195aad4a72f],SSN [ssn-e14a1195aad4a72f]\n", out);
    }

    @Test
    void aDriversLicenseIsUpperCasedWithoutSpacesOrHyphens() throws Exception {
        Assertions.assertEquals("[drivers-license-number-" + hmac16("AB1234") + "]",
                cell(columnPolicy("{}", "driversLicense", HMAC_16), "ab 12-34"));
    }

    @Test
    void spacesAndHyphensInAnAccountNumberDoNotChangeItsToken() throws Exception {
        final String expected = "[financial-account-" + hmac16("884122107") + "]";
        Assertions.assertEquals(expected, cell(columnPolicy("{}", "financialAccount", HMAC_16), "8841-22107"));
        Assertions.assertEquals(expected, cell(columnPolicy("{}", "financialAccount", HMAC_16), "884122107"));
    }

    @Test
    void anEmailAddressIsTrimmedAndLowercased() throws Exception {
        Assertions.assertEquals("[email-address-" + hmac16("jo@example.com") + "]",
                cell(columnPolicy("{}", "emailAddress", HMAC_16), " Jo@Example.com "));
    }

    @Test
    void percentTInTheRedactionFormatIsTheFiltersType() throws Exception {
        final String redact = "{ \"strategy\": \"REDACT\", \"redactionFormat\": \"{{%t}}\" }";
        Assertions.assertEquals("{{ssn}}", cell(columnPolicy("{}", "ssn", redact), "123-45-6789"));
        Assertions.assertEquals("{{medical-record-number}}",
                cell(columnPolicy("{}", "medicalRecordNumber", redact), "MRN-1"));
        Assertions.assertEquals("{{city}}", cell(columnPolicy("{}", "city", redact), "Springfield"));
    }

    @Test
    void withoutFilterTypeACellIsOnlyTrimmedAndPercentTIsFullColumn() throws Exception {
        Assertions.assertEquals("[full-column-" + hmac16("123-45-6789") + "]",
                cell(columnPolicy("{}", null, HMAC_16), " 123-45-6789 "));
        Assertions.assertEquals("{{full-column}}", cell(columnPolicy("{}", null,
                "{ \"strategy\": \"REDACT\", \"redactionFormat\": \"{{%t}}\" }"), "123-45-6789"));
    }

    @Test
    void otherStrategiesAreUnchanged() throws Exception {
        final String mask = "{ \"strategy\": \"MASK\" }";
        Assertions.assertEquals(cell(columnPolicy("{}", null, mask), "123-45-6789"),
                cell(columnPolicy("{}", "ssn", mask), "123-45-6789"));
    }

    // Column filters and document replacements are kept by their strategies' settings.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{ \"strategy\": \"HMAC_SHA256_REPLACE\", \"hmacLength\": 16, \"hmacFormat\": \"[%t-%h]\" }"
                    + "|[full-column-6c6ca2f1c9771ec8]|[ssn-e14a1195aad4a72f]",
            "{ \"strategy\": \"MAP_REPLACE\", \"fallbackStrategy\": \"REDACT\", \"redactionFormat\": \"{{%t}}\" }"
                    + "|{{full-column}}|{{ssn}}"})
    void columnsThatDifferOnlyInFilterTypeShareNoReplacement(final String strategy, final String plain,
                                                            final String typed) throws Exception {
        final String json = "{ " + HMAC + ", \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"ignore\", \"columns\": [ "
                + "{ \"header\": \"a\", \"action\": \"redact\", \"strategies\": [ " + strategy + " ] }, "
                + "{ \"header\": \"b\", \"action\": \"redact\", \"filterType\": \"ssn\", \"strategies\": [ " + strategy + " ] } "
                + "] } ] } }";
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final Policy policy = new Gson().fromJson(json, Policy.class);
        // A second call reuses the column filters the first made.
        for (int call = 0; call < 2; call++) {
            final String out = new String(service.filter(policy, "context",
                    "a,b\n123-45-6789,123-45-6789\n".getBytes(StandardCharsets.UTF_8), MimeType.TEXT_CSV).getDocument(),
                    StandardCharsets.UTF_8).replace("\r\n", "\n");
            Assertions.assertEquals("a,b\n" + plain + "," + typed + "\n", out);
        }
    }

    @Test
    void columnsThatDifferOnlyInFilterTypeShareARandomReplacement() throws Exception {
        final String random = "{ \"strategy\": \"RANDOM_REPLACE\" }";
        final String json = "{ \"tabular\": { \"sheets\": [ { \"unlistedColumns\": \"ignore\", \"columns\": [ "
                + "{ \"header\": \"a\", \"action\": \"redact\", \"strategies\": [ " + random + " ] }, "
                + "{ \"header\": \"b\", \"action\": \"redact\", \"filterType\": \"ssn\", \"strategies\": [ " + random + " ] } "
                + "] } ] } }";
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final String[] row = new String(service.filter(new Gson().fromJson(json, Policy.class), "context",
                "a,b\n123-45-6789,123-45-6789\n".getBytes(StandardCharsets.UTF_8), MimeType.TEXT_CSV).getDocument(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").split("\n")[1].split(",");
        Assertions.assertNotEquals("123-45-6789", row[0]);
        Assertions.assertEquals(row[0], row[1]);
    }

    @Test
    void aStrategyCannotSetTheColumnFilterTypeItself() {
        final String json = "{ \"tabular\": { \"sheets\": [ { \"columns\": [ { \"header\": \"SSN\", "
                + "\"action\": \"redact\", \"strategies\": [ { \"columnFilterType\": \"SSN\" } ] } ] } ] } }";
        final Exception ex = Assertions.assertThrows(Exception.class, () -> new Gson().fromJson(json, Policy.class));
        Assertions.assertTrue(ex.getMessage().contains("unknown key 'columnFilterType'"), ex.getMessage());
    }

    // Each key's type is the one the filter built for that key, and its strategies, give their matches.
    @ParameterizedTest(name = "{0}")
    @MethodSource("ai.philterd.phileas.services.FpeWiringTest#filters")
    void eachKeyHasItsFiltersType(final String key, final boolean list, final String strategiesKey) throws Exception {
        final FilterType type = Tabular.COLUMN_FILTER_TYPES.get(key);
        if (type == null) {
            Assertions.assertTrue(list || List.of("stateAbbreviation", "medicalCondition").contains(key), key);
            return;
        }
        final Policy policy = new Gson().fromJson("{ \"identifiers\": { \"" + key + "\": { \"" + strategiesKey
                + "\": [ { \"strategy\": \"REDACT\" } ] } } }", Policy.class);
        final List<Filter> filters = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null).getFiltersForPolicy(policy, new HashMap<>());
        Assertions.assertEquals(1, filters.size(), key);
        Assertions.assertEquals(type, filters.get(0).getFilterType(), key);
        // A PhEye strategy writes its span's label for %t, not its filter type.
        if (!"person".equals(key)) {
            for (final AbstractFilterStrategy strategy : filters.get(0).getStrategies()) {
                Assertions.assertEquals(type, strategy.getFilterType(), key);
            }
        }
    }

    @Test
    void theFilterTypeIsKeptWhenThePolicyIsWrittenAndReadAgain() throws Exception {
        final Policy policy = new Gson().fromJson(columnPolicy("{}", "ssn", HMAC_16), Policy.class);
        final String json = new Gson().toJson(policy);
        Assertions.assertTrue(json.contains("\"filterType\":\"ssn\""), json);
        Assertions.assertFalse(json.contains("columnFilterType"), json);
        Assertions.assertEquals("[ssn-e14a1195aad4a72f]", cell(json, "123-45-6789"));
    }

    @Test
    void settingTheFilterTypeInCodeReachesTheStrategiesInEitherOrder() {
        final ColumnFilterStrategy first = new ColumnFilterStrategy();
        final Tabular.Column column = new Tabular.Column();
        column.setStrategies(List.of(first));
        column.setFilterType("ssn");
        Assertions.assertEquals(FilterType.SSN, first.getColumnFilterType());

        final ColumnFilterStrategy second = new ColumnFilterStrategy();
        column.setStrategies(List.of(second));
        Assertions.assertEquals(FilterType.SSN, second.getColumnFilterType());

        column.setFilterType(null);
        Assertions.assertNull(second.getColumnFilterType());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ignore", "filter"})
    void aFilterTypeOnAnotherActionIsRefused(final String action) {
        final String json = "{ \"identifiers\": { \"ssn\": {} }, \"tabular\": { \"sheets\": [ { \"columns\": [ { "
                + "\"header\": \"SSN\", \"action\": \"" + action + "\", \"filterType\": \"ssn\""
                + ("filter".equals(action) ? ", \"filters\": [ \"ssn\" ]" : "") + " } ] } ] } }";
        final Exception ex = Assertions.assertThrows(Exception.class, () -> new Gson().fromJson(json, Policy.class));
        Assertions.assertTrue(ex.getMessage().contains("filterType applies only to a redact column rule"),
                ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"pheyes\"", "\"identifiers\"", "\"drivers-license-number\"", "\"stateAbbreviation\"",
            "\"\"", "1", "[ \"ssn\" ]"})
    void aFilterTypeThatIsNotTheKeyOfASingleFilterIsRefused(final String value) {
        final String json = "{ \"tabular\": { \"sheets\": [ { \"columns\": [ { \"header\": \"SSN\", "
                + "\"action\": \"redact\", \"filterType\": " + value + ", \"strategies\": [ {} ] } ] } ] } }";
        final Exception ex = Assertions.assertThrows(Exception.class, () -> new Gson().fromJson(json, Policy.class));
        Assertions.assertTrue(ex.getMessage().contains("filterType must be"), ex.getMessage());
    }

    @Test
    void phiSqlCompilesTheFilterType() throws Exception {
        final Policy policy = Policy.fromPhiSQL("""
                CONFIGURE TABULAR SHEET (headerRows = 1, columns = [
                  (header = 'value', action = 'redact', filterType = 'ssn',
                   strategies = [(strategy = 'REDACT', redactionFormat = '{{%t}}')])
                ]);
                """);
        Assertions.assertEquals("ssn", policy.getTabular().getSheets().get(0).getColumns().get(0).getFilterType());
        Assertions.assertEquals("{{ssn}}", cell(new Gson().toJson(policy), "123-45-6789"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "action = 'redact', filterType = 'drivers-license-number', strategies = [(strategy = 'REDACT')]"
                    + "|filterType must be the identifiers key of a single filter",
            "action = 'ignore', filterType = 'ssn'|filterType applies only to a redact column rule"})
    void phiSqlRefusesAnInvalidFilterType(final String rule, final String message) {
        final Exception ex = Assertions.assertThrows(Exception.class, () -> Policy.fromPhiSQL(
                "CONFIGURE TABULAR SHEET (columns = [(header = 'SSN', " + rule + ")]);"));
        Assertions.assertTrue(String.valueOf(ex.getMessage()).contains(message), ex.getMessage());
    }

}
