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
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.PolicySchema;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Properties;

/**
 * With {@code config.ocr.textSource} set to {@code ocr}, the {@code ssn} and {@code itin} filters detect a number OCR
 * spaced unevenly, after a label (philterd/phileas#679). All numbers are invented.
 */
public class OcrTextSourceTest {

    @ParameterizedTest
    @ValueSource(strings = {"51248732 9", "5124873 2 9", "512487 32 9", "5 12487329", "5 1 2 48 7329", "512 487329"})
    public void anUnevenSsnAfterALabelIsDetected(final String number) throws Exception {
        assertFound("ssn", number, "Your social security number " + number);
    }

    @ParameterizedTest
    @ValueSource(strings = {"912701 234", "9 12701234", "91270123 4", "9127 0 1 2 3 4"})
    public void anUnevenItinAfterALabelIsDetected(final String number) throws Exception {
        assertFound("itin", number, "ITIN: " + number);
        // An ITIN goes in the same fields as an SSN.
        assertFound("itin", number, "Your social security number " + number);
    }

    @ParameterizedTest
    @ValueSource(strings = {"social security number", "SOCIAL SECURITY NO.", "Social Security #", "SSN", "SSN:", "ssn", "ITIN",
            "SS#", "SS #", "SS No.", "Soc. Sec. No.", "Soc Sec Number"})
    public void eachLabelCounts(final String label) throws Exception {
        assertFound("ssn", "51248732 9", label + " 51248732 9");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"digital"})
    public void withoutOcrTextNothingChanges(final String textSource) throws Exception {
        Assertions.assertEquals(List.of(), spans(textSource, "Your social security number 51248732 9"));
        Assertions.assertEquals(List.of(), spans(textSource, "ITIN: 912701 234"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // No label.
            "51248732 9", "from Schedule 8812 19 236", "Form(s) 4972 3 0 16 0",
            // Not a label for a number, or part of a word.
            "Social security benefits 51248 7329", "Social security wages 51248 7329", "CLASSN 51248732 9", "bass no 51248732 9",
            // The label comes after the number, or on another line of text with no positions.
            "51248732 9 is the SSN", "SSN\n51248732 9", "SSN\r\n51248732 9",
            // More or fewer than nine digits.
            "SSN 51248732 91", "SSN 1 51248732 9", "SSN 5124873 2 9 1", "SSN 5124873 2",
            // Touching what joins or marks another kind of number.
            "SSN $51248732 9", "SSN 51248732 9.50", "SSN 51248732 9,000", "SSN 1/51248732 9", "SSN 51248732 9-1", "SSN A51248732 9",
            // Two spaces in a gap.
            "SSN 51248732  9",
            // The area, group, and serial checks.
            "SSN 00048732 9", "SSN 6 6648732 9", "SSN 51200732 9", "SSN 512 0 07329", "SSN 51248000 0"})
    public void otherNumbersAreNotDetected(final String text) throws Exception {
        Assertions.assertEquals(List.of(), spans("ocr", text));
    }

    @Test
    public void theLabelMustBeWithinSixtyCharacters() throws Exception {
        final String number = "51248732 9";
        assertFound("ssn", number, "SSN" + ".".repeat(59) + " " + number);
        Assertions.assertEquals(List.of(), spans("ocr", "SSN" + ".".repeat(60) + " " + number));
        // A label cut where the search starts is not one.
        Assertions.assertEquals(List.of(), spans("ocr", "x".repeat(200) + "SSN" + ".".repeat(20) + " " + number));
    }

    @Test
    public void theOtherFormsKeepTheirConfidence() throws Exception {

        for (final String number : List.of("512487329", "512-48-7329", "512 48 7329", "5 1 2 4 8 7 3 2 9", "512.48.7329")) {
            final String text = "SSN " + number;
            Assertions.assertEquals(1, spans("ocr", text).size(), text);
            Assertions.assertEquals(spans("digital", text).get(0).getConfidence(), spans("ocr", text).get(0).getConfidence(), text);
        }

    }

    @Test
    public void onlyValidRangesStillApplies() throws Exception {

        final String policy = "{\"config\": {\"ocr\": {\"textSource\": \"ocr\"}}, \"identifiers\": {\"itin\": {\"onlyValidRanges\": true}}}";

        Assertions.assertEquals(1, spans(new Gson().fromJson(policy, Policy.class), "ITIN 912701 234").size());
        Assertions.assertEquals(0, spans(new Gson().fromJson(policy, Policy.class), "ITIN 912101 234").size());

    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"textSource\": \"auto\"}", "{\"textSource\": \"OCR\"}", "{\"textSource\": true}",
            "{\"textsource\": \"ocr\"}", "\"ocr\""})
    public void anInvalidSettingIsRefused(final String ocr) {
        final String policy = "{\"config\": {\"ocr\": " + ocr + "}, \"identifiers\": {}}";
        Assertions.assertThrows(JsonParseException.class, () -> new Gson().fromJson(policy, Policy.class));
        Assertions.assertFalse(PolicySchema.validate(policy));
    }

    @Test
    public void theSettingIsInTheSchemaAndSurvivesSerialization() {

        final Policy policy = policy("ocr");
        final Policy read = new Gson().fromJson(new Gson().toJson(policy), Policy.class);

        Assertions.assertTrue(read.getConfig().getOcr().isOcrText());
        Assertions.assertTrue(PolicySchema.validate("{\"config\": {\"ocr\": {\"textSource\": \"ocr\"}}, \"identifiers\": {}}"));
        // Filters are cached by policy, so the setting must be in the key.
        Assertions.assertNotEquals(policy("digital").getCacheKey(), policy.getCacheKey());

    }

    @Test
    @Timeout(20)
    public void longRepetitiveTextIsFiltered() throws Exception {
        Assertions.assertEquals(List.of(), spans("ocr", "SSN " + "1 ".repeat(50_000)));
        Assertions.assertEquals(List.of(), spans("ocr", "SSN" + " ".repeat(100_000) + "51248732 9"));
        Assertions.assertEquals(5_000, spans("ocr", "SSN 51248732 9 x ".repeat(5_000)).size());
    }

    private static void assertFound(final String type, final String number, final String text) throws Exception {
        final List<Span> spans = spans("ocr", text);
        Assertions.assertEquals(1, spans.size(), text);
        Assertions.assertEquals(type, spans.get(0).getFilterType().getType());
        Assertions.assertEquals(number, spans.get(0).getText());
        // The label does not raise it, so it is below the 0.70 and 0.75 of the one-digit-to-a-box forms.
        Assertions.assertEquals(0.65, spans.get(0).getConfidence());
    }

    private static Policy policy(final String textSource) {
        return new Gson().fromJson("{" + (textSource == null ? "" : "\"config\": {\"ocr\": {\"textSource\": \"" + textSource
                + "\"}}, ") + "\"identifiers\": {\"ssn\": {}, \"itin\": {}}}", Policy.class);
    }

    private static List<Span> spans(final String textSource, final String text) throws Exception {
        return spans(policy(textSource), text);
    }

    private static List<Span> spans(final Policy policy, final String text) throws Exception {
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text).getExplanation().appliedSpans();
    }

}
