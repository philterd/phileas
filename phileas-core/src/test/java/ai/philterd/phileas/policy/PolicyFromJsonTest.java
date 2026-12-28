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
package ai.philterd.phileas.policy;

import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public class PolicyFromJsonTest {

    /** Stands for a sensitive value, and is never expected in a message. */
    private static final String SECRET = "Invented Person";

    private static InvalidPolicySchemaException refused(final String json) {
        final InvalidPolicySchemaException ex =
                Assertions.assertThrows(InvalidPolicySchemaException.class, () -> Policy.fromJson(json));
        Assertions.assertFalse(ex.getMessage().contains(SECRET), ex.getMessage());
        Assertions.assertFalse(ex.getErrors().toString().contains(SECRET), ex.getErrors().toString());
        Assertions.assertNull(ex.getCause(), "the cause can quote a value");
        return ex;
    }

    private static List<String> locations(final String json) {
        return refused(json).getErrors().stream().map(PolicySchemaError::location).toList();
    }

    private static List<String> messages(final String json) {
        return refused(json).getErrors().stream().map(PolicySchemaError::message).toList();
    }

    private static String ssn(final String strategy) {
        return "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[" + strategy + "]}}}";
    }

    private static String column(final String rule) {
        return "{\"identifiers\":{\"ssn\":{}},\"tabular\":{\"sheets\":[{\"columns\":[" + rule + "]}]}}";
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{\"identifiers\":{\"ssnn\":{}}} | identifiers.ssnn",
            "{\"identifers\":{\"ssn\":{}}} | identifers",
            "{\"identifiers\":{\"physicianName\":{}}} | identifiers.physicianName",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategy\":[]}}} | identifiers.ssn.ssnFilterStrategy",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"SCRAMBLE\"}]}}} | identifiers.ssn.ssnFilterStrategies[0].strategy",
            "{\"config\":{\"analysis\":{\"identification\":true}}} | config.analysis.identification",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"MASK\",\"maskChar\":\"#\"}]}}} | identifiers.ssn.ssnFilterStrategies[0].maskChar",
            "{\"identifiers\":{\"zipCode\":{\"zipCodeFilterStrategies\":[{\"strategy\":\"TRUNCATE\",\"digits\":3}]}}} | identifiers.zipCode.zipCodeFilterStrategies[0].digits",
            "{\"identifiers\":{\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftDayz\":3}]}}} | identifiers.date.dateFilterStrategies[0].shiftDayz"
    })
    public void namesTheLocation(final String json, final String location) {
        Assertions.assertEquals(List.of(location), locations(json));
        Assertions.assertTrue(refused(json).getMessage().contains("\n  " + location + " is not "));
    }

    @Test
    public void givesTheKeywordAndProperty() {

        PolicySchemaError error = refused("{\"identifiers\":{\"ssnn\":{}}}").getErrors().get(0);
        Assertions.assertEquals("additionalProperties", error.keyword());
        Assertions.assertEquals("ssnn", error.property());

        error = refused(column("{\"index\":1}")).getErrors().get(0);
        Assertions.assertEquals("tabular.sheets[0].columns[0]", error.location());
        Assertions.assertEquals("required", error.keyword());
        Assertions.assertEquals("action", error.property());

    }

    @Test
    public void reportsEveryErrorUpToTheLimit() {

        Assertions.assertEquals(List.of("identifers", "identifiers.ssn.ssnFilterStrategies[0].strategy", "identifiers.ssnn"),
                locations("""
                        {"identifers": {}, "identifiers": {"ssnn": {}, "ssn": {"ssnFilterStrategies": [{"strategy": "SCRAMBLE"}]}}}"""));

        final int limit = InvalidPolicySchemaException.MAX_LISTED_ERRORS;
        Assertions.assertEquals(limit + 1, refused(unknownKeys(limit)).getMessage().lines().count());

        final InvalidPolicySchemaException ex = refused(unknownKeys(limit + 3));
        Assertions.assertEquals(limit + 3, ex.getErrors().size());
        Assertions.assertEquals(limit + 2, ex.getMessage().lines().count());
        Assertions.assertTrue(ex.getMessage().endsWith("\n  and 3 more."), ex.getMessage());

    }

    private static String unknownKeys(final int count) {
        return IntStream.range(0, count).mapToObj(i -> "\"typo" + i + "\":1").collect(Collectors.joining(",", "{", "}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // type, enum, pattern, not, and maximum.
            "{\"identifiers\":{\"ssn\":{\"windowSize\":\"Invented Person\"}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"Invented Person\"}]}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"HMAC_SHA256_REPLACE\",\"hmacFormat\":\"Invented Person\"}]}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"HMAC_SHA256_REPLACE\",\"hmacFormat\":\"%h %v Invented Person\"}]}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"MASK\",\"maskCharacter\":\"Invented Person\"}]}}}",
            "{\"identifiers\":{\"pheyes\":[{\"thresholds\":{\"Invented Person\":7}}]}}",
            "{\"generators\":{\"Invented Person\":{\"type\":\"Invented Person\"}}}",
            "{\"classifiers\":{\"Invented Person\":{\"typo\":1}}}",
            // Not JSON.
            "{\"ignored\":[{\"terms\":[\"Invented Person]}]}",
            "{\"ignored\": Invented Person}",
            // Matches the schema, and Gson's or Phileas's own message quotes the value.
            "{\"config\":{\"csv\":{\"encoding\":\"Invented Person\"}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"MAP_REPLACE\",\"mappings\":{\"Invented Person\":\"a\",\"Invented Person\":\"b\"}}]}}}",
            "{\"identifiers\":{\"ssn\":{}},\"tabular\":{\"sheets\":[{\"columns\":[{\"header\":\"Invented Person\",\"action\":\"ignore\"},{\"header\":\"Invented Person\",\"action\":\"ignore\"}]}]}}"
    })
    public void neverQuotesAValue(final String json) {
        // refused() checks the message and the errors.
        Assertions.assertFalse(refused(json).getErrors().isEmpty());
    }

    @Test
    public void aKeyTheAuthorChoseIsGivenByPosition() {
        Assertions.assertEquals(List.of("identifiers.ssn.ssnFilterStrategies[0].mappings.(entry 2)"),
                locations(ssn("{\"strategy\":\"MAP_REPLACE\",\"mappings\":{\"a\":\"b\",\"" + SECRET + "\":5}}")));
        // A key that is also a setting's name is still the author's.
        Assertions.assertEquals(List.of("identifiers.ssn.ssnFilterStrategies[0].mappings.(entry 1)"),
                locations(ssn("{\"strategy\":\"MAP_REPLACE\",\"mappings\":{\"strategy\":5}}")));
    }

    @Test
    public void aValueOnlyPhileasRefusesIsLocated() {
        Assertions.assertEquals(List.of("config.csv.encoding"),
                locations("{\"identifiers\":{\"ssn\":{}},\"config\":{\"csv\":{\"encoding\":\"" + SECRET + "\"}}}"));
        Assertions.assertEquals(List.of("identifiers.ssn.windowSize"),
                locations("{\"identifiers\":{\"ein\":{},\"ssn\":{\"windowSize\":99999999999}}}"));
        // Two settings that conflict.
        Assertions.assertEquals(List.of("config.csv"),
                locations("{\"identifiers\":{\"ssn\":{}},\"config\":{\"csv\":{\"delimiter\":\";\",\"quote\":\";\"}}}"));
    }

    @Test
    public void describesRulesBetweenSettings() {
        final String strategy = "identifiers.ssn.ssnFilterStrategies[0]";
        Assertions.assertEquals(List.of(strategy + ".hmacLength is not allowed with the strategy's other settings."),
                messages(ssn("{\"strategy\":\"REDACT\",\"hmacLength\":16}")));
        final String rule = "tabular.sheets[0].columns[0]";
        Assertions.assertEquals(List.of(rule + " needs exactly one of header, index."),
                messages(column("{\"header\":\"" + SECRET + "\",\"index\":1,\"action\":\"ignore\"}")));
        Assertions.assertEquals(List.of(rule + " cannot have filters with its other settings."),
                messages(column("{\"index\":1,\"action\":\"ignore\",\"filters\":[\"ssn\"]}")));
        Assertions.assertTrue(messages("{\"identifiers\":{\"identifiers\":[{\"pattern\":\"a\",\"validator\":\"x\"}]}}")
                .contains("identifiers.identifiers[0].validator does not have a form the schema allows."));
    }

    @Test
    public void anUnknownKeyIsOneShortLine() {
        final String message = refused("{\"a\\nb" + "c".repeat(500) + "\":1}").getMessage();
        Assertions.assertEquals(2, message.lines().count(), message);
        Assertions.assertTrue(message.length() < 300, message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "{", "{} x", "{'identifiers':{}}", "null", "[]", "5"})
    public void refusesWhatIsNotAPolicy(final String json) {
        Assertions.assertEquals(1, refused(json).getErrors().size());
        Assertions.assertFalse(PolicySchema.validate(json));
    }

    @Test
    public void refusesNull() {
        Assertions.assertEquals("The policy is not valid JSON.", refused(null).getErrors().get(0).message());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"name\":\"intake\",\"identifiers\":{\"ssn\":{}}}",
            "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"MAP_REPLACE\",\"mappings\":{\"a\":\"b\"}}]},"
                    + "\"zipCode\":{\"zipCodeFilterStrategy\":[{\"strategy\":\"TRUNCATE\",\"truncateLeaveCharacters\":3}]}}}",
            "{\"metadata\":{\"author\":\"records\"},\"identifiers\":{\"identifiers\":[{\"pattern\":\"[0-9]+\",\"validator\":\"luhn\"}]},"
                    + "\"config\":{\"csv\":{\"delimiter\":\";\"}},\"ignored\":[{\"name\":\"n\",\"terms\":[\"t\"]}]}"
    })
    public void aValidPolicyLoadsAsThroughGson(final String json) {
        final Gson gson = new Gson();
        final Policy policy = Policy.fromJson(json);
        Assertions.assertEquals(gson.toJson(gson.fromJson(json, Policy.class)), gson.toJson(policy));
    }

    @Test
    public void nameIsAllowedOnlyAtTheTop() {
        Assertions.assertEquals(List.of("identifiers.name"), locations("{\"name\":\"a\",\"identifiers\":{\"name\":\"b\"}}"));
        // The schema does not define it, so the schema check alone reports it.
        Assertions.assertEquals(List.of("name"),
                PolicySchema.check("{\"name\":\"a\"}").stream().map(PolicySchemaError::location).toList());
    }

}
