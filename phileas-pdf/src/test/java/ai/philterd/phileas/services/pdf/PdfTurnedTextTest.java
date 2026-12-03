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
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import com.google.gson.Gson;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Text turned by its text matrix, as in a label running up the side of a form, is redacted where it is drawn, on
 * pages with and without a {@code /Rotate}. See issue #570.
 */
public class PdfTurnedTextTest {

    private static final String POLICY = "{\"identifiers\": {\"ssn\": {}}}";
    private static final String VALUE = "123-45-6789";

    private static final PDFont FONT = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final float FONT_SIZE = 12;
    private static final float RENDER_DPI = 144;

    // The sentence starts at the middle of a Letter page, so it stays on the page whichever way it runs.
    private static final PDRectangle PAGE = PDRectangle.LETTER;
    private static final float ORIGIN_X = 306;
    private static final float ORIGIN_Y = 396;

    static Stream<Arguments> turns() {
        final List<Arguments> arguments = new ArrayList<>();
        for (final int pageRotation : List.of(0, 90, 180, 270)) {
            for (final int turn : List.of(0, 90, 180, 270)) {
                // The value in the middle of the line, and at its end.
                arguments.add(Arguments.of(pageRotation, turn, "SSN " + VALUE + " kept", List.of("SSN", "kept")));
                arguments.add(Arguments.of(pageRotation, turn, "Kept SSN " + VALUE, List.of("Kept", "SSN")));
            }
        }
        return arguments.stream();
    }

    @ParameterizedTest(name = "/Rotate {0}, text turned {1}: {2}")
    @MethodSource("turns")
    public void turnedTextIsRedactedWhereItIsDrawn(final int pageRotation, final int turn, final String sentence,
                                                   final List<String> kept) throws Exception {
        assertRedactedWhereDrawn(document(pageRotation, turn, sentence, false), pageRotation, turn, sentence, VALUE, kept);
    }

    @ParameterizedTest(name = "text turned {0}")
    @ValueSource(ints = {0, 90, 180, 270})
    public void turnedTextPlacedWordByWordIsRedactedWhereItIsDrawn(final int turn) throws Exception {

        // The words are placed with TJ gaps one space wide, so they are drawn where the space characters put them.
        final String sentence = "SSN 123 45 6789 kept";
        assertRedactedWhereDrawn(document(0, turn, sentence, true), 0, turn, sentence, "123 45 6789", List.of("SSN", "kept"));

    }

    private static void assertRedactedWhereDrawn(final byte[] input, final int pageRotation, final int turn,
                                                 final String sentence, final String value,
                                                 final List<String> kept) throws Exception {

        final BinaryDocumentFilterResult result = new PdfFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null)
                .filter(new Gson().fromJson(POLICY, Policy.class), "context", input, MimeType.APPLICATION_PDF);

        Assertions.assertEquals(List.of(value), result.getExplanation().appliedSpans().stream().map(Span::getText).toList());

        final BufferedImage page;
        try (PDDocument document = Loader.loadPDF(result.getDocument())) {
            page = new PDFRenderer(document).renderImageWithDPI(0, RENDER_DPI);
        }

        // None of the value's glyphs is left visible, and the words around it are not covered.
        Assertions.assertEquals(1.0, darkFraction(page, pageRotation, turn, sentence, value), 0.0, "part of the value is visible");
        for (final String word : kept) {
            Assertions.assertTrue(darkFraction(page, pageRotation, turn, sentence, word) < 0.5, word + " is covered");
        }

    }

    /*
     * A Letter page with the given rotation and the sentence turned counterclockwise by the given degrees, written
     * with space characters or with each word placed one space's width after the last.
     */
    private static byte[] document(final int pageRotation, final int turn, final String sentence,
                                   final boolean wordByWord) throws Exception {

        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            final PDPage page = new PDPage(PAGE);
            page.setRotation(pageRotation);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(FONT, FONT_SIZE);
                content.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(turn), ORIGIN_X, ORIGIN_Y));
                if (wordByWord) {
                    final List<Object> array = new ArrayList<>();
                    for (final String word : sentence.split(" ")) {
                        if (!array.isEmpty()) {
                            array.add(-FONT.getStringWidth(" "));
                        }
                        array.add(word);
                    }
                    content.showTextWithPositioning(array.toArray());
                } else {
                    content.showText(sentence);
                }
                content.endText();
            }
            document.save(out);
            return out.toByteArray();
        }

    }

    /*
     * The share of points sampled over a part of the sentence that are dark on the rendered page. The points run
     * along the part's baseline from 1 pt after its start to 1 pt before its end, and from a fifth of an em above the
     * baseline to three fifths, where its glyphs are, turned with the text and then with the page.
     */
    private static double darkFraction(final BufferedImage image, final int pageRotation, final int turn,
                                       final String sentence, final String part) throws Exception {

        final int index = sentence.indexOf(part);
        final float start = width(sentence.substring(0, index)) + 1;
        final float end = width(sentence.substring(0, index + part.length())) - 1;

        final double cos = Math.cos(Math.toRadians(turn));
        final double sin = Math.sin(Math.toRadians(turn));

        int dark = 0;
        int sampled = 0;
        for (float along = start; along <= end; along += 0.5f) {
            for (float up = FONT_SIZE / 5; up <= FONT_SIZE * 3 / 5; up += 0.5f) {

                final double x = ORIGIN_X + along * cos - up * sin;
                final double y = ORIGIN_Y + along * sin + up * cos;
                final double[] shown = shown(pageRotation, x, y);

                final float scale = RENDER_DPI / 72;
                final int rgb = image.getRGB((int) Math.round(shown[0] * scale), (int) Math.round(shown[1] * scale));
                final int luminance = (((rgb >> 16) & 0xff) * 299 + ((rgb >> 8) & 0xff) * 587 + (rgb & 0xff) * 114) / 1000;
                sampled++;
                if (luminance < 80) {
                    dark++;
                }

            }
        }
        return (double) dark / sampled;

    }

    // Where a point in the page's user space is shown, in points from the top left of the page as it is displayed.
    private static double[] shown(final int pageRotation, final double x, final double y) {
        final float width = PAGE.getWidth();
        final float height = PAGE.getHeight();
        return switch (pageRotation) {
            case 90 -> new double[]{y, x};
            case 180 -> new double[]{width - x, y};
            case 270 -> new double[]{height - y, width - x};
            default -> new double[]{x, height - y};
        };
    }

    private static float width(final String text) throws Exception {
        return FONT.getStringWidth(text) / 1000 * FONT_SIZE;
    }

}
