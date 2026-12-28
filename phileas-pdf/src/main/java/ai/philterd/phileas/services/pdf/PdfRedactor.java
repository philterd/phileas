/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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

import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.graphical.BoundingBox;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Redacts a list of given terms in a PDF document.
 */
public class PdfRedactor extends PDFTextStripper {

    private static final Logger LOGGER = LogManager.getLogger(PdfRedactor.class);

    private final Map<Integer, List<RedactedRectangle>> rectangles = new HashMap<>();
    private final PdfLineJoiner joiner = new PdfLineJoiner();
    // Boxes over a whole annotation, which are drawn as they are, not grown to fit a line of text.
    private final Set<RedactedRectangle> wholeAnnotations = Collections.newSetFromMap(new IdentityHashMap<>());
    // Pages with a span in an annotation that is not drawn, so there is nothing to draw a box over.
    private final Set<Integer> undrawnPages = new HashSet<>();

    private final Policy policy;
    private final List<BoundingBox> boundingBoxes;
    private final List<Span> spans;
    private final PdfRedactionOptions pdfRedactionOptions;

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private static final Map<String, PDColor> COLORS = new LinkedHashMap<>();
    private static final Map<String, PDFont> FONTS = new LinkedHashMap<>();

    static {
        COLORS.put("black", new PDColor(new float[]{0, 0, 0}, PDDeviceRGB.INSTANCE));
        COLORS.put("white", new PDColor(new float[]{1, 1, 1}, PDDeviceRGB.INSTANCE));
        COLORS.put("red", new PDColor(new float[]{1, 0, 0}, PDDeviceRGB.INSTANCE));
        COLORS.put("orange", new PDColor(new float[]{1, 165 / 255F, 0}, PDDeviceRGB.INSTANCE));
        COLORS.put("yellow", new PDColor(new float[]{1, 1, 0}, PDDeviceRGB.INSTANCE));
        COLORS.put("green", new PDColor(new float[]{0, 128 / 255F, 0}, PDDeviceRGB.INSTANCE));
        COLORS.put("blue", new PDColor(new float[]{0, 0, 1}, PDDeviceRGB.INSTANCE));
        COLORS.put("gray", new PDColor(new float[]{128 / 255F, 128 / 255F, 128 / 255F}, PDDeviceRGB.INSTANCE));

        FONTS.put("helvetica", new PDType1Font(Standard14Fonts.FontName.HELVETICA));
        FONTS.put("times", new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN));
        FONTS.put("courier", new PDType1Font(Standard14Fonts.FontName.COURIER));
    }

    private final boolean showReplacement;
    private final float replacementFontSize;
    private final PDFont replacementFont;
    private final PDColor replacementFontColor;

    public PdfRedactor(final Policy policy, final List<Span> spans, final PdfRedactionOptions pdfRedactionOptions) {
        this(policy, policy.getGraphical().getBoundingBoxes(), spans, pdfRedactionOptions);
    }

    /**
     * @param policy The policy whose {@code config.pdf} settings render the output.
     * @param boundingBoxes The bounding boxes to draw, in place of the policy's.
     */
    public PdfRedactor(final Policy policy, final List<BoundingBox> boundingBoxes, final List<Span> spans,
                       final PdfRedactionOptions pdfRedactionOptions) {

        this.policy = policy;
        this.boundingBoxes = boundingBoxes;
        this.spans = spans;
        this.pdfRedactionOptions = pdfRedactionOptions;
        this.showReplacement = policy.getConfig().getPdf().getShowReplacement();
        this.replacementFont = FONTS.getOrDefault(policy.getConfig().getPdf().getReplacementFont(), FONTS.get("helvetica"));
        this.replacementFontSize = policy.getConfig().getPdf().getReplacementMaxFontSize();
        final String fontColor = policy.getConfig().getPdf().getReplacementFontColor();
        this.replacementFontColor = StringUtils.isBlank(fontColor) ? COLORS.get("white") : colorOrBlack(fontColor);

    }

    public byte[] process(final byte[] document, final MimeType outputMimeType) throws IOException {
        final PDDocument pdDocument = Loader.loadPDF(document);

        try {
            PdfLimits.checkPages(pdDocument, pdfRedactionOptions.getMaxPages());
            PdfLimits.checkPixels(pdDocument, pdfRedactionOptions.getDpi(), pdfRedactionOptions.getMaxPixelsPerPage());
            PdfLimits.checkContent(pdDocument, pdfRedactionOptions.getMaxPixelsPerPage(), pdfRedactionOptions.getMaxStreamBytes());
        } catch (final PdfLimitExceededException e) {
            pdDocument.close();
            throw e;
        }

        final boolean fieldOnNoPage = findAnnotations(pdDocument);
        PdfAnnotations.prepare(pdDocument);

        setSortByPosition(true);
        setStartPage(0);
        setEndPage(pdDocument.getNumberOfPages());

        final Writer dummy = new OutputStreamWriter(new ByteArrayOutputStream());
        writeText(pdDocument, dummy);
        dummy.close();

        // Redact the bounding boxes in the output stream.
        final Set<Integer> boundingBoxPages = new HashSet<>();
        for (final BoundingBox boundingBox : boundingBoxes) {

            boundingBoxPages.add(boundingBox.getPage() - 1);
            final PDPage page = pdDocument.getPage(boundingBox.getPage() - 1);

            // TODO: Should there be a default redaction color defined as a constant?
            drawOver(pdDocument, page, contentStream -> {
                contentStream.setNonStrokingColor(colorOrBlack(boundingBox.getColor()));
                contentStream.addRect(boundingBox.getX(), boundingBox.getY(), boundingBox.getW(), boundingBox.getH());
                contentStream.fill();
            });

        }

        final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        // Don't use the disk for caching.
        ImageIO.setUseCache(false);

        final PDFRenderer pdfRenderer = new PDFRenderer(pdDocument);

        if (outputMimeType == MimeType.IMAGE_JPEG) {

            final ZipOutputStream zipOut = new ZipOutputStream(outputStream);

            for (int x = 0; x < pdDocument.getNumberOfPages(); x++) {

                LOGGER.debug("Creating image from PDF page {}", x);
                final BufferedImage bufferedImage = pdfRenderer.renderImageWithDPI(x, pdfRedactionOptions.getDpi());

                final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

                // The writer holds native resources until it is disposed, and the stream is closed so every
                // byte of the image is written before it is added.
                final ImageWriter writer = ImageIO.getImageWritersByFormatName("JPEG").next();
                try (ImageOutputStream imageOutputStream = ImageIO.createImageOutputStream(byteArrayOutputStream)) {
                    final ImageWriteParam imageWriteParam = writer.getDefaultWriteParam();
                    imageWriteParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    imageWriteParam.setCompressionQuality(pdfRedactionOptions.getCompressionQuality());
                    writer.setOutput(imageOutputStream);
                    writer.write(null, new IIOImage(bufferedImage, null, null), imageWriteParam);
                } finally {
                    writer.dispose();
                }

                // Add the image to the zip file to be returned.
                ZipEntry zipEntry = new ZipEntry("page-" + x + ".jpg");
                zipEntry.setSize(byteArrayOutputStream.size());

                zipOut.putNextEntry(zipEntry);
                zipOut.write(byteArrayOutputStream.toByteArray());
                zipOut.closeEntry();

            }

            zipOut.close();
            pdDocument.close();

        } else if (outputMimeType == MimeType.APPLICATION_PDF) {

            pdfRenderer.setSubsamplingAllowed(true);

            final PDDocument outputPdfDocument = new PDDocument();

            // Loop over input pdf pages, rendering an image of each that requires redaction.
            // If there are no hits for redaction on the page, then the input PDPage is copied directly to the output pdf.
            // DPI and compression can be tuned to control output quality and size of the resulting pdf.
            final boolean preserveUnredactedPages = pdfRedactionOptions.getPreserveUnredactedPages() && !fieldOnNoPage;
            final Set<Integer> copiedPages = new HashSet<>();
            for (int x = 0; x < pdDocument.getNumberOfPages(); x++) {
                // A bounding box is only drawn over the text, so its page must be rasterized too.
                if (preserveUnredactedPages && !rectangles.containsKey(x) && !boundingBoxPages.contains(x)
                        && !undrawnPages.contains(x)) {
                    LOGGER.debug("Copying page {} from input to output document as no redaction needed on page", x);
                    PDPage inputPage = pdDocument.getPage(x);
                    outputPdfDocument.importPage(inputPage);
                    copiedPages.add(x);
                } else {
                    LOGGER.debug("Creating image from redacted PDF page {}", x);

                    // Create an output image with the specified DPI, this will be used to write the PDF page to prior
                    // to drawing in the new PDPage
                    final BufferedImage bufferedImage = pdfRenderer.renderImageWithDPI(x, pdfRedactionOptions.getDpi(), ImageType.RGB);
                    final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                    final ImageWriter writer = ImageIO.getImageWritersByFormatName("JPEG").next();
                    final ImageWriteParam imageWriteParam = writer.getDefaultWriteParam();
                    imageWriteParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    imageWriteParam.setCompressionQuality(pdfRedactionOptions.getCompressionQuality());
                    writer.setOutput(ImageIO.createImageOutputStream(byteArrayOutputStream));
                    writer.write(null, new IIOImage(bufferedImage, null, null), imageWriteParam);
                    writer.dispose();

                    final byte[] bytes = byteArrayOutputStream.toByteArray();
                    final InputStream is = new ByteArrayInputStream(bytes);
                    final BufferedImage newBi = ImageIO.read(is);
                    is.close();

                    final PDImageXObject pdImage = JPEGFactory.createFromImage(outputPdfDocument, newBi);

                    // The renderer draws the page's CropBox turned by its rotation, so the output page takes that
                    // size in points and the image fills it. The DPI sets only the image's resolution.
                    final PDPage inputPage = pdDocument.getPage(x);
                    final PDRectangle cropBox = inputPage.getCropBox();
                    final int rotation = inputPage.getRotation();
                    final boolean quarterTurn = rotation == 90 || rotation == 270;
                    final float outputWidth = quarterTurn ? cropBox.getHeight() : cropBox.getWidth();
                    final float outputHeight = quarterTurn ? cropBox.getWidth() : cropBox.getHeight();

                    final PDPage page = new PDPage(new PDRectangle(outputWidth, outputHeight));
                    outputPdfDocument.addPage(page);

                    try (PDPageContentStream contentStream = new PDPageContentStream(outputPdfDocument, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                        contentStream.drawImage(pdImage, 0, 0, outputWidth, outputHeight);
                    }
                }

            }

            PdfCopiedPages.detach(pdDocument, outputPdfDocument, copiedPages);

            outputPdfDocument.save(outputStream);
            outputPdfDocument.close();

            pdDocument.close();

        } else {
            throw new IllegalArgumentException("Invalid output mime type.");
        }

        return outputStream.toByteArray();

    }

    /**
     * Finds the annotations the spans are in, and keeps a box over the whole of each that is drawn, since where a stored
     * value is drawn, or whether it is, is not known.
     * @return Whether a span is in a form field on no page, so that no page can be taken to be without it.
     */
    private boolean findAnnotations(final PDDocument pdDocument) throws IOException {

        boolean fieldOnNoPage = false;

        final Map<String, List<Span>> spansByHash = new HashMap<>();
        for (final Span span : spans) {
            spansByHash.computeIfAbsent(span.getLineHash(), k -> new ArrayList<>()).add(span);
        }

        for (final PdfAnnotations.StoredText stored : PdfAnnotations.read(pdDocument)) {

            boolean covered = false;

            for (final Span span : spansByHash.getOrDefault(stored.getLineHash(), List.of())) {

                final PDRectangle rectangle = stored.rectangle();

                if (stored.pageNumber() < 0) {
                    fieldOnNoPage = true;
                } else if (rectangle == null) {
                    undrawnPages.add(stored.pageNumber());
                } else {
                    span.setLowerLeftX(rectangle.getLowerLeftX());
                    span.setLowerLeftY(rectangle.getLowerLeftY());
                    span.setUpperRightX(rectangle.getUpperRightX());
                    span.setUpperRightY(rectangle.getUpperRightY());
                    // One box for the annotation, however many values it stores.
                    if (!covered) {
                        final RedactedRectangle box = new RedactedRectangle(rectangle, span, 0);
                        wholeAnnotations.add(box);
                        rectangles.computeIfAbsent(stored.pageNumber(), k -> new LinkedList<>()).add(box);
                        covered = true;
                    }
                }

            }
        }

        return fieldOnNoPage;

    }

    @FunctionalInterface
    private interface Drawing {
        void draw(PDPageContentStream contentStream) throws IOException;
    }

    /**
     * Draws over a page and its annotations. An annotation is drawn over the page's content, so what covers one has to
     * be an annotation too, after it. The page is then rendered to an image, so the output has no such annotation.
     */
    private static void drawOver(final PDDocument pdDocument, final PDPage page, final Drawing drawing) throws IOException {

        final PDRectangle area = page.getMediaBox();
        final PDAppearanceStream appearance = new PDAppearanceStream(pdDocument);
        appearance.setBBox(area);
        appearance.setResources(new PDResources());

        try (PDPageContentStream contentStream = new PDPageContentStream(pdDocument, appearance,
                appearance.getStream().createOutputStream(COSName.FLATE_DECODE))) {
            drawing.draw(contentStream);
        }

        final PDAppearanceDictionary appearances = new PDAppearanceDictionary();
        appearances.setNormalAppearance(appearance);
        final PDAnnotationSquare cover = new PDAnnotationSquare();
        cover.setRectangle(area);
        cover.setAppearance(appearances);

        final List<PDAnnotation> annotations = page.getAnnotations();
        annotations.add(cover);
        page.setAnnotations(annotations);

    }

    /** The strategy's color when it set one, otherwise the policy-wide color. */
    private PDColor redactionColorFor(final Span span) {

        final String strategyColor = span == null ? null : span.getColor();

        if (StringUtils.isNotBlank(strategyColor)) {
            return colorOrBlack(strategyColor);
        }

        return colorOrBlack(policy.getConfig().getPdf().getRedactionColor());

    }

    /** A named color or 6-digit hex value. Anything else renders black. */
    private static PDColor colorOrBlack(final String value) {

        final String color = value == null ? "" : value.trim();

        if (!color.isEmpty()) {

            final PDColor named = COLORS.get(color.toLowerCase(Locale.ROOT));

            if (named != null) {
                return named;
            }

            if (HEX_COLOR.matcher(color).matches()) {

                final int rgb = Integer.parseInt(color.substring(1), 16);

                return new PDColor(new float[]{
                        ((rgb >> 16) & 0xFF) / 255F,
                        ((rgb >> 8) & 0xFF) / 255F,
                        (rgb & 0xFF) / 255F}, PDDeviceRGB.INSTANCE);

            }

        }

        return COLORS.get("black");

    }

    @Override
    protected void endDocument(final PDDocument doc) throws IOException {

        // Room below the baseline for descenders, and above the glyphs, across the text whichever way it runs.
        final int buffer = 10;
        final int below = 3;
        final int above = buffer - below;

        for (final int pageNumber : rectangles.keySet()) {

            final PDPage page = document.getPage(pageNumber);
            // The boxes, then the text, so a box does not cover another's replacement.
            drawOver(doc, page, contentStream -> {
                for (final RedactedRectangle rectangle : rectangles.get(pageNumber)) {

                    final PDRectangle box = rectangle.getPdRectangle();

                    if (wholeAnnotations.contains(rectangle)) {
                        contentStream.addRect(box.getLowerLeftX(), box.getLowerLeftY(), box.getWidth(), box.getHeight());
                    } else {
                        switch (rectangle.getDirection()) {
                            case 90 -> contentStream.addRect(box.getLowerLeftX() - above, box.getLowerLeftY(),
                                    box.getWidth() + buffer, box.getHeight());
                            case 180 -> contentStream.addRect(box.getLowerLeftX(), box.getLowerLeftY() - above,
                                    box.getWidth(), box.getHeight() + buffer);
                            case 270 -> contentStream.addRect(box.getLowerLeftX() - below, box.getLowerLeftY(),
                                    box.getWidth() + buffer, box.getHeight());
                            default -> contentStream.addRect(box.getLowerLeftX(), box.getLowerLeftY() - below,
                                    box.getWidth(), box.getHeight() + buffer);
                        }
                    }

                    // Filled one at a time so each span can use its own strategy's color.
                    contentStream.setNonStrokingColor(redactionColorFor(rectangle.getSpan()));
                    contentStream.setRenderingMode(RenderingMode.FILL);
                    contentStream.fill();

                }

                if (showReplacement) {
                    for (final RedactedRectangle rectangle : rectangles.get(pageNumber)) {
                        addReplacementTextToRect(rectangle, contentStream);
                    }
                }
            });

        }

    }

    public void addReplacementTextToRect(final RedactedRectangle rectangle, final PDPageContentStream textContentStream) throws IOException {
        var replacementText = rectangle.getSpan().getReplacement();

        // Measured and written along the text, so on a box over turned text it runs the way the text did.
        final int direction = rectangle.getDirection();
        final boolean quarterTurn = direction == 90 || direction == 270;
        final PDRectangle box = rectangle.getPdRectangle();
        var rectangleWidth = quarterTurn ? box.getHeight() : box.getWidth();

        var boxFontSize = replacementFontSize;
        float textWidth = (replacementFont.getStringWidth(replacementText) / 1000.0f) * boxFontSize;
        while (textWidth > rectangleWidth) {
            boxFontSize -= 1;
            textWidth = (replacementFont.getStringWidth(replacementText) / 1000.0f) * boxFontSize;
        }

        // Y position is actually based on the font's "baseline", so we use the descent
        // (how far the font goes under the baseline) for the height calculation
        var textDescent = (replacementFont.getFontDescriptor().getDescent() / 1000.0f) * boxFontSize;

        // The text's start, from the box's center: half its width back along the text and half the descent across it.
        final double theta = Math.toRadians(direction);
        final float along = -textWidth / 2.0f;
        final float across = textDescent / 2.0f;
        final float textXLocation = (float) (box.getLowerLeftX() + box.getWidth() / 2.0f
                + along * Math.cos(theta) - across * Math.sin(theta));
        final float textYLocation = (float) (box.getLowerLeftY() + box.getHeight() / 2.0f
                + along * Math.sin(theta) + across * Math.cos(theta));

        textContentStream.beginText();
        textContentStream.setNonStrokingColor(replacementFontColor);
        textContentStream.setFont(replacementFont, boxFontSize);
        textContentStream.setTextMatrix(Matrix.getRotateInstance(theta, textXLocation, textYLocation));
        textContentStream.showText(replacementText);
        textContentStream.endText();
    }

    // As the text extractor reads the page, so the lines are the same.
    @Override
    protected void writePage() throws IOException {
        PdfAnnotations.show(this, document, getCurrentPage());
        PdfBlankLines.remove(charactersByArticle);
        super.writePage();
    }

    @Override
    protected void processTextPosition(final TextPosition text) {
        setSuppressDuplicateOverlappingText(!PdfBlankLines.isBlank(text));
        super.processTextPosition(text);
    }

    @Override
    protected void writeWordSeparator() throws IOException {
        joiner.wordSeparator();
        super.writeWordSeparator();
    }

    @Override
    protected void writeString(final String text, final List<TextPosition> textPositions) {
        redactLine(joiner.add(text, textPositions));
    }

    @Override
    protected void endPage(final PDPage page) throws IOException {
        redactLine(joiner.flush());
        super.endPage(page);
    }

    // Finds where each span on the line is, joined as the text extractor joins it, and keeps a box for it.
    private void redactLine(final PdfLineJoiner.Line line) {

        if (line == null) {
            return;
        }

        final String text = line.text();
        final List<TextPosition> textPositions = line.textPositions();

        final String lineHash = PdfLine.lineHash(textPositions, this.getCurrentPageNo() - 1);

        // PDFBox measures glyphs from the crop box's corner; the boxes are drawn in the page's user space.
        final PDRectangle cropBox = getCurrentPage().getCropBox();

        for (final Span span : spans) {

            if (Strings.CI.equals(span.getLineHash(), lineHash)) {

                if (text.contains(span.getText())) {

                    final String term = span.getText();

                    // Set index to 0 to do the whole line
                    final List<Integer> indexes = findIndexes(text, span);

                    for (final int index : indexes) {

                        // The box runs from the value's first glyph to the end of the glyph after it, or of the
                        // line's last glyph. PDFBox measures the glyphs as if the text ran left to right, turned by
                        // its direction, and the box is turned back onto the page.
                        final TextPosition first = textPositions.get(index);
                        final TextPosition last = textPositions.get(Math.min(index + term.length(), textPositions.size() - 1));
                        final int direction = (int) first.getDir();
                        final float pageWidth = first.getPageWidth();
                        final float pageHeight = first.getPageHeight();
                        final float turnedHeight = direction == 90 || direction == 270 ? pageWidth : pageHeight;

                        final float posXInit = first.getXDirAdj();
                        final float posXEnd = last.getXDirAdj() + last.getWidthDirAdj();
                        final float posYEnd = turnedHeight - last.getYDirAdj();
                        final float height = first.getHeightDir();

                        final PDRectangle position = onPage(direction, pageWidth, pageHeight,
                                posXInit, posYEnd, posXEnd, posYEnd + height);
                        position.setLowerLeftX(position.getLowerLeftX() + cropBox.getLowerLeftX());
                        position.setLowerLeftY(position.getLowerLeftY() + cropBox.getLowerLeftY());
                        position.setUpperRightX(position.getUpperRightX() + cropBox.getLowerLeftX());
                        position.setUpperRightY(position.getUpperRightY() + cropBox.getLowerLeftY());

                        span.setLowerLeftX(position.getLowerLeftX());
                        span.setLowerLeftY(position.getLowerLeftY());
                        span.setUpperRightX(position.getUpperRightX());
                        span.setUpperRightY(position.getUpperRightY());

                        rectangles.putIfAbsent(this.getCurrentPageNo() - 1, new LinkedList<>());

                        final RedactedRectangle redactedRectangle = new RedactedRectangle(position, span, direction);
                        rectangles.get(this.getCurrentPageNo() - 1).add(redactedRectangle);

                        /*highlight.setRectangle(position);
                        highlight.setQuadPoints(quadPoints);
                        highlight.setConstantOpacity(100);
                        highlight.setHidden(false);
                        highlight.setNoView(false);

                        final PDColor yellow = new PDColor(new float[]{1, 1, 1 / 255F}, PDDeviceRGB.INSTANCE);
                        highlight.setColor(yellow);
                        annotations.add(highlight);*/

                    }

                }

            }

        }

    }

    /*
     * A box measured along text turned by the given direction, from left to right and up from the bottom of the page
     * as turned with it, in the page's own coordinates. Text running up the page (90) reads left to right when the
     * page is turned a quarter turn clockwise, upside-down text (180) when it is turned a half turn, and text
     * running down the page (270) when it is turned a quarter turn counterclockwise.
     */
    private static PDRectangle onPage(final int direction, final float pageWidth, final float pageHeight,
                                      final float left, final float bottom, final float right, final float top) {

        final PDRectangle position = new PDRectangle();

        switch (direction) {
            case 90 -> {
                position.setLowerLeftX(pageWidth - top);
                position.setLowerLeftY(left);
                position.setUpperRightX(pageWidth - bottom);
                position.setUpperRightY(right);
            }
            case 180 -> {
                position.setLowerLeftX(pageWidth - right);
                position.setLowerLeftY(pageHeight - top);
                position.setUpperRightX(pageWidth - left);
                position.setUpperRightY(pageHeight - bottom);
            }
            case 270 -> {
                position.setLowerLeftX(bottom);
                position.setLowerLeftY(pageHeight - right);
                position.setUpperRightX(top);
                position.setUpperRightY(pageHeight - left);
            }
            default -> {
                position.setLowerLeftX(left);
                position.setLowerLeftY(bottom);
                position.setUpperRightX(right);
                position.setUpperRightY(top);
            }
        }

        return position;

    }

    /**
     * Find all indexes of a span in a string.
     */
    private List<Integer> findIndexes(final String text, final Span span) {

        final List<Integer> indexes = new ArrayList<>();

        int index = 0;

        while (index != -1) {

            index = text.indexOf(span.getText(), index);

            if (index != -1) {
                indexes.add(index);
                index++;
            }

        }

        return indexes;

    }

}