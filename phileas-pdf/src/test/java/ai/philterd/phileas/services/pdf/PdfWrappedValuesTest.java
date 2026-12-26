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
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import ai.philterd.phileas.services.strategies.rules.DateFilterStrategy;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A value that wraps from one line onto the next is found whole and redacted on both lines.
 */
public class PdfWrappedValuesTest {

    private static final float FONT_SIZE = 12;
    private static final float LEADING = 14;
    private static final float RENDER_DPI = 144;

    private static final String POLICY = "{\"identifiers\": {\"ssn\": {}, \"date\": {}, \"streetAddress\": {}, "
            + "\"pheyes\": [{\"phEyeConfiguration\": {\"endpoint\": \"http://localhost:18080\", \"labels\": [\"Person\"]}}]}}";

    @Test
    public void aWrappedDateIsRedactedOnBothLines() throws Exception {
        assertRedactedOnBothLines("The applicant was born on March 3,", "1961, in town.", "March 3,", "1961", "born", "in town.");
    }

    @Test
    public void aWrappedSsnIsRedactedOnBothLines() throws Exception {
        // Broken after a hyphen, as a typesetter breaks it. The SSN filter allows a line break only there.
        assertRedactedOnBothLines("Her number is SSN 123-45-", "6789 on file.", "123-45-", "6789", "Her", "on file.");
    }

    @Test
    public void aWrappedNameIsRedactedOnBothLines() throws Exception {
        assertRedactedOnBothLines("The applicant was Jane", "Example, of this town.", "Jane", "Example", "applicant", "of this town.");
    }

    @Test
    public void aValueThatDoesNotWrapIsFoundAsBefore() throws Exception {

        final byte[] input = document(new Object[][]{{72f, 700f, "Born on March 3, 1961 here."}, {72f, 700 - LEADING, "SSN 123-45-6789 on file."}});

        final List<Span> spans = filter(input).getExplanation().appliedSpans();

        Assertions.assertEquals(List.of("March 3, 1961", "123-45-6789"), spans.stream().map(Span::getText).toList());

    }

    @Test
    public void aWrappedStreetAddressIsNotDetected() throws Exception {

        // A street address is matched on one line only (philterd/phileas#474), so one that wraps is not found. The
        // documentation lists this as a limit.
        final byte[] input = document(new Object[][]{{72f, 700f, "She lives at 123 North Maple"}, {72f, 700 - LEADING, "Avenue this year."}});

        Assertions.assertTrue(filter(input).getExplanation().appliedSpans().stream()
                .noneMatch(span -> span.getFilterType() == FilterType.STREET_ADDRESS));

    }

    @Test
    public void textInTheNextColumnIsNotJoinedToALine() throws Exception {

        // In reading order the right column's first line comes just before the left column's second, but text does
        // not wrap from one column into the other. The right column's own lines are joined.
        final byte[] input = document(new Object[][]{
                {72f, 700f, "Notes on the case"}, {320f, 700f, "The hearing was on March 3,"},
                {72f, 700 - LEADING, "1961 people attended."}, {320f, 700 - LEADING, "2026, in court."}});

        final List<Span> spans = filter(input).getExplanation().appliedSpans();

        Assertions.assertEquals(List.of("March 3,", "2026"), spans.stream().map(Span::getText).toList());
        Assertions.assertTrue(spans.stream().allMatch(span -> span.getFilterType() == FilterType.DATE));

    }

    @Test
    public void linesFarApartAreNotJoined() throws Exception {

        // Two and a half ems apart, as between paragraphs, the lines are not one wrapped line.
        final byte[] input = document(new Object[][]{{72f, 700f, "The hearing was on March 3,"}, {72f, 700 - 2.5f * FONT_SIZE, "1961 people attended."}});

        Assertions.assertEquals(List.of("March 3"),
                filter(input).getExplanation().appliedSpans().stream().map(Span::getText).toList());

    }

    @Test
    public void theTextOutputReplacesAWrappedValueOnce() throws Exception {

        final byte[] input = document(new Object[][]{{72f, 700f, "Born on March 3,"}, {72f, 700 - LEADING, "1961, in town."}});

        final BinaryDocumentFilterResult result = service(phEyeFinding("Jane\\s+Example")).filter(new Gson().fromJson(POLICY, Policy.class),
                "context", input, MimeType.APPLICATION_PDF, null, FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT));

        Assertions.assertEquals("Born on {{{REDACTED-date}}}\n, in town.", result.getText().getSegments().get(0).getText());

    }

    @Test
    public void aDocumentStepSeesAWrappedValueOnceAmongItsDistinctSpans() throws Exception {

        // The first line alone finds part of the date; the two lines together find all of it.
        final byte[] input = document(new Object[][]{{72f, 700f, "Born on March 3,"}, {72f, 700 - LEADING, "1961, in town."}});

        final List<List<String>> all = new ArrayList<>();
        final List<List<String>> distinct = new ArrayList<>();
        final DocumentStep step = unit -> {
            all.add(unit.spans().stream().map(Span::getText).toList());
            distinct.add(unit.distinctSpans().stream().map(Span::getText).toList());
        };
        final DateFilterStrategy strategy = new DateFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }
        };
        strategy.setStrategy(DateFilterStrategy.REDACT);
        final Policy policy = new Gson().fromJson("{\"identifiers\": {\"date\": {}}}", Policy.class);
        policy.getIdentifiers().getDate().setDateFilterStrategies(List.of(strategy));

        service(null).filter(policy, "context", input, MimeType.APPLICATION_PDF);

        Assertions.assertEquals(1, distinct.size());
        Assertions.assertTrue(all.get(0).contains("March 3"), all.toString());
        Assertions.assertEquals(List.of("March 3,\n1961"), distinct.get(0));

    }

    // Asserts that a value split over two lines is one detection, redacted on both lines, with the text around it kept.
    private static void assertRedactedOnBothLines(final String firstLine, final String secondLine, final String firstPart,
                                                  final String secondPart, final String keptOnFirst,
                                                  final String keptOnSecond) throws Exception {

        final byte[] input = document(new Object[][]{{72f, 700f, firstLine}, {72f, 700 - LEADING, secondLine}});

        final BinaryDocumentFilterResult result = filter(input);

        final List<Span> spans = result.getExplanation().appliedSpans();
        Assertions.assertEquals(List.of(firstPart, secondPart), spans.stream().map(Span::getText).toList());
        Assertions.assertEquals(List.of(1, 2), spans.stream().map(Span::getLineNumber).toList());
        Assertions.assertEquals(spans.get(0).getFilterType(), spans.get(1).getFilterType());

        // Nothing of the value can be read: the redacted page has no text, and its glyphs are under the boxes.
        Assertions.assertTrue(new PdfTextExtractor().getLines(result.getDocument()).stream()
                .noneMatch(line -> line.getText().contains(secondPart)));

        final BufferedImage page;
        try (PDDocument document = Loader.loadPDF(result.getDocument())) {
            page = new PDFRenderer(document).renderImageWithDPI(0, RENDER_DPI);
        }
        final List<TextPosition> glyphs = glyphs(input);
        final int secondLineStart = firstLine.replace(" ", "").length();

        Assertions.assertEquals(1.0, darkFraction(page, area(glyphs, 0, firstLine, firstPart)), 0.0, firstPart + " is visible");
        Assertions.assertEquals(1.0, darkFraction(page, area(glyphs, secondLineStart, secondLine, secondPart)), 0.0,
                secondPart + " is visible");
        Assertions.assertTrue(darkFraction(page, area(glyphs, 0, firstLine, keptOnFirst)) < 0.5, keptOnFirst + " is covered");
        Assertions.assertTrue(darkFraction(page, area(glyphs, secondLineStart, secondLine, keptOnSecond)) < 0.5,
                keptOnSecond + " is covered");

    }

    private static BinaryDocumentFilterResult filter(final byte[] input) throws Exception {
        return service(phEyeFinding("Jane\\s+Example")).filter(new Gson().fromJson(POLICY, Policy.class), "context",
                input, MimeType.APPLICATION_PDF);
    }

    private static PdfFilterService service(final HttpClient httpClient) {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), httpClient);
    }

    // A PhEye service that finds the pattern as a person wherever it is in the text it is sent.
    private static HttpClient phEyeFinding(final String pattern) throws Exception {
        final HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.execute(any(), ArgumentMatchers.<HttpClientResponseHandler<String>>any())).thenAnswer(invocation -> {
            String entities = "[]";
            if (invocation.getArgument(0) instanceof HttpPost post) {
                final String text = JsonParser.parseString(EntityUtils.toString(post.getEntity())).getAsJsonObject()
                        .get("text").getAsString();
                final Matcher matcher = Pattern.compile(pattern).matcher(text);
                if (matcher.find()) {
                    entities = "[{\"start\": " + matcher.start() + ", \"end\": " + matcher.end()
                            + ", \"label\": \"Person\", \"text\": " + new Gson().toJson(matcher.group()) + ", \"score\": 0.9}]";
                }
            }
            final HttpClientResponseHandler<String> handler = invocation.getArgument(1);
            final ClassicHttpResponse response = mock(ClassicHttpResponse.class);
            when(response.getCode()).thenReturn(200);
            when(response.getEntity()).thenReturn(new StringEntity(entities));
            return handler.handleResponse(response);
        });
        return httpClient;
    }

    // A page with each {x, y, text} drawn in 12 pt Helvetica, written with space characters.
    private static byte[] document(final Object[][] lines) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (final Object[] line : lines) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), FONT_SIZE);
                    content.newLineAtOffset((float) line[0], (float) line[1]);
                    content.showText((String) line[2]);
                    content.endText();
                }
            }
            document.save(out);
        }
        return out.toByteArray();
    }

    // Every glyph other than spaces on the first page, in reading order.
    private static List<TextPosition> glyphs(final byte[] pdf) throws Exception {
        final List<TextPosition> glyphs = new ArrayList<>();
        final PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(final String text, final List<TextPosition> textPositions) {
                glyphs.addAll(textPositions);
            }
        };
        stripper.setSortByPosition(true);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            stripper.writeText(document, new OutputStreamWriter(new ByteArrayOutputStream()));
        }
        glyphs.removeIf(glyph -> glyph.getUnicode().isBlank());
        return glyphs;
    }

    // The area {left, top, right, bottom} of the glyphs of a part of a line whose first glyph is at lineStart, 1 pt
    // inside their outer edges and from their baseline up most of a glyph's height.
    private static float[] area(final List<TextPosition> glyphs, final int lineStart, final String line, final String part) {
        final int start = lineStart + line.substring(0, line.indexOf(part)).replace(" ", "").length();
        final TextPosition first = glyphs.get(start);
        final TextPosition last = glyphs.get(start + part.replace(" ", "").length() - 1);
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
