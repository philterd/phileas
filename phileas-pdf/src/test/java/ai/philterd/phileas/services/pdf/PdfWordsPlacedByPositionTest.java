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
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import com.google.gson.Gson;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Many PDF writers place each word by position, with a gap in a TJ array or a text object per word, rather than
 * writing space characters. A value with spaces in it must still reach the filters whole and be redacted whole.
 */
public class PdfWordsPlacedByPositionTest {

    private static final String POLICY =
            "{\"identifiers\": {\"ssn\": {}, \"date\": {}, \"streetAddress\": {}, \"phoneNumber\": {}}}";

    private static final float FONT_SIZE = 12;
    private static final float RENDER_DPI = 144;

    enum Layout { SPACE_CHARACTERS, TJ_GAPS, TEXT_OBJECT_PER_WORD }

    static Stream<Arguments> values() {
        final List<Arguments> arguments = new ArrayList<>();
        for (final Layout layout : Layout.values()) {
            arguments.add(Arguments.of(layout, "SSN 123 45 6789 on file.", "123 45 6789", "SSN"));
            arguments.add(Arguments.of(layout, "Born March 15, 2026 in town.", "March 15, 2026", "Born"));
            arguments.add(Arguments.of(layout, "Lives at 123 Main Street now.", "123 Main Street", "Lives"));
            arguments.add(Arguments.of(layout, "Call (410) 555-0199 today.", "(410) 555-0199", "Call"));
        }
        return arguments.stream();
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("values")
    public void aValueWithSpacesIsFoundAndRedactedWhole(final Layout layout, final String sentence,
                                                        final String value, final String kept) throws Exception {

        final byte[] input = document(layout, sentence);

        // The extractor reads the sentence as one line, with a space for each gap between words.
        final List<PdfLine> lines = new PdfTextExtractor().getLines(input);
        Assertions.assertEquals(1, lines.size(), lines.toString());
        Assertions.assertEquals(sentence, lines.get(0).getText());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF);

        final List<Span> spans = result.getExplanation().appliedSpans();
        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(value, spans.get(0).getText());

        // Every glyph of the value, and each gap between its words, is under the redaction box. The first word of
        // the sentence, which is not part of the value, is left visible.
        final BufferedImage page = new PDFRenderer(Loader.loadPDF(result.getDocument())).renderImageWithDPI(0, RENDER_DPI);
        final List<TextPosition> glyphs = glyphs(input);

        final float[] valueArea = area(glyphs, sentence, value);
        Assertions.assertEquals(1.0, darkFraction(page, valueArea), 0.0, "part of " + value + " is visible");

        final float[] keptArea = area(glyphs, sentence, kept);
        Assertions.assertTrue(darkFraction(page, keptArea) < 0.5, kept + " is covered");

    }

    @Test
    public void anSsnDrawnOneDigitToABoxIsReadAsOneLineAndRedacted() throws Exception {

        // An SSN in a comb field: one 12 pt digit to a 14.4 pt box, about 0.6 em apart, with its label well to the left.
        final byte[] input = comb(0);

        final List<PdfLine> lines = new PdfTextExtractor().getLines(input);
        Assertions.assertEquals(List.of("SSN", "5 1 2 4 8 7 3 2 9"), lines.stream().map(PdfLine::getText).toList());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF);
        Assertions.assertEquals(List.of("5 1 2 4 8 7 3 2 9"),
                result.getExplanation().appliedSpans().stream().map(Span::getText).toList());

        // The box covers all nine boxes' digits; the label is left visible.
        final List<TextPosition> glyphs = glyphs(input).stream().filter(g -> !g.getUnicode().isBlank()).toList();
        final BufferedImage page = render(result.getDocument(), 0);
        Assertions.assertEquals(1.0, darkFraction(page, area(glyphs.get(3), glyphs.get(11))), 0.0, "a digit is visible");
        Assertions.assertTrue(darkFraction(page, area(glyphs.get(0), glyphs.get(2))) < 0.5, "the label is covered");

    }

    @Test
    public void ssnsInSideBySideCombsAreEachRedacted() throws Exception {

        // Laid out as the dependents table on Form 1040: 8 pt digits, 11.85 pt apart in a field and 13.6 pt between
        // fields, so the four fields read as one line. https://github.com/philterd/phileas/issues/678
        final List<String> values = List.of("5 1 2 4 8 7 3 2 9", "2 1 7 4 5 6 8 0 3", "9 1 2 7 0 1 2 3 4", "4 0 3 6 1 7 7 7 2");
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                float x = 100;
                for (final String value : values) {
                    for (final String digit : value.split(" ")) {
                        content.beginText();
                        content.setFont(font(), 8);
                        content.newLineAtOffset(x, 700);
                        content.showText(digit);
                        content.endText();
                        x += 11.85f;
                    }
                    x += 1.75f;
                }
            }
            document.save(out);
        }
        final byte[] input = out.toByteArray();

        Assertions.assertEquals(List.of(String.join(" ", values)),
                new PdfTextExtractor().getLines(input).stream().map(PdfLine::getText).toList());

        final BinaryDocumentFilterResult result = service().filter(
                new Gson().fromJson("{\"identifiers\": {\"ssn\": {}, \"itin\": {}}}", Policy.class),
                "context", input, MimeType.APPLICATION_PDF);
        Assertions.assertEquals(List.of("ssn", "ssn", "itin", "ssn"), result.getExplanation().appliedSpans().stream()
                .sorted(Comparator.comparing(Span::getCharacterStart)).map(span -> span.getFilterType().getType()).toList());
        Assertions.assertEquals(values, result.getExplanation().appliedSpans().stream()
                .sorted(Comparator.comparing(Span::getCharacterStart)).map(Span::getText).toList());

        // Every box of each value is covered.
        final List<TextPosition> glyphs = glyphs(input).stream().filter(g -> !g.getUnicode().isBlank()).toList();
        Assertions.assertEquals(36, glyphs.size());
        final BufferedImage page = render(result.getDocument(), 0);
        for (final TextPosition glyph : glyphs) {
            Assertions.assertEquals(1.0, darkFraction(page, area(glyph, glyph)), 0.0, "the digit at " + glyph.getX() + " is visible");
        }

    }

    @Test
    public void anItinInACombWithPrintedEnDashesIsRedacted() throws Exception {

        // Laid out as line 6f of Form W-7: the form prints "ITIN" and an en dash between the groups of boxes, in 7 pt,
        // and the digits are 8 pt, set slightly lower. https://github.com/philterd/phileas/issues/686
        final String value = "9 1 2 \u2013 7 0 \u2013 1 2 3 4";
        final float[] positions = {226.7f, 251.8f, 265.4f, 279.0f, 291.1f, 302.0f, 315.2f, 327.1f, 338.3f, 352.1f, 365.9f, 379.7f};
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                final String[] pieces = ("ITIN " + value).split(" ");
                for (int i = 0; i < pieces.length; i++) {
                    final boolean digit = Character.isDigit(pieces[i].charAt(0));
                    content.beginText();
                    content.setFont(font(), digit ? 8 : 7);
                    content.newLineAtOffset(positions[i], digit ? 699.2f : 700);
                    content.showText(i == 0 ? pieces[i] + " " : pieces[i]);
                    content.endText();
                }
            }
            document.save(out);
        }
        final byte[] input = out.toByteArray();

        Assertions.assertEquals(List.of("ITIN " + value),
                new PdfTextExtractor().getLines(input).stream().map(PdfLine::getText).toList());

        final BinaryDocumentFilterResult result = service().filter(
                new Gson().fromJson("{\"identifiers\": {\"ssn\": {}, \"itin\": {}}}", Policy.class),
                "context", input, MimeType.APPLICATION_PDF);
        Assertions.assertEquals(List.of(value),
                result.getExplanation().appliedSpans().stream().map(Span::getText).toList());
        Assertions.assertEquals("itin", result.getExplanation().appliedSpans().get(0).getFilterType().getType());

        // Every digit and dash is covered, and the label is left visible.
        final List<TextPosition> glyphs = glyphs(input).stream().filter(g -> !g.getUnicode().isBlank()).toList();
        Assertions.assertEquals(15, glyphs.size());
        final BufferedImage page = render(result.getDocument(), 0);
        for (final TextPosition glyph : glyphs.subList(4, 15)) {
            Assertions.assertEquals(1.0, darkFraction(page, area(glyph, glyph)), 0.0, "the glyph at " + glyph.getX() + " is visible");
        }
        Assertions.assertTrue(darkFraction(page, area(glyphs.get(0), glyphs.get(3))) < 0.5, "the label is covered");

    }

    @Test
    public void anSsnPrintedInWidelySpacedGroupsIsNotDetected() throws Exception {

        // With 14.4 pt more between the groups of 3, 2, and 4 boxes, the gaps between groups are about 1.8 em, wider
        // than 1.5 em, so the groups are read as separate lines and no SSN is found. The documentation lists this.
        final List<PdfLine> lines = new PdfTextExtractor().getLines(comb(14.4f));
        Assertions.assertEquals(List.of("SSN", "5 1 2", "4 8", "7 3 2 9"), lines.stream().map(PdfLine::getText).toList());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", comb(14.4f), MimeType.APPLICATION_PDF);
        Assertions.assertTrue(result.getExplanation().appliedSpans().isEmpty());

    }

    // "SSN" at x = 20, then 512487329 one digit to a 14.4 pt box from x = 72, with extra space after the third and
    // fifth boxes, as a form that prints the boxes in groups of 3, 2, and 4.
    private static byte[] comb(final float groupGap) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(font(), FONT_SIZE);
                content.newLineAtOffset(20, 700);
                content.showText("SSN");
                content.endText();
                final String digits = "512487329";
                float x = 72;
                for (int i = 0; i < digits.length(); i++) {
                    if (i == 3 || i == 5) {
                        x += groupGap;
                    }
                    content.beginText();
                    content.setFont(font(), FONT_SIZE);
                    content.newLineAtOffset(x + 4, 700);
                    content.showText(digits.substring(i, i + 1));
                    content.endText();
                    x += 14.4f;
                }
            }
            document.save(out);
        }
        return out.toByteArray();
    }

    @Test
    public void columnsAndTableCellsOnOneBaselineStaySeparateLines() throws Exception {

        // Pieces far apart on one baseline, as in two columns or a table row, are not joined, so no value is matched
        // across them and no box reaches across the gap.
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                final Object[][] pieces = {{72f, "Unit 123"}, {200f, "SSN: 123-45-6789"}, {400f, "45 6789 items"}};
                for (final Object[] piece : pieces) {
                    content.beginText();
                    content.setFont(font(), FONT_SIZE);
                    content.newLineAtOffset((float) piece[0], 700);
                    content.showText((String) piece[1]);
                    content.endText();
                }
            }
            document.save(out);
        }
        final byte[] input = out.toByteArray();

        Assertions.assertEquals(List.of("Unit 123", "SSN: 123-45-6789", "45 6789 items"),
                new PdfTextExtractor().getLines(input).stream().map(PdfLine::getText).toList());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF);

        final Span ssn = result.getExplanation().appliedSpans().stream()
                .filter(span -> span.getText().equals("123-45-6789")).findFirst().orElseThrow();
        Assertions.assertTrue(result.getExplanation().appliedSpans().stream()
                .noneMatch(span -> span.getText().contains("123 45")), result.getExplanation().appliedSpans().toString());
        Assertions.assertTrue(ssn.getUpperRightX() < 320, "the box runs to " + ssn.getUpperRightX());

    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Layout.class, names = {"SPACE_CHARACTERS", "TJ_GAPS"})
    public void aLigatureBeforeAValueLeavesTheBoxOnTheValue(final Layout layout) throws Exception {

        // One glyph reads as "ffi", as a ligature does, so "O€ce" reads as "Office": the line has a character
        // more than glyphs before the value. Each character must still be matched to its own glyph.
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            final PDFont font = ligatureFont(document);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(font, FONT_SIZE);
                content.newLineAtOffset(72, 700);
                if (layout == Layout.SPACE_CHARACTERS) {
                    content.showText("O€ce SSN 123-45-6789");
                } else {
                    content.showTextWithPositioning(new Object[]{"O€ce", -333f, "SSN", -333f, "123-45-6789"});
                }
                content.endText();
            }
            document.save(out);
        }
        final byte[] input = out.toByteArray();

        Assertions.assertEquals("Office SSN 123-45-6789", new PdfTextExtractor().getLines(input).get(0).getText());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF);
        Assertions.assertEquals(List.of("123-45-6789"),
                result.getExplanation().appliedSpans().stream().map(Span::getText).toList());

        // Glyphs: O, the ligature, c, e, S, S, N, then the value's eleven.
        final List<TextPosition> glyphs = glyphs(input).stream().filter(g -> !g.getUnicode().isBlank()).toList();
        final BufferedImage page = render(result.getDocument(), 0);
        Assertions.assertEquals(1.0, darkFraction(page, area(glyphs.get(7), glyphs.get(17))), 0.0, "part of the value is visible");
        Assertions.assertTrue(darkFraction(page, area(glyphs.get(4), glyphs.get(6))) < 0.5, "SSN is covered");

    }

    @Test
    public void aValueOnEachPageIsRedactedOnItsOwnPage() throws Exception {

        final String[][] pages = {{"SSN", "123", "45", "6789"}, {"SSN", "234", "56", "7890"}};
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            for (final String[] words : pages) {
                final PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font(), FONT_SIZE);
                    content.newLineAtOffset(72, 700);
                    content.showTextWithPositioning(new Object[]{words[0], -333f, words[1], -333f, words[2], -333f, words[3]});
                    content.endText();
                }
            }
            document.save(out);
        }
        final byte[] input = out.toByteArray();

        // The words do not run on from one page to the next.
        Assertions.assertEquals(List.of("0:SSN 123 45 6789", "1:SSN 234 56 7890"), new PdfTextExtractor().getLines(input)
                .stream().map(line -> line.getPageNumber() + ":" + line.getText()).toList());

        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF);
        Assertions.assertEquals(List.of("0:123 45 6789", "1:234 56 7890"), result.getExplanation().appliedSpans().stream()
                .map(span -> span.getPageNumber() + ":" + span.getText()).toList());

        for (int page = 0; page < pages.length; page++) {
            final List<TextPosition> glyphs = glyphs(input, page).stream().filter(g -> !g.getUnicode().isBlank()).toList();
            final BufferedImage image = render(result.getDocument(), page);
            Assertions.assertEquals(1.0, darkFraction(image, area(glyphs.get(3), glyphs.get(11))), 0.0, "page " + (page + 1));
            Assertions.assertTrue(darkFraction(image, area(glyphs.get(0), glyphs.get(2))) < 0.5, "page " + (page + 1));
        }

    }

    @Test
    public void aBoundingBoxOverOneWordLeavesOnlyThatWordOutOfTheText() throws Exception {

        // Words placed by position are one line, but a box over one of them still leaves out only its characters.
        final byte[] input = document(Layout.TEXT_OBJECT_PER_WORD, "Mail test@example.com today.");
        final List<TextPosition> glyphs = glyphs(input).stream().filter(g -> !g.getUnicode().isBlank()).toList();
        final TextPosition today = glyphs.get(glyphs.size() - 6);

        final String policy = "{\"identifiers\":{\"emailAddress\":{}},\"graphical\":{\"boundingBoxes\":[{\"x\":"
                + (today.getXDirAdj() - 1) + ",\"y\":696,\"w\":60,\"h\":14,\"page\":1}]}}";
        final BinaryDocumentFilterResult result = service().filter(new Gson().fromJson(policy, Policy.class), "context",
                input, MimeType.APPLICATION_PDF, null, FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT));

        Assertions.assertEquals("Mail {{{REDACTED-email-address}}}", result.getText().getSegments().get(0).getText());

    }

    // Helvetica with a ToUnicode map that reads the glyph for code 0x80 as "ffi".
    private static PDFont ligatureFont(final PDDocument document) throws Exception {
        final PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        final String cmap = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /Ligature def "
                + "/CMapType 2 def\n1 begincodespacerange <00> <FF> endcodespacerange\n"
                + "1 beginbfchar <80> <006600660069> endbfchar\nendcmap CMapName currentdict /CMap defineresource pop end end";
        font.getCOSObject().setItem(COSName.TO_UNICODE,
                new PDStream(document, new ByteArrayInputStream(cmap.getBytes(StandardCharsets.US_ASCII))));
        return font;
    }

    private static BufferedImage render(final byte[] pdf, final int page) throws Exception {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFRenderer(document).renderImageWithDPI(page, RENDER_DPI);
        }
    }

    private static PdfFilterService service() {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null);
    }

    private static PDFont font() {
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    // A one-line page with the sentence written in the given layout.
    private static byte[] document(final Layout layout, final String sentence) throws Exception {

        final String[] words = sentence.split(" ");
        final PDFont font = font();
        final float gap = 4;

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                switch (layout) {
                    case SPACE_CHARACTERS -> {
                        content.beginText();
                        content.setFont(font, FONT_SIZE);
                        content.newLineAtOffset(72, 700);
                        content.showText(sentence);
                        content.endText();
                    }
                    case TJ_GAPS -> {
                        // A TJ number moves the next glyph left by thousandths of an em, so a negative one adds a gap.
                        final List<Object> array = new ArrayList<>();
                        for (int i = 0; i < words.length; i++) {
                            if (i > 0) {
                                array.add(-gap / FONT_SIZE * 1000);
                            }
                            array.add(words[i]);
                        }
                        content.beginText();
                        content.setFont(font, FONT_SIZE);
                        content.newLineAtOffset(72, 700);
                        content.showTextWithPositioning(array.toArray());
                        content.endText();
                    }
                    case TEXT_OBJECT_PER_WORD -> {
                        float x = 72;
                        for (final String word : words) {
                            content.beginText();
                            content.setFont(font, FONT_SIZE);
                            content.newLineAtOffset(x, 700);
                            content.showText(word);
                            content.endText();
                            x += font.getStringWidth(word) / 1000 * FONT_SIZE + gap;
                        }
                    }
                }
            }
            document.save(out);
        }
        return out.toByteArray();

    }

    // Every glyph on the first page, in reading order, without any separator PDFBox adds.
    private static List<TextPosition> glyphs(final byte[] pdf) throws Exception {
        return glyphs(pdf, 0);
    }

    // Every glyph on a page, counting from 0, in reading order, without any separator PDFBox adds.
    private static List<TextPosition> glyphs(final byte[] pdf, final int page) throws Exception {
        final List<TextPosition> glyphs = new ArrayList<>();
        final PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> textPositions) {
                glyphs.addAll(textPositions);
            }
        };
        stripper.setSortByPosition(true);
        stripper.setStartPage(page + 1);
        stripper.setEndPage(page + 1);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            stripper.writeText(document, new OutputStreamWriter(new ByteArrayOutputStream()));
        }
        return glyphs;
    }

    // The area of the glyphs of a part of the sentence, which has one glyph per character other than spaces.
    private static float[] area(final List<TextPosition> glyphs, final String sentence, final String part) {
        final List<TextPosition> visible = glyphs.stream().filter(g -> !g.getUnicode().isBlank()).toList();
        final int start = sentence.substring(0, sentence.indexOf(part)).replace(" ", "").length();
        final int count = part.replace(" ", "").length();
        return area(visible.get(start), visible.get(start + count - 1));
    }

    // The area {left, top, right, bottom}, in points from the page's top left, from the first glyph to the last and
    // from their baseline up most of a glyph's height. It stops 1 pt inside the glyphs' outer edges, where a glyph
    // has no ink and a box that ends exactly there is blurred by the redacted page's raster and JPEG compression.
    private static float[] area(final TextPosition first, final TextPosition last) {
        final float baseline = first.getYDirAdj();
        final float height = first.getHeightDir();
        return new float[]{first.getXDirAdj() + 1, baseline - height * 0.7f,
                last.getXDirAdj() + last.getWidthDirAdj() - 1, baseline - height * 0.2f};
    }

    // The share of points sampled across the area that are dark.
    private static double darkFraction(final BufferedImage page, final float[] area) {
        final float scale = RENDER_DPI / 72;
        int dark = 0;
        int sampled = 0;
        for (float x = area[0]; x <= area[2]; x += 0.5f) {
            for (float y = area[1]; y <= area[3]; y += 0.5f) {
                final int rgb = page.getRGB(Math.round(x * scale), Math.round(y * scale));
                final int luminance = (((rgb >> 16) & 0xff) * 299 + ((rgb >> 8) & 0xff) * 587 + (rgb & 0xff) * 114) / 1000;
                sampled++;
                if (luminance < 80) {
                    dark++;
                }
            }
        }
        return (double) dark / sampled;
    }

}
