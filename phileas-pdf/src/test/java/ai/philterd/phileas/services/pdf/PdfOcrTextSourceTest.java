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
 * In a PDF whose text came from OCR, an unevenly spaced SSN or ITIN is detected when its label is directly over it
 * (philterd/phileas#679). All numbers are invented.
 */
class PdfOcrTextSourceTest {

    private static final String LABEL = "Social security number";
    private static final String NUMBER = "51248732 9";

    @Test
    void aLabelDirectlyOverTheNumberCounts() throws Exception {

        final byte[] input = document(text(0, 400, 700, LABEL), text(0, 404, 688, NUMBER));

        Assertions.assertEquals(List.of(NUMBER), found("ocr", input));
        Assertions.assertEquals(List.of(), found("digital", input));

    }

    @Test
    void aLabelOnTheSameLineCounts() throws Exception {
        Assertions.assertEquals(List.of(NUMBER), found("ocr", document(text(0, 72, 700, "SSN " + NUMBER))));
    }

    @ParameterizedTest
    @CsvSource({"329, false", "331, true", "400, true", "439, true", "441, false"})
    void theNumberStartsNearWhereTheLabelDoes(final float x, final boolean expected) throws Exception {
        // From 70 points left to 40 points right of the label at 400.
        Assertions.assertEquals(expected ? List.of(NUMBER) : List.of(),
                found("ocr", document(text(0, 400, 700, LABEL), text(0, x, 688, NUMBER))));
    }

    @ParameterizedTest
    @CsvSource({"35, true", "37, false", "-12, false"})
    void theLabelIsAboveAndNear(final float drop, final boolean expected) throws Exception {
        Assertions.assertEquals(expected ? List.of(NUMBER) : List.of(),
                found("ocr", document(text(0, 400, 700, LABEL), text(0, 400, 700 - drop, NUMBER))));
    }

    @Test
    void aLineBetweenTheLabelAndTheNumberBreaksThem() throws Exception {

        Assertions.assertEquals(List.of(), found("ocr", document(text(0, 400, 700, LABEL), text(0, 400, 688, "Account number"),
                text(0, 400, 676, NUMBER))));
        // One in another column, at the same height, does not.
        Assertions.assertEquals(List.of(NUMBER), found("ocr", document(text(0, 400, 700, LABEL), text(0, 72, 688, "Pat Avery"),
                text(0, 400, 676, NUMBER))));

    }

    @Test
    void theNumbersOwnLineIsNotBetween() throws Exception {

        // On a tilted scan, a line starts higher than the number at its end.
        final byte[] input = document(text(0, 400, 700, LABEL), text(0, 380, 690, "Avery"),
                text(0, 384 + width("Avery"), 687, NUMBER));

        Assertions.assertTrue(new PdfTextExtractor().getLines(input).stream()
                .anyMatch(line -> line.getText().trim().equals("Avery " + NUMBER)));
        Assertions.assertEquals(List.of(NUMBER), found("ocr", input));

    }

    @Test
    void aLabelLaterInALongLineAboveCounts() throws Exception {

        // OCR reads the row of labels as one line. Only the number under the SSN's label is labeled.
        final String row = "First name and middle initial Last name ";
        final float x = 72 + width(row);
        final byte[] input = document(text(0, 72, 700, row + LABEL), text(0, 72, 688, "8812 19 236"), text(0, x, 688, NUMBER));

        Assertions.assertEquals(List.of(NUMBER), found("ocr", input));

    }

    @Test
    void aLabelOnThePageBeforeDoesNotCount() throws Exception {
        Assertions.assertEquals(List.of(), found("ocr", document(text(0, 400, 700, LABEL), text(1, 400, 688, NUMBER))));
    }

    @Test
    void theRedactedPdfDoesNotHaveTheNumber() throws Exception {

        final byte[] redacted = service().filter(policy("ocr"), "context",
                document(text(0, 400, 700, LABEL), text(0, 404, 688, NUMBER)), MimeType.APPLICATION_PDF).getDocument();

        Assertions.assertTrue(new PdfTextExtractor().getLines(redacted).stream()
                .noneMatch(line -> line.getText().contains("51248732")));

    }

    private static float width(final String text) throws Exception {
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA).getStringWidth(text) / 1000 * 8;
    }

    private static List<String> found(final String textSource, final byte[] input) throws Exception {
        return service().filter(policy(textSource), "context", input, MimeType.APPLICATION_PDF).getExplanation()
                .appliedSpans().stream().map(Span::getText).toList();
    }

    private static PdfFilterService service() {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null);
    }

    private static Policy policy(final String textSource) {
        return new Gson().fromJson("{" + (textSource == null ? "" : "\"config\": {\"ocr\": {\"textSource\": \"" + textSource
                + "\"}}, ") + "\"identifiers\": {\"ssn\": {}, \"itin\": {}}}", Policy.class);
    }

    private static Object[] text(final int page, final float x, final float y, final String text) {
        return new Object[]{page, x, y, text};
    }

    private static byte[] document(final Object[]... texts) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (final Object[] text : texts) {
                while (document.getNumberOfPages() <= (int) text[0]) {
                    document.addPage(new PDPage());
                }
                try (PDPageContentStream content = new PDPageContentStream(document, document.getPage((int) text[0]),
                        PDPageContentStream.AppendMode.APPEND, true)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 8);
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
