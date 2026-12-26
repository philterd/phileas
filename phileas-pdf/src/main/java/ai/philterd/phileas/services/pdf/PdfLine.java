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

import ai.philterd.phileas.policy.graphical.BoundingBox;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Uniquely represents a line of text in a PDF document.
 */
public class PdfLine {

    final String text;
    final int pageNumber;
    final List<TextPosition> textPositions;

    // The lower-left corner of the page's crop box. PDFBox gives glyph positions from that corner, while the
    // bounding boxes are drawn in the page's user space.
    private final float originX;
    private final float originY;

    public PdfLine(final String text, final int pageNumber, final List<TextPosition> textPositions) {
        this(text, pageNumber, textPositions, 0, 0);
    }

    /**
     * @param originX The x of the lower-left corner of the page's crop box, from which the text positions are measured.
     * @param originY The y of that corner.
     */
    public PdfLine(final String text, final int pageNumber, final List<TextPosition> textPositions,
                   final float originX, final float originY) {
        this.text = text;
        this.pageNumber = pageNumber;
        this.textPositions = textPositions;
        this.originX = originX;
        this.originY = originY;
    }

    // The MS5 hash is not used for cryptographic purposes. It is used to generate a unique identifier for a line.
    @SuppressWarnings("squid:S4790")
    public static String lineHash(final List<TextPosition> textPositions, final int pageNumber) {

        final StringBuilder sb = new StringBuilder();

        for (final TextPosition textPosition : textPositions) {
            sb.append(textPosition.getUnicode());
        }

        sb.append(pageNumber);

        return DigestUtils.md5Hex(sb.toString());

    }

    /**
     * Which characters of the line a bounding box covers, by each glyph's box in the page's user space, the space
     * the bounding boxes are drawn in. A glyph that touches a box counts as covered. When the line's characters
     * are not its glyphs' characters in order, as for right-to-left text or a ligature, the whole line counts as
     * covered if any glyph is.
     * @param boxes The bounding boxes on the line's page.
     * @return One flag per character of {@link #getText()}, or {@code null} when no character is covered.
     */
    public boolean[] coveredBy(final List<BoundingBox> boxes) {

        if (boxes.isEmpty() || textPositions == null || textPositions.isEmpty()) {
            return null;
        }

        final boolean[] glyphs = new boolean[textPositions.size()];
        boolean any = false;
        for (int i = 0; i < glyphs.length; i++) {
            glyphs[i] = isCovered(textPositions.get(i), boxes, originX, originY);
            any |= glyphs[i];
        }

        if (!any) {
            return null;
        }

        final boolean[] covered = new boolean[text.length()];
        if (matchesGlyphs()) {
            System.arraycopy(glyphs, 0, covered, 0, glyphs.length);
        } else {
            Arrays.fill(covered, true);
        }
        return covered;

    }

    /*
     * Whether each character of the text is its glyph's, in order. The text is in reading order, so right-to-left
     * text is reversed from the glyphs, which are in the order they are placed; a ligature or normalization also
     * changes the characters. Only when the glyphs' characters are the text are the two matched one for one.
     */
    private boolean matchesGlyphs() {

        if (textPositions.size() != text.length()) {
            return false;
        }

        for (int i = 0; i < text.length(); i++) {
            final String unicode = textPositions.get(i).getUnicode();
            if (unicode == null || unicode.length() != 1 || unicode.charAt(0) != text.charAt(i)) {
                return false;
            }
        }

        return true;

    }

    private static boolean isCovered(final TextPosition position, final List<BoundingBox> boxes,
                                     final float originX, final float originY) {

        // The text rendering matrix puts the glyph's baseline origin in user space, less the crop box's corner.
        final Matrix matrix = position.getTextMatrix();
        final float x = matrix.getTranslateX() + originX;
        final float y = matrix.getTranslateY() + originY;
        final float width = Math.max(position.getWidthDirAdj(), 0.01f);
        final float height = Math.max(position.getHeightDir(), 0.01f);

        // The glyph as if set upright: below the baseline too, for descenders.
        final float[] upright = {x, y - height / 4, x + width, y + height};

        // The glyph as the matrix sets it, which may turn it, as for text running up or down the page: its advance
        // along the matrix's baseline and one em across it, a quarter of it below the baseline.
        final float advance = advance(position);
        final float a = matrix.getValue(0, 0) * advance;
        final float b = matrix.getValue(0, 1) * advance;
        final float c = matrix.getValue(1, 0);
        final float d = matrix.getValue(1, 1);
        final float[] xs = {x - c / 4, x + a - c / 4, x + c, x + a + c};
        final float[] ys = {y - d / 4, y + b - d / 4, y + d, y + b + d};
        final float[] turned = {min(xs), min(ys), max(xs), max(ys)};

        for (final BoundingBox box : boxes) {
            final float[] area = {Math.min(box.getX(), box.getX() + box.getW()), Math.min(box.getY(), box.getY() + box.getH()),
                    Math.max(box.getX(), box.getX() + box.getW()), Math.max(box.getY(), box.getY() + box.getH())};
            if (overlaps(upright, area) || overlaps(turned, area)) {
                return true;
            }
        }
        return false;

    }

    // The glyph's advance in text space, where one em is 1, or 0.5 when the font cannot say.
    private static float advance(final TextPosition position) {
        try {
            final int[] codes = position.getCharacterCodes();
            if (position.getFont() != null && codes != null && codes.length > 0) {
                final float width = position.getFont().getWidth(codes[0]) / 1000f;
                if (width > 0) {
                    return width;
                }
            }
        } catch (final IOException | RuntimeException e) {
            // Fall through to the estimate.
        }
        return 0.5f;
    }

    // Whether two areas, each {left, lower, right, upper}, touch.
    private static boolean overlaps(final float[] glyph, final float[] box) {
        return glyph[0] <= box[2] && glyph[2] >= box[0] && glyph[1] <= box[3] && glyph[3] >= box[1];
    }

    private static float min(final float[] values) {
        float min = values[0];
        for (final float value : values) {
            min = Math.min(min, value);
        }
        return min;
    }

    private static float max(final float[] values) {
        float max = values[0];
        for (final float value : values) {
            max = Math.max(max, value);
        }
        return max;
    }

    @Override
    public String toString() {
        return text + " (" + pageNumber + ")";
    }

    public String getText() {
        return text;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public String getLineHash() {
        return lineHash(textPositions, pageNumber);
    }

    /**
     * The line text on a line can wrap onto: the next line below it in the same column, on the same page, with its
     * baseline below the line's by more than a quarter of the line's em and by no more than two, and overlapping it
     * across the page. A line beside it, as in another column, is not. Neither line may be blank.
     * @param lines A document's lines, in reading order.
     * @param above The index of a line.
     * @return The index of the line below it, or -1 if there is none.
     */
    public static int lineBelow(final List<PdfLine> lines, final int above) {

        final PdfLine line = lines.get(above);
        if (line.getText().isBlank() || line.textPositions == null || line.textPositions.isEmpty()) {
            return -1;
        }

        final float em = Math.abs(line.textPositions.get(0).getXScale());
        final float baseline = line.textPositions.get(0).getYDirAdj();

        for (int index = above + 1; index < lines.size(); index++) {

            final PdfLine next = lines.get(index);
            if (next.pageNumber != line.pageNumber) {
                return -1;
            }
            if (next.textPositions == null || next.textPositions.isEmpty()) {
                continue;
            }

            // In reading order, y grows down the page, so no line after one too far down is near enough.
            final float drop = next.textPositions.get(0).getYDirAdj() - baseline;
            if (drop > em * 2) {
                return -1;
            }
            if (drop > em / 4 && next.left() < line.right() && next.right() > line.left()) {
                return next.getText().isBlank() ? -1 : index;
            }

        }

        return -1;

    }

    /**
     * The line that continues a line's column, for the words around a value: the next line that is not blank below it
     * in the same column, on the same page, with its baseline below the line's by more than a quarter of the line's em
     * and overlapping it across the page, however far below. Blank lines, and lines beside it in another column, are
     * passed over. Where {@link #lineBelow} finds a line, this finds the same one.
     * @param lines A document's lines, in reading order.
     * @param above The index of a line.
     * @return The index of the line under it, or -1 if there is none.
     */
    public static int lineUnder(final List<PdfLine> lines, final int above) {

        final PdfLine line = lines.get(above);
        if (line.getText().isBlank() || line.textPositions == null || line.textPositions.isEmpty()) {
            return -1;
        }

        final float em = Math.abs(line.textPositions.get(0).getXScale());
        final float baseline = line.textPositions.get(0).getYDirAdj();

        for (int index = above + 1; index < lines.size(); index++) {

            final PdfLine next = lines.get(index);
            if (next.pageNumber != line.pageNumber) {
                return -1;
            }
            if (next.textPositions == null || next.textPositions.isEmpty() || next.getText().isBlank()) {
                continue;
            }

            final float drop = next.textPositions.get(0).getYDirAdj() - baseline;
            if (drop > em / 4 && next.left() < line.right() && next.right() > line.left()) {
                return index;
            }

        }

        return -1;

    }

    // How far a value may start to the left or right of where the label over it starts, and how far below it, in points.
    // A form prints a box's label at the box's left edge, and the first digit is a little to the right or left of it.
    private static final float LABEL_LEFT = 70;
    private static final float LABEL_RIGHT = 40;
    private static final float LABEL_ABOVE = 36;

    /**
     * Whether a label is on a line above part of a line and directly over it, as a form prints a box's label over the
     * box: the part starts from 70 points left to 40 points right of where the label starts, the label's baseline is
     * above the line's by more than a quarter of the line's em and by no more than 36 points, and no line between the
     * two overlaps the part across the page.
     * @param lines A document's lines, in reading order.
     * @param index The index of the line the part is on.
     * @param start The start of the part in the line's text.
     * @param end The end of the part in the line's text.
     * @param label The label.
     * @return Whether the label is there. {@code false} when a line's characters have no positions of their own.
     */
    public static boolean isDirectlyOver(final List<PdfLine> lines, final int index, final int start, final int end,
                                         final Pattern label) {

        final PdfLine line = lines.get(index);
        if (!line.hasPositionPerCharacter() || start >= end) {
            return false;
        }

        final TextPosition first = line.textPositions.get(start);
        final TextPosition last = line.textPositions.get(end - 1);
        final float left = first.getXDirAdj();
        final float right = last.getXDirAdj() + last.getWidthDirAdj();
        final float em = Math.abs(line.textPositions.get(0).getXScale());

        // How far above the part the nearest label over it is, and the nearest line over it.
        float labelRise = Float.MAX_VALUE;
        float lineRise = Float.MAX_VALUE;

        for (final PdfLine above : samePage(lines, index)) {

            final float rise = above.riseOver(first);
            // Not the line itself, which on a tilted scan can start higher than the part.
            if (above != line && rise > em / 4 && rise <= LABEL_ABOVE) {
                if (above.hasLabelOver(left, label)) {
                    labelRise = Math.min(labelRise, rise);
                }
                if (above.left() < right && above.right() > left) {
                    lineRise = Math.min(lineRise, rise);
                }
            }

        }

        // The label's own line, or one level with it, is not between.
        return labelRise != Float.MAX_VALUE && lineRise >= labelRise - em / 4;

    }

    // The lines on a line's page, before and after it, since a line set a little higher can be read after it.
    private static List<PdfLine> samePage(final List<PdfLine> lines, final int index) {

        final int page = lines.get(index).pageNumber;
        int from = index;
        while (from > 0 && lines.get(from - 1).pageNumber == page) {
            from--;
        }
        int to = index + 1;
        while (to < lines.size() && lines.get(to).pageNumber == page) {
            to++;
        }
        return lines.subList(from, to);

    }

    // How far this line is above a glyph, or 0 when it has no text to compare or runs in another direction.
    private float riseOver(final TextPosition glyph) {

        if (textPositions == null || textPositions.isEmpty() || text.isBlank()
                || textPositions.get(0).getDir() != glyph.getDir()) {
            return 0;
        }
        return glyph.getYDirAdj() - textPositions.get(0).getYDirAdj();

    }

    private boolean hasLabelOver(final float left, final Pattern label) {

        if (!hasPositionPerCharacter()) {
            return false;
        }

        final Matcher matcher = label.matcher(text);
        while (matcher.find()) {
            final float distance = left - textPositions.get(matcher.start()).getXDirAdj();
            if (distance >= -LABEL_LEFT && distance <= LABEL_RIGHT) {
                return true;
            }
        }
        return false;

    }

    private boolean hasPositionPerCharacter() {
        return textPositions != null && !textPositions.isEmpty() && textPositions.size() == text.length();
    }

    private float left() {
        float left = Float.MAX_VALUE;
        for (final TextPosition position : textPositions) {
            left = Math.min(left, position.getXDirAdj());
        }
        return left;
    }

    private float right() {
        float right = -Float.MAX_VALUE;
        for (final TextPosition position : textPositions) {
            right = Math.max(right, position.getXDirAdj() + position.getWidthDirAdj());
        }
        return right;
    }

}
