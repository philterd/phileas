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
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Properties;

/**
 * A custom identifier with {@code cueWords} finds only the values after one of them (philterd/phileas#695).
 */
class IdentifierCueWordsEndToEndTest {

    private static final String SIX_DIGITS = "\\\\b[0-9]{6}\\\\b";

    @Test
    void onlyAValueAfterACueWordIsFound() throws Exception {

        final String policy = identifiers(identifier("control", SIX_DIGITS, "\"Control number\"", 5));

        Assertions.assertEquals("order 654321, control number: <control>",
                filter(policy, "order 654321, control number: 123456"));
        // The cue word comes after the value.
        Assertions.assertEquals("123456 is the control number", filter(policy, "123456 is the control number"));
        // Whole words only.
        Assertions.assertEquals("control numbers 123456", filter(policy, "control numbers 123456"));

    }

    @Test
    void withoutCueWordsEveryMatchIsFound() throws Exception {
        Assertions.assertEquals("order <control>, control number: <control>",
                filter(identifiers(identifier("control", SIX_DIGITS, null, 5)), "order 654321, control number: 123456"));
    }

    @Test
    void theWindowCountsTokensAndPunctuation() throws Exception {

        // Two words of the cue word, two others, and a dot are five tokens.
        final String text = "Control number is here . 123456";

        Assertions.assertEquals("Control number is here . <control>",
                filter(identifiers(identifier("control", SIX_DIGITS, "\"Control number\"", 5)), text));
        Assertions.assertEquals(text,
                filter(identifiers(identifier("control", SIX_DIGITS, "\"Control number\"", 4)), text));

    }

    @Test
    void theWindowEndsAtTheGroup() throws Exception {

        // The match starts before the cue word, and the group after it.
        final String policy = identifiers(identifier("control", "Box d Control number ([0-9]{6})",
                "\"Control number\"", 5).replace("\"pattern\"", "\"groupNumber\": 1, \"pattern\""));

        Assertions.assertEquals("Box d Control number <control>", filter(policy, "Box d Control number 123456"));

    }

    @Test
    void aValueInAListIsFoundWhateverItsFormat() throws Exception {
        Assertions.assertEquals("Wages <amount> <amount> and <amount>", filter(identifiers(
                identifier("amount", "\\\\b[0-9][0-9,]*\\\\.[0-9]{2}\\\\b", "\"wages\"", 5)),
                "Wages 950.00 1,250.00 and 1,024,000.00"));
    }

    @Test
    void theIdentifierWithTheNearerCueWordIsKept() throws Exception {

        final String control = identifier("control", SIX_DIGITS, "\"Control\"", 5);
        final String order = identifier("order", SIX_DIGITS, "\"Order\"", 5);

        for (final String policy : new String[]{identifiers(control, order), identifiers(order, control)}) {
            Assertions.assertEquals("Control or Order <order>", filter(policy, "Control or Order 123456"));
            Assertions.assertEquals("Order or Control <control>", filter(policy, "Order or Control 123456"));
        }

    }

    @Test
    void identifiersWithOneClassificationAreStillCompared() throws Exception {

        // The longer value has the farther cue word, and would be kept if the two were taken for one filter.
        final String longer = identifier("number", "[0-9]{6}-[0-9]{2}", "\"Control\"", 5);
        final String shorter = identifier("number", SIX_DIGITS, "\"Order\"", 5);

        Assertions.assertEquals("Control or Order <number>-78", filter(identifiers(longer, shorter),
                "Control or Order 123456-78"));

    }

    @Test
    void theNearerCueWordIsKeptAgainstAnotherCueWordFilter() throws Exception {

        final String policy = "{\"identifiers\": {\"medicalRecordNumber\": {\"medicalRecordNumberFilterStrategies\": ["
                + "{\"strategy\": \"STATIC_REPLACE\", \"staticReplacement\": \"<mrn>\"}]}, \"identifiers\": ["
                + identifier("control", SIX_DIGITS, "\"Control\"", 5) + "]}}";

        Assertions.assertEquals("MRN or Control <control>", filter(policy, "MRN or Control 123456"));
        Assertions.assertEquals("Control or MRN <mrn>", filter(policy, "Control or MRN 123456"));

    }

    @Test
    void anIdentifierDoesNotGiveWayToAnSsn() throws Exception {

        // A higher priority keeps the identifier, where a medical record number would give way to the SSN.
        final String ssn = "\"ssn\": {\"ssnFilterStrategies\": [{\"strategy\": \"STATIC_REPLACE\", "
                + "\"staticReplacement\": \"<ssn>\"}]}, ";
        final String pattern = "[0-9]{3}-[0-9]{2}-[0-9]{4}";
        final String identifier = "{\"identifiers\": {" + ssn + "\"identifiers\": ["
                + identifier("control", pattern, "\"Control\"", 5).replace("\"pattern\"", "\"priority\": 10, \"pattern\"")
                + "]}}";
        final String recordNumber = "{\"identifiers\": {" + ssn + "\"medicalRecordNumber\": {\"priority\": 10, "
                + "\"patterns\": [\"" + pattern + "\"], \"cueWords\": [\"Control\"], "
                + "\"medicalRecordNumberFilterStrategies\": [{\"strategy\": \"STATIC_REPLACE\", "
                + "\"staticReplacement\": \"<mrn>\"}]}}}";

        Assertions.assertEquals("Control <control>", filter(identifier, "Control 123-45-6789"));
        Assertions.assertEquals("Control <ssn>", filter(recordNumber, "Control 123-45-6789"));

    }

    @Test
    void theSpanKeepsItsTypeAndClassification() throws Exception {

        final Span span = result(identifiers(identifier("control", SIX_DIGITS, "\"Control\"", 5)), "Control 123456")
                .getExplanation().appliedSpans().get(0);

        Assertions.assertEquals(FilterType.IDENTIFIER, span.getFilterType());
        Assertions.assertEquals("control", span.getClassification());
        Assertions.assertEquals("123456", span.getText());

    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"\"", "\" \"", "\"\\t\"", "\"\\u00a0\"", "\"\\u0085\"", "\"Control\", \" \"", "null"})
    void anEmptyListOrABlankCueWordIsRefused(final String cueWords) {

        final String policy = identifiers(identifier("control", SIX_DIGITS, cueWords, 5));

        // Refused before any text is filtered, so even with no text.
        final IllegalArgumentException e = Assertions.assertThrows(IllegalArgumentException.class,
                () -> filter(policy, ""));

        Assertions.assertTrue(e.getMessage().contains("control"), e.getMessage());

    }

    @Test
    void aCueWordOfPunctuationCounts() throws Exception {
        Assertions.assertEquals("654321 # <control>",
                filter(identifiers(identifier("control", SIX_DIGITS, "\"#\"", 5)), "654321 # 123456"));
    }

    private static String identifier(final String classification, final String pattern, final String cueWords,
                                     final int windowSize) {
        return "{\"classification\": \"" + classification + "\", \"pattern\": \"" + pattern + "\", "
                + (cueWords == null ? "" : "\"cueWords\": [" + cueWords + "], ") + "\"windowSize\": " + windowSize
                + ", \"identifierFilterStrategies\": [{\"strategy\": \"STATIC_REPLACE\", \"staticReplacement\": \"<"
                + classification + ">\"}]}";
    }

    private static String identifiers(final String... identifiers) {
        return "{\"identifiers\": {\"identifiers\": [" + String.join(", ", identifiers) + "]}}";
    }

    private static String filter(final String policy, final String text) throws Exception {
        return result(policy, text).getFilteredText();
    }

    private static TextFilterResult result(final String policy, final String text) throws Exception {
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(new Gson().fromJson(policy, Policy.class), "context", text);
    }

}
