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
package ai.philterd.phileas.services.pdf;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import com.google.gson.Gson;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Properties;

/**
 * In a PDF, a value found only after a cue word is found when the cue word is on a line before it on its page
 * (philterd/phileas#695).
 */
class PdfCueWordsAcrossLinesTest {

    private static final float LEADING = 14;

    @Test
    void aLabelOnTheLineAboveCounts() throws Exception {
        Assertions.assertEquals(List.of("123456"), found(control(5), page("Control number", "123456")));
    }

    @Test
    void aLabelOnTheSameLineCounts() throws Exception {
        Assertions.assertEquals(List.of("123456"), found(control(5), page("Order 654321", "Control number 123456")));
    }

    @Test
    void aCueWordAcrossALineBreakCounts() throws Exception {
        Assertions.assertEquals(List.of("123456"), found(control(5), page("Control", "number 123456")));
    }

    @Test
    void aLabelOnTheLineBelowDoesNotCount() throws Exception {
        Assertions.assertEquals(List.of(), found(control(5), page("123456", "Control number")));
    }

    @Test
    void theWindowCountsTokensAcrossLines() throws Exception {

        // The cue word's two words, and three on the line between.
        final byte[] input = page("Control number", "of this form", "123456");

        Assertions.assertEquals(List.of("123456"), found(control(5), input));
        Assertions.assertEquals(List.of(), found(control(4), input));

    }

    @Test
    void aLabelInAnotherColumnCounts() throws Exception {

        // The page is read across, so the label comes before the value though it is not above it.
        final byte[] input = document(new Object[][]{{0, 72f, 700f, "Control number"}, {0, 320f, 700 - LEADING, "123456"}});

        Assertions.assertEquals(List.of("123456"), found(control(5), input));

    }

    @Test
    void aLabelOnThePageBeforeDoesNotCount() throws Exception {

        final byte[] input = document(new Object[][]{{0, 72f, 700f, "Control number"}, {1, 72f, 700 - LEADING, "123456"}});

        Assertions.assertEquals(List.of(), found(control(5), input));

    }

    @Test
    void aValueThatWrapsOntoTheNextLineCounts() throws Exception {

        final String policy = identifiers(identifier("control", "[0-9]{4}-\\\\s?[0-9]{4}", "Control number", 5));

        Assertions.assertEquals(List.of("1234-", "5678"), found(policy, page("Control number", "1234-", "5678")));

    }

    @Test
    void theNearerCueWordOnAnotherLineWins() throws Exception {

        final String policy = identifiers(identifier("control", "[0-9]{6}", "Control", 5),
                identifier("order", "[0-9]{6}", "Order", 5));

        Assertions.assertEquals(List.of("order"), filter(policy, page("Control", "Order", "123456")).stream()
                .map(Span::getClassification).toList());
        Assertions.assertEquals(List.of("control"), filter(policy, page("Order", "Control", "123456")).stream()
                .map(Span::getClassification).toList());

    }

    @ParameterizedTest
    @CsvSource({"healthPlanMemberId, Member ID, XJ4417203", "medicalRecordNumber, MRN, 00482913",
            "deviceIdentifier, Serial No:, SN-998877", "financialAccount, Account, 884122107"})
    void theBuiltInCueWordFiltersFindALabelOnTheLineAbove(final String filter, final String label,
                                                                final String value) throws Exception {

        final String policy = "{\"identifiers\": {\"" + filter + "\": {}}}";

        Assertions.assertEquals(List.of(value), found(policy, page(label, value)));
        Assertions.assertEquals(List.of(), found(policy, page("Reference", value)));

    }

    @ParameterizedTest
    @CsvSource({"82 1234567", "821234567"})
    void anEinIsFoundWithItsLabelAboveOrBeside(final String ein) throws Exception {

        final String policy = "{\"identifiers\": {\"ein\": {}, \"ssn\": {}}}";
        final String label = "Employer identification number (EIN)";

        for (final byte[] input : List.of(page(label, ein),
                document(new Object[][]{{0, 72f, 700f, label}, {0, 320f, 700f, ein}}))) {
            final List<Span> spans = filter(policy, input);
            Assertions.assertEquals(List.of(ein), spans.stream().map(Span::getText).toList());
            Assertions.assertEquals(FilterType.EIN, spans.get(0).getFilterType());
        }

        // As on Form 1099: the recipient's number is not the one the payer's label is for.
        final List<Span> row = filter(policy, document(new Object[][]{{0, 40f, 700f, "PAYER'S TIN"}, {0, 200f, 700f, "RECIPIENT'S TIN"},
                {0, 40f, 700 - LEADING, ein}, {0, 200f, 700 - LEADING, "512487329"}}));
        Assertions.assertEquals(List.of(FilterType.EIN, FilterType.SSN), row.stream().map(Span::getFilterType).toList());

    }

    @Test
    void theListRuleAppliesToOneLine() throws Exception {

        final String policy = "{\"identifiers\": {\"medicalRecordNumber\": {}}}";

        Assertions.assertEquals(List.of("00482913"), found(policy, page("MRN 00482913, 12-3456")));
        Assertions.assertEquals(List.of("00482913"), found(policy, page("MRN", "00482913, 12-3456")));
        // A line is filtered alone, so a value in another shape on the next line is detected.
        Assertions.assertEquals(List.of("00482913", "12-3456"), found(policy, page("MRN 00482913,", "12-3456")));

    }

    private static String control(final int windowSize) {
        return identifiers(identifier("control", "\\\\b[0-9]{6}\\\\b", "Control number", windowSize));
    }

    private static String identifier(final String classification, final String pattern, final String cueWord,
                                     final int windowSize) {
        return "{\"classification\": \"" + classification + "\", \"pattern\": \"" + pattern + "\", \"cueWords\": [\""
                + cueWord + "\"], \"windowSize\": " + windowSize + "}";
    }

    private static String identifiers(final String... identifiers) {
        return "{\"identifiers\": {\"identifiers\": [" + String.join(", ", identifiers) + "]}}";
    }

    private static List<String> found(final String policy, final byte[] input) throws Exception {
        return filter(policy, input).stream().map(Span::getText).toList();
    }

    private static List<Span> filter(final String policy, final byte[] input) throws Exception {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(new Gson().fromJson(policy, Policy.class), "context", input,
                MimeType.APPLICATION_PDF).getExplanation().appliedSpans();
    }

    // One page with each text on its own line.
    private static byte[] page(final String... lines) throws Exception {
        final Object[][] texts = new Object[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            texts[i] = new Object[]{0, 72f, 700 - i * LEADING, lines[i]};
        }
        return document(texts);
    }

    // Texts as {page, x, y, text}.
    private static byte[] document(final Object[][] texts) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (final Object[] text : texts) {
                while (document.getNumberOfPages() <= (int) text[0]) {
                    document.addPage(new PDPage());
                }
                try (PDPageContentStream content = new PDPageContentStream(document, document.getPage((int) text[0]),
                        PDPageContentStream.AppendMode.APPEND, true)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset((float) text[1], (float) text[2]);
                    content.showText((String) text[3]);
                    content.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }

}
