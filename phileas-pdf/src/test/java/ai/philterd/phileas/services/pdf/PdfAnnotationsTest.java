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
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import com.google.gson.Gson;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipInputStream;

/**
 * Values in annotations and form fields, which are not in a page's content, are redacted, and a page that is copied
 * does not bring the document's other pages with it.
 */
class PdfAnnotationsTest {

    private static final String SSN = "123-45-6789";
    private static final PDRectangle PLACE = new PDRectangle(72, 600, 300, 24);

    @ParameterizedTest(name = "preserveUnredactedPages={0}")
    @ValueSource(booleans = {true, false})
    void formField(final boolean preserve) throws Exception {

        final byte[] input = document(pdf -> field(pdf, 1, "ssn", "Patient SSN " + SSN, PLACE), "Nothing here.", "Nor here.");
        final BinaryDocumentFilterResult result = filter(input, preserve);

        assertFoundOnce(result, 1);
        assertGone(result.getDocument());
        assertCovered(result.getDocument(), 1, 170, 611);
        Assertions.assertEquals(preserve ? List.of("Nothing here.", "") : List.of("", ""), pageText(result.getDocument()));

    }

    @ParameterizedTest(name = "preserveUnredactedPages={0}")
    @ValueSource(booleans = {true, false})
    void formFieldWithNoAppearance(final boolean preserve) throws Exception {

        final byte[] input = document(pdf -> field(pdf, 0, "ssn", SSN, PLACE).getWidgets().get(0).getCOSObject()
                .removeItem(COSName.AP), "Nothing here.");
        final BinaryDocumentFilterResult result = filter(input, preserve);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());
        assertCovered(result.getDocument(), 0, 200, 612);

    }

    @ParameterizedTest(name = "preserveUnredactedPages={0}")
    @ValueSource(booleans = {true, false})
    void freeText(final boolean preserve) throws Exception {

        final byte[] input = document(pdf -> freeText(pdf, 0, "Patient SSN " + SSN), "Nothing here.");
        final BinaryDocumentFilterResult result = filter(input, preserve);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());

    }

    @Test
    void freeTextWhoseAppearanceDiffersFromItsContents() throws Exception {

        // Only what it stores has the value, so the whole annotation is covered.
        final byte[] input = document(pdf -> freeText(pdf, 0, "See file").setContents("SSN " + SSN), "Nothing here.");
        final BinaryDocumentFilterResult result = filter(input, true);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());
        assertCovered(result.getDocument(), 0, 80, 604);
        assertCovered(result.getDocument(), 0, 365, 620);

    }

    @ParameterizedTest(name = "preserveUnredactedPages={0}")
    @ValueSource(booleans = {true, false})
    void stickyNote(final boolean preserve) throws Exception {

        final BinaryDocumentFilterResult result = filter(document(pdf -> note(pdf, 0, "SSN " + SSN), "Nothing here."), preserve);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());

    }

    @Test
    void richTextAndHiddenAnnotation() throws Exception {

        final byte[] rich = document(pdf -> note(pdf, 0, "Note").getCOSObject()
                .setString(COSName.getPDFName("RC"), "<body><p>SSN <b>" + SSN + "</b></p></body>"), "Nothing here.");
        assertFoundOnce(filter(rich, true), 0);
        assertGone(filter(rich, true).getDocument());

        final byte[] hidden = document(pdf -> freeText(pdf, 0, "SSN " + SSN).setHidden(true), "Nothing here.");
        assertFoundOnce(filter(hidden, true), 0);
        assertGone(filter(hidden, true).getDocument());

    }

    @Test
    void valueSplitOverFields() throws Exception {

        // As on a Form W-9, which has a field for each group of the number.
        final byte[] input = document(pdf -> {
            field(pdf, 0, "a", "123", new PDRectangle(100, 600, 24, 20));
            field(pdf, 0, "b", "45", new PDRectangle(128, 600, 18, 20));
            field(pdf, 0, "c", "6789", new PDRectangle(150, 600, 32, 20));
        }, "Social security number");
        final BinaryDocumentFilterResult result = filter(input, true);

        Assertions.assertEquals(1, result.getExplanation().appliedSpans().size());
        Assertions.assertEquals(List.of(""), pageText(result.getDocument()));
        for (final int x : new int[]{104, 134, 158}) {
            assertCovered(result.getDocument(), 0, x, 609);
        }

    }

    @Test
    void fieldOnNoPage() throws Exception {

        final byte[] input = document(pdf -> {
            final PDTextField field = field(pdf, 0, "ssn", SSN, PLACE);
            pdf.getPage(0).setAnnotations(new ArrayList<>());
            field.getCOSObject().removeItem(COSName.P);
        }, "Nothing here.", "Nor here.");
        final BinaryDocumentFilterResult result = filter(input, true);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());
        Assertions.assertEquals(List.of("", ""), pageText(result.getDocument()));

    }

    @Test
    void pageWithNothingInItsAnnotationsIsCopied() throws Exception {

        final byte[] input = document(pdf -> {
            field(pdf, 1, "city", "Springfield", PLACE);
            note(pdf, 1, "Looks fine");
        }, "SSN " + SSN, "Nothing here.");
        final BinaryDocumentFilterResult result = filter(input, true);

        assertFoundOnce(result, 0);
        assertGone(result.getDocument());

        try (PDDocument output = Loader.loadPDF(result.getDocument())) {
            Assertions.assertEquals(List.of("", "Nothing here."), pageText(result.getDocument()));
            final List<PDAnnotation> annotations = output.getPage(1).getAnnotations();
            Assertions.assertEquals(2, annotations.size());
            Assertions.assertNotNull(annotations.get(0).getNormalAppearanceStream());
            Assertions.assertEquals("Looks fine", annotations.get(1).getContents());
        }

    }

    @Test
    void copiedPageDoesNotBringOtherPages() throws Exception {

        // A link to a redacted page, an annotation that names its page, and a field beside others in the form.
        final byte[] input = document(pdf -> {
            final PDPageFitDestination destination = new PDPageFitDestination();
            destination.setPage(pdf.getPage(0));
            final PDAnnotationLink link = new PDAnnotationLink();
            link.setRectangle(PLACE);
            link.setDestination(destination);
            pdf.getPage(1).getAnnotations().add(link);
            note(pdf, 1, "Looks fine").setPage(pdf.getPage(1));
            // Two fields under one parent, one on each page.
            final COSDictionary parent = new COSDictionary();
            parent.setString(COSName.T, "patient");
            final org.apache.pdfbox.cos.COSArray kids = new org.apache.pdfbox.cos.COSArray();
            for (final PDTextField field : List.of(field(pdf, 0, "ssn", "SSN " + SSN, PLACE), field(pdf, 1, "city", "Springfield", PLACE))) {
                field.getCOSObject().setItem(COSName.PARENT, parent);
                kids.add(field.getCOSObject());
            }
            parent.setItem(COSName.KIDS, kids);
        }, "Patient SSN " + SSN, "Nothing here.");

        final byte[] output = filter(input, true).getDocument();

        assertGone(output);
        Assertions.assertEquals(List.of("", "Nothing here."), pageText(output));

        // The link goes to the same page of the output.
        try (PDDocument pdf = Loader.loadPDF(output)) {
            final PDAnnotationLink link = (PDAnnotationLink) pdf.getPage(1).getAnnotations().get(0);
            Assertions.assertEquals(0, ((PDPageDestination) link.getDestination()).retrievePageNumber());
            Assertions.assertEquals(2, pdf.getNumberOfPages());
        }

    }

    @ParameterizedTest(name = "preserveUnredactedPages={0}")
    @ValueSource(booleans = {true, false})
    void boundingBoxCoversAField(final boolean preserve) throws Exception {

        final byte[] input = document(pdf -> field(pdf, 0, "name", "Bluebird", PLACE), "Nothing here.");
        final Policy policy = policy(preserve, ",\"graphical\":{\"boundingBoxes\":[{\"page\":1,\"x\":60,\"y\":590,\"w\":320,\"h\":50,\"color\":\"red\"}]}");
        final byte[] output = service().filter(policy, "context", input, MimeType.APPLICATION_PDF).getDocument();

        // Red all over, with none of the field's black text on it.
        try (PDDocument document = Loader.loadPDF(output)) {
            final BufferedImage image = new PDFRenderer(document).renderImageWithDPI(0, 144);
            for (int x = 74; x < 130; x++) {
                for (int y = 604; y < 620; y++) {
                    Assertions.assertTrue(((image.getRGB(x * 2, (792 - y) * 2) >> 16) & 0xFF) > 200, x + "," + y);
                }
            }
        }

    }

    @Test
    void severalValuesInOneAnnotation() throws Exception {

        final byte[] input = document(pdf -> freeText(pdf, 0, "See file").setContents("SSN " + SSN + " and SSN 219-09-9999"), "Nothing here.");
        final BinaryDocumentFilterResult result = filter(input, true);

        Assertions.assertEquals(2, result.getExplanation().appliedSpans().size());
        assertGone(result.getDocument());

    }

    @ParameterizedTest(name = "listed in the form={0}")
    @ValueSource(booleans = {true, false})
    void limitsAFieldValueThatIsAStream(final boolean listed) throws Exception {

        // The value is on the field above the widget, which the widget reaches only as its parent.
        final byte[] input = document(pdf -> {
            final PDTextField field = field(pdf, 0, "ssn", "x", PLACE);
            final COSStream value = pdf.getDocument().createCOSStream();
            try (java.io.OutputStream out = value.createOutputStream(COSName.FLATE_DECODE)) {
                out.write(new byte[200_000]);
            }
            final COSDictionary parent = new COSDictionary();
            parent.setString(COSName.T, "patient");
            parent.setItem(COSName.V, value);
            final org.apache.pdfbox.cos.COSArray kids = new org.apache.pdfbox.cos.COSArray();
            kids.add(field.getCOSObject());
            parent.setItem(COSName.KIDS, kids);
            field.getCOSObject().setItem(COSName.PARENT, parent);
            field.getCOSObject().removeItem(COSName.V);
            final org.apache.pdfbox.cos.COSArray fields = new org.apache.pdfbox.cos.COSArray();
            if (listed) {
                fields.add(parent);
            }
            pdf.getDocumentCatalog().getAcroForm().getCOSObject().setItem(COSName.FIELDS, fields);
        }, "Nothing here.");

        Assertions.assertThrows(PdfLimitExceededException.class, () -> new PdfTextExtractor(0, 0, 100_000).getLines(input));
        Assertions.assertDoesNotThrow(() -> new PdfTextExtractor(0, 0, 300_000).getLines(input));

    }

    @Test
    void imageOutput() throws Exception {

        final byte[] input = document(pdf -> field(pdf, 0, "ssn", SSN, PLACE), "Nothing here.");
        final byte[] zip = service().filter(policy(false, ""), "context", input, MimeType.IMAGE_JPEG).getDocument();

        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            in.getNextEntry();
            final BufferedImage image = javax.imageio.ImageIO.read(in);
            for (int x = 76; x < 130; x++) {
                Assertions.assertTrue(isDark(image, x, 612, 792), String.valueOf(x));
            }
        }

    }

    @Test
    void appliesReviewedSpans() throws Exception {

        final byte[] input = document(pdf -> note(pdf, 0, "SSN " + SSN), "Nothing here.");
        final List<Span> spans = filter(input, true).getExplanation().appliedSpans();
        final PdfFilterService service = service();

        assertGone(service.apply(policy(true, ""), input, spans, MimeType.APPLICATION_PDF));
        // Without the span, as a reviewer who rejects it leaves it, the page is copied.
        Assertions.assertEquals(List.of("Nothing here."),
                pageText(service.apply(policy(true, ""), input, List.of(), MimeType.APPLICATION_PDF)));

    }

    @Test
    void textOutputHasWhatAFieldShows() throws Exception {

        final byte[] input = document(pdf -> field(pdf, 0, "ssn", "SSN " + SSN, PLACE), "Nothing here.");
        final BinaryDocumentFilterResult result = service().filter(policy(false, ""), new DefaultContextService(),
                new InMemoryVectorService(), "context", input, MimeType.APPLICATION_PDF,
                FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT));

        Assertions.assertEquals("Nothing here.\nSSN {{{REDACTED-ssn}}}", result.getText().getSegments().get(0).getText());

    }

    @Test
    void usesThePolicyOfThePage() throws Exception {

        final byte[] input = document(pdf -> {
            note(pdf, 0, "SSN " + SSN);
            note(pdf, 1, "SSN " + SSN);
        }, "Nothing here.", "Nor here.");
        final PdfPagePolicies pages = new PdfPagePolicies().assign("2", new Gson().fromJson("{\"identifiers\":{}}", Policy.class), "none");
        final List<Span> spans = service().filter(policy(true, ""), "context", input, MimeType.APPLICATION_PDF, pages)
                .getExplanation().appliedSpans();

        Assertions.assertEquals(1, spans.size());
        Assertions.assertEquals(0, spans.get(0).getPageNumber());
        Assertions.assertEquals("default", spans.get(0).getPageAssignment());

    }

    private interface Change {
        void to(PDDocument document) throws IOException;
    }

    private static byte[] document(final Change change, final String... pages) throws IOException {

        try (PDDocument document = new PDDocument()) {
            for (final String text : pages) {
                final PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(text);
                    content.endText();
                }
                page.setAnnotations(new ArrayList<>());
            }
            change.to(document);
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }

    }

    private static PDTextField field(final PDDocument document, final int page, final String name, final String value,
                                     final PDRectangle rectangle) throws IOException {

        PDAcroForm form = document.getDocumentCatalog().getAcroForm();
        if (form == null) {
            form = new PDAcroForm(document);
            final PDResources resources = new PDResources();
            resources.put(COSName.getPDFName("Helv"), new PDType1Font(Standard14Fonts.FontName.HELVETICA));
            form.setDefaultResources(resources);
            form.setDefaultAppearance("/Helv 12 Tf 0 g");
            document.getDocumentCatalog().setAcroForm(form);
        }

        final PDTextField field = new PDTextField(form);
        field.setPartialName(name);
        final List<org.apache.pdfbox.pdmodel.interactive.form.PDField> fields = new ArrayList<>(form.getFields());
        fields.add(field);
        form.setFields(fields);

        final PDAnnotationWidget widget = field.getWidgets().get(0);
        widget.setRectangle(rectangle);
        widget.setPage(document.getPage(page));
        widget.setPrinted(true);
        add(document, page, widget);
        field.setValue(value);

        return field;

    }

    private static PDAnnotation freeText(final PDDocument document, final int page, final String text) throws IOException {
        final PDAnnotationFreeText annotation = new PDAnnotationFreeText();
        annotation.setRectangle(PLACE);
        annotation.setContents(text);
        annotation.setDefaultAppearance("0 0 0 rg /Helv 12 Tf");
        annotation.constructAppearances(document);
        return add(document, page, annotation);
    }

    private static PDAnnotation note(final PDDocument document, final int page, final String text) throws IOException {
        final PDAnnotationText annotation = new PDAnnotationText();
        annotation.setRectangle(new PDRectangle(72, 500, 20, 20));
        annotation.setContents(text);
        return add(document, page, annotation);
    }

    private static PDAnnotation add(final PDDocument document, final int page, final PDAnnotation annotation) throws IOException {
        final List<PDAnnotation> annotations = document.getPage(page).getAnnotations();
        annotations.add(annotation);
        document.getPage(page).setAnnotations(annotations);
        return annotation;
    }

    private static Policy policy(final boolean preserve, final String more) {
        return new Gson().fromJson("{\"config\":{\"pdf\":{\"preserveUnredactedPages\":" + preserve + "}},"
                + "\"identifiers\":{\"ssn\":{}}" + more + "}", Policy.class);
    }

    private static PdfFilterService service() {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null);
    }

    private static BinaryDocumentFilterResult filter(final byte[] input, final boolean preserve) throws Exception {
        return service().filter(policy(preserve, ""), "context", input, MimeType.APPLICATION_PDF);
    }

    private static void assertFoundOnce(final BinaryDocumentFilterResult result, final int page) {
        final List<Span> spans = result.getExplanation().appliedSpans();
        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(SSN, spans.get(0).getText());
        Assertions.assertEquals(page, spans.get(0).getPageNumber());
    }

    /** Looks in every object in the file, not only those a reader shows. */
    private static void assertGone(final byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            for (final COSObjectKey key : document.getDocument().getXrefTable().keySet()) {
                final var object = document.getDocument().getObjectFromPool(key).getObject();
                if (object instanceof COSStream stream && !COSName.IMAGE.equals(stream.getCOSName(COSName.SUBTYPE))) {
                    try (InputStream in = stream.createInputStream()) {
                        Assertions.assertFalse(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).contains(SSN), "in stream " + key);
                    }
                }
                if (object instanceof COSDictionary dictionary) {
                    dictionary.getValues().forEach(value -> {
                        if (value instanceof COSString string) {
                            Assertions.assertFalse(string.getString().contains(SSN), "in object " + key);
                        }
                    });
                }
            }
        }
    }

    private static void assertCovered(final byte[] pdf, final int page, final int x, final int y) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            Assertions.assertTrue(isDark(new PDFRenderer(document).renderImageWithDPI(page, 144), x, y, 792), x + "," + y);
        }
    }

    private static boolean isDark(final BufferedImage image, final int x, final int y, final int height) {
        final float scale = image.getHeight() / (float) height;
        final int rgb = image.getRGB(Math.round(x * scale), Math.round((height - y) * scale));
        return ((rgb >> 16) & 0xFF) < 60 && ((rgb >> 8) & 0xFF) < 60 && (rgb & 0xFF) < 60;
    }

    private static List<String> pageText(final byte[] pdf) throws IOException {
        final List<String> pages = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                final PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(stripper.getText(document).strip());
            }
        }
        return pages;
    }

}
