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
 * pages with and without a {@code /Rotate} and with a crop box that does not start at the origin.
 */
public class PdfTurnedTextTest {

    private static final String POLICY = "{\"identifiers\": {\"ssn\": {}}}";
    private static final String REPLACEMENT_POLICY = "{\"identifiers\": {\"ssn\": {}}, \"config\": {\"pdf\": {\"showReplacement\": true}}}";
    private static final String VALUE = "123-45-6789";

    private static final PDFont FONT = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final float FONT_SIZE = 12;
    private static final float RENDER_DPI = 144;

    // The sentence starts at the middle of a Letter page, so it stays on the page whichever way it runs, and inside
    // the crop box that starts away from the page's origin.
    private static final PDRectangle PAGE = PDRectangle.LETTER;
    private static final PDRectangle OFFSET_CROP = new PDRectangle(100, 100, 412, 592);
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

    static Stream<Arguments> pageTurns() {
        final List<Arguments> arguments = new ArrayList<>();
        for (final int pageRotation : List.of(0, 90, 180, 270)) {
            for (final int turn : List.of(0, 90, 180, 270)) {
                arguments.add(Arguments.of(pageRotation, turn));
            }
        }
        return arguments.stream();
    }

    @ParameterizedTest(name = "/Rotate {0}, text turned {1}: {2}")
    @MethodSource("turns")
    public void turnedTextIsRedactedWhereItIsDrawn(final int pageRotation, final int turn, final String sentence,
                                                   final List<String> kept) throws Exception {
        assertRedactedWhereDrawn(document(PAGE, pageRotation, turn, sentence, false), PAGE, pageRotation, turn,
                sentence, VALUE, kept);
    }

    @ParameterizedTest(name = "text turned {0}")
    @ValueSource(ints = {0, 90, 180, 270})
    public void turnedTextPlacedWordByWordIsRedactedWhereItIsDrawn(final int turn) throws Exception {

        // The words are placed with TJ gaps one space wide, so they are drawn where the space characters put them.
        final String sentence = "SSN 123 45 6789 kept";
        assertRedactedWhereDrawn(document(PAGE, 0, turn, sentence, true), PAGE, 0, turn, sentence, "123 45 6789",
                List.of("SSN", "kept"));

    }

    @ParameterizedTest(name = "/Rotate {0}, text turned {1}")
    @MethodSource("pageTurns")
    public void textOnAPageWhoseCropBoxStartsAwayFromTheOriginIsRedactedWhereItIsDrawn(final int pageRotation,
                                                                                     final int turn) throws Exception {

        // PDFBox measures glyphs from the crop box's corner, and the box is drawn in the page's user space.
        final String sentence = "SSN " + VALUE + " kept";
        assertRedactedWhereDrawn(document(OFFSET_CROP, pageRotation, turn, sentence, false), OFFSET_CROP, pageRotation,
                turn, sentence, VALUE, List.of("SSN", "kept"));

    }

    @ParameterizedTest(name = "/Rotate {0}, text turned {1}")
    @MethodSource("pageTurns")
    public void replacementIsWrittenAlongTheText(final int pageRotation, final int turn) throws Exception {

        final String sentence = "SSN " + VALUE + " kept";
        final BufferedImage page = render(filter(REPLACEMENT_POLICY, document(PAGE, pageRotation, turn, sentence, false)));

        // The replacement's light glyphs on the box spread along the text, not across it.
        final int index = sentence.indexOf(VALUE);
        final float start = width(sentence.substring(0, index)) + 1;
        final float end = width(sentence.substring(0, index + VALUE.length())) - 1;

        float minAlong = Float.MAX_VALUE, maxAlong = -Float.MAX_VALUE, minUp = Float.MAX_VALUE, maxUp = -Float.MAX_VALUE;
        for (float along = start; along <= end; along += 0.5f) {
            for (float up = -2; up <= 9; up += 0.5f) {
                if (luminance(page, PAGE, pageRotation, turn, along, up) > 175) {
                    minAlong = Math.min(minAlong, along);
                    maxAlong = Math.max(maxAlong, along);
                    minUp = Math.min(minUp, up);
                    maxUp = Math.max(maxUp, up);
                }
            }
        }

        Assertions.assertTrue(maxAlong > minAlong, "no replacement is drawn on the box");
        Assertions.assertTrue(maxAlong - minAlong > 3 * (maxUp - minUp), "the replacement does not run along the text");

    }

    private static void assertRedactedWhereDrawn(final byte[] input, final PDRectangle cropBox, final int pageRotation,
                                                 final int turn, final String sentence, final String value,
                                                 final List<String> kept) throws Exception {

        final BinaryDocumentFilterResult result = filter(POLICY, input);

        Assertions.assertEquals(List.of(value), result.getExplanation().appliedSpans().stream().map(Span::getText).toList());

        final BufferedImage page = render(result);

        // None of the value's glyphs is left visible, and the words around it are not covered.
        Assertions.assertEquals(1.0, darkFraction(page, cropBox, pageRotation, turn, sentence, value), 0.0, "part of the value is visible");
        for (final String word : kept) {
            Assertions.assertTrue(darkFraction(page, cropBox, pageRotation, turn, sentence, word) < 0.5, word + " is covered");
        }

    }

    private static BinaryDocumentFilterResult filter(final String policy, final byte[] input) throws Exception {
        return new PdfFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null)
                .filter(new Gson().fromJson(policy, Policy.class), "context", input, MimeType.APPLICATION_PDF);
    }

    private static BufferedImage render(final BinaryDocumentFilterResult result) throws Exception {
        try (PDDocument document = Loader.loadPDF(result.getDocument())) {
            return new PDFRenderer(document).renderImageWithDPI(0, RENDER_DPI);
        }
    }

    /*
     * A Letter page with the given crop box and rotation, and the sentence turned counterclockwise by the given
     * degrees, written with space characters or with each word placed one space's width after the last.
     */
    private static byte[] document(final PDRectangle cropBox, final int pageRotation, final int turn,
                                   final String sentence, final boolean wordByWord) throws Exception {

        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            final PDPage page = new PDPage(PAGE);
            page.setCropBox(cropBox);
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
     * baseline to three fifths, where its glyphs are.
     */
    private static double darkFraction(final BufferedImage image, final PDRectangle cropBox, final int pageRotation,
                                       final int turn, final String sentence, final String part) throws Exception {

        final int index = sentence.indexOf(part);
        final float start = width(sentence.substring(0, index)) + 1;
        final float end = width(sentence.substring(0, index + part.length())) - 1;

        int dark = 0;
        int sampled = 0;
        for (float along = start; along <= end; along += 0.5f) {
            for (float up = FONT_SIZE / 5; up <= FONT_SIZE * 3 / 5; up += 0.5f) {
                sampled++;
                if (luminance(image, cropBox, pageRotation, turn, along, up) < 80) {
                    dark++;
                }
            }
        }
        return (double) dark / sampled;

    }

    // The luminance on the rendered page of a point along the sentence's baseline and up from it, turned with the
    // text and then with the page.
    private static int luminance(final BufferedImage image, final PDRectangle cropBox, final int pageRotation,
                                 final int turn, final float along, final float up) {

        final double cos = Math.cos(Math.toRadians(turn));
        final double sin = Math.sin(Math.toRadians(turn));
        final double x = ORIGIN_X + along * cos - up * sin;
        final double y = ORIGIN_Y + along * sin + up * cos;
        final double[] shown = shown(cropBox, pageRotation, x, y);

        final float scale = RENDER_DPI / 72;
        final int rgb = image.getRGB((int) Math.round(shown[0] * scale), (int) Math.round(shown[1] * scale));
        return (((rgb >> 16) & 0xff) * 299 + ((rgb >> 8) & 0xff) * 587 + (rgb & 0xff) * 114) / 1000;

    }

    // Where a point in the page's user space is shown, in points from the top left of the crop box as it is displayed.
    private static double[] shown(final PDRectangle cropBox, final int pageRotation, final double userX,
                                  final double userY) {
        final double x = userX - cropBox.getLowerLeftX();
        final double y = userY - cropBox.getLowerLeftY();
        final float width = cropBox.getWidth();
        final float height = cropBox.getHeight();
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
