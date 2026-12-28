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
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Values printed over a form's blank line of underscores, or over space characters.
 * https://github.com/philterd/phileas/issues/691
 */
public class PdfBlankLinesTest {

    private static final PDFont HELVETICA = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDFont TIMES = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
    private static final PDFont COURIER = new PDType1Font(Standard14Fonts.FontName.COURIER);

    private static final String UNDERSCORES = "_".repeat(45);
    private static final String SPACES = " ".repeat(80);
    private static final String POLICY = "{\"identifiers\":{\"emailAddress\":{},\"phoneNumber\":{},\"ssn\":{}}}";

    @FunctionalInterface
    private interface Drawing {
        void draw(PDPageContentStream content) throws Exception;
    }

    static Stream<Arguments> blankLines() {
        final List<Arguments> arguments = new ArrayList<>();
        for (final String blankLine : List.of(UNDERSCORES, SPACES, "_ ".repeat(28))) {
            for (final boolean valueFirst : new boolean[]{false, true}) {
                for (final int turned : new int[]{0, 90, 180, 270}) {
                    arguments.add(Arguments.of(blankLine, valueFirst, turned));
                }
            }
        }
        return arguments.stream();
    }

    @ParameterizedTest(name = "[{index}] over \"{0}\", value first={1}, turned={2}")
    @MethodSource("blankLines")
    void valuesOverABlankLine(final String blankLine, final boolean valueFirst, final int turned) throws Exception {

        final String values = "jane_roe@example.com  555-867-5309";

        // Wherever the value's characters fall on the blank line's, and whatever fonts they are in.
        for (final PDFont font : List.of(HELVETICA, TIMES, COURIER)) {
            for (float shift = 0; shift < 7; shift += 0.45f) {
                final float x = 140 + shift;
                final String text = text(document(turned, content -> {
                    write(content, HELVETICA, 12, 72, "Email");
                    if (valueFirst) {
                        write(content, font, 10, x, values);
                    }
                    write(content, HELVETICA, 12, 110, blankLine);
                    if (!valueFirst) {
                        write(content, font, 10, x, values);
                    }
                }));
                Assertions.assertTrue((" " + text + " ").contains(" " + values + " "), font.getName() + " " + shift + ": " + text);
            }
        }

    }

    @ParameterizedTest
    @ValueSource(strings = {"_", " "})
    void redactsValuesOverABlankLine(final String blank) throws Exception {

        final byte[] input = document(0, content -> {
            write(content, HELVETICA, 12, 72, "Email");
            write(content, HELVETICA, 12, 110, blank.equals("_") ? UNDERSCORES : SPACES);
            write(content, HELVETICA, 10, 143, "jane_roe@example.com  555-867-5309");
        });
        final BinaryDocumentFilterResult result = filter(input);

        Assertions.assertEquals(List.of("jane_roe@example.com", "555-867-5309"), texts(result));

        try (PDDocument output = Loader.loadPDF(result.getDocument())) {

            Assertions.assertFalse(new PDFTextStripper().getText(output).contains("jane"));

            // Black over the whole of both values, and the label is left.
            final BufferedImage image = new PDFRenderer(output).renderImageWithDPI(0, 144);
            final float email = HELVETICA.getStringWidth("jane_roe@example.com") / 100;
            final float phone = 143 + HELVETICA.getStringWidth("jane_roe@example.com  ") / 100;
            assertBlack(image, 144, 143 + email);
            assertBlack(image, phone + 1, phone + HELVETICA.getStringWidth("555-867-5309") / 100);
            Assertions.assertTrue((image.getRGB(2 * 105, 2 * (792 - 603)) & 0xFF) > 200);

        }

    }

    // An SSN next to an underscore is not detected, so the blank line's must not touch the value.
    @ParameterizedTest
    @ValueSource(floats = {0, 0.5f, 3, 20.2f, 33.35f})
    void readsTheBlankLineApartFromAValueAndItsLabel(final float shift) throws Exception {

        final float line = 72 + HELVETICA.getStringWidth("SSN") * 0.012f;
        final byte[] input = document(0, content -> {
            write(content, HELVETICA, 12, 72, "SSN" + UNDERSCORES);
            write(content, HELVETICA, 12, line + shift, "123-45-6789");
        });

        Assertions.assertEquals(List.of("123-45-6789"), texts(filter(input)), text(input));

    }

    @Test
    void valueWrittenAWordAtATime() throws Exception {
        final String text = text(document(0, content -> {
            write(content, HELVETICA, 12, 72, "Name " + UNDERSCORES);
            write(content, HELVETICA, 12, 120, "John");
            write(content, HELVETICA, 12, 150, "Q.");
            write(content, HELVETICA, 12, 168, "Smith");
        }));
        Assertions.assertTrue(text.contains(" John Q. Smith "), text);
    }

    @Test
    void firstCharacterOverASpaceInAnEmptyCell() throws Exception {
        Assertions.assertEquals("02/01/26", text(document(0, content -> {
            write(content, HELVETICA, 10, 172, " ");
            write(content, HELVETICA, 10, 169, "02/01/26");
        })));
    }

    @Test
    void valueWrittenTwiceForABoldEffect() throws Exception {
        final String text = text(document(0, content -> {
            write(content, HELVETICA, 12, 72, UNDERSCORES);
            write(content, HELVETICA, 12, 90, "jane_roe@example.com and more");
            write(content, HELVETICA, 12, 90.3f, "jane_roe@example.com and more");
        }));
        Assertions.assertTrue(text.contains(" jane_roe@example.com and more "), text);
    }

    @Test
    void keepsUnderscoresAndSpacesWithNothingOverThem() throws Exception {

        final String line = "Email ____________ or jane_roe@example.com, _x_  twice";
        Assertions.assertEquals(line, text(document(0, content -> write(content, HELVETICA, 12, 72, line))));

        // Drawn twice for a bold effect, each is read once.
        Assertions.assertEquals(line, text(document(0, content -> {
            write(content, HELVETICA, 12, 72, line);
            write(content, HELVETICA, 12, 72.3f, line);
        })));

    }

    // A value's underscores and spaces may be drawn after its letters, which then only touch them.
    @ParameterizedTest
    @ValueSource(strings = {"jane_roe@example.com", "my_file_name", "John Q Smith"})
    void keepsUnderscoresAndSpacesDrawnSeparately(final String value) throws Exception {
        Assertions.assertEquals(value, text(document(0, content -> {
            for (final boolean blanks : new boolean[]{false, true}) {
                float x = 72;
                for (final String character : value.split("")) {
                    if (blanks == (character.equals("_") || character.equals(" "))) {
                        write(content, HELVETICA, 12, x, character);
                    }
                    x += HELVETICA.getStringWidth(character) * 0.012f;
                }
            }
        })));
    }

    @Test
    void textDrawnOutOfReadingOrder() throws Exception {
        final byte[] input = document(0, content -> {
            write(content, HELVETICA, 12, 400, "last");
            write(content, HELVETICA, 12, 200, "555-867-5309");
            write(content, HELVETICA, 12, 72, "First");
            write(content, HELVETICA, 12, 180, UNDERSCORES.substring(0, 20));
        });
        final String text = text(input).replaceAll("[ _|]+", " ");
        Assertions.assertEquals("First 555-867-5309 last", text);
    }

    private static void write(final PDPageContentStream content, final PDFont font, final float size, final float x,
                              final String text) throws Exception {
        content.beginText();
        content.setFont(font, size);
        content.newLineAtOffset(x, 600);
        content.showText(text);
        content.endText();
    }

    private static byte[] document(final int turned, final Drawing drawing) throws Exception {
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                switch (turned) {
                    case 90 -> content.transform(new Matrix(0, 1, -1, 0, 612, 0));
                    case 180 -> content.transform(new Matrix(-1, 0, 0, -1, 612, 792));
                    case 270 -> content.transform(new Matrix(0, -1, 1, 0, 0, 792));
                    default -> { }
                }
                drawing.draw(content);
            }
            final ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private static String text(final byte[] document) throws Exception {
        return new PdfTextExtractor().getLines(document).stream().map(PdfLine::getText).collect(Collectors.joining(" | "));
    }

    private static BinaryDocumentFilterResult filter(final byte[] document) throws Exception {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(new Gson().fromJson(POLICY, Policy.class), "context", document,
                MimeType.APPLICATION_PDF);
    }

    private static List<String> texts(final BinaryDocumentFilterResult result) {
        return result.getExplanation().appliedSpans().stream().map(Span::getText).toList();
    }

    private static void assertBlack(final BufferedImage image, final float from, final float to) {
        for (int x = (int) Math.ceil(from * 2); x < to * 2; x++) {
            for (int y = 599; y < 608; y++) {
                Assertions.assertTrue((image.getRGB(x, 2 * (792 - y)) & 0xFF) < 60, x / 2f + "," + y);
            }
        }
    }

}
