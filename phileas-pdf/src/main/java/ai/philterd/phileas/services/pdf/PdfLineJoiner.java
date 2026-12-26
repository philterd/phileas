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

import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Joins the words PDFBox reads as one line into one text. When a PDF places its words by position instead of
 * writing space characters, PDFBox passes each word on its own, with a word separator between them. Words up to
 * 1.5 em apart are joined with a space; a wider gap, as between columns, starts a new line, as it did before. The
 * text extractor and the redactor both join them the same way, so a line's text and its hash agree between the two.
 */
final class PdfLineJoiner {

    /** A line's text, with one glyph position for each of its characters. */
    record Line(String text, List<TextPosition> textPositions) { }

    // A wider gap, as between columns or table cells on the same baseline, starts a new line instead.
    private static final float MAX_GAP_EMS = 1.5f;

    private final StringBuilder text = new StringBuilder();
    private final List<TextPosition> positions = new ArrayList<>();
    private boolean separatorPending;

    /**
     * Adds a word.
     * @return The line the previous words make, when this word starts a new one, or {@code null}.
     */
    Line add(final String word, final List<TextPosition> wordPositions) {

        // Text with no glyphs has nothing to redact and would leave the line's characters out of step with them.
        if (wordPositions.isEmpty()) {
            return null;
        }

        final TextPosition previous = positions.isEmpty() ? null : positions.get(positions.size() - 1);
        final TextPosition next = wordPositions.get(0);

        Line finished = null;

        if (!separatorPending || previous == null || gapWidth(previous, next) > MAX_GAP_EMS * em(previous)) {
            finished = flush();
        } else {
            // The gap between the words becomes a space, with a glyph position where the gap starts.
            text.append(' ');
            positions.add(gap(previous, next));
        }

        separatorPending = false;
        text.append(word);
        positions.addAll(perCharacter(word, wordPositions));

        return finished;

    }

    /** Notes that the next word is on the same line. */
    void wordSeparator() {
        separatorPending = true;
    }

    /** @return The line the words added since the last line make, or {@code null} if there are none. */
    Line flush() {

        separatorPending = false;

        if (text.isEmpty()) {
            return null;
        }

        final Line line = new Line(text.toString(), List.copyOf(positions));
        text.setLength(0);
        positions.clear();
        return line;

    }

    /*
     * One position for each character of the word. A ligature's glyph stands for each character its text
     * normalizes to; failing that, each character gets the glyph at its share of the word. Without this, every
     * character after such a word on the line would be matched to the wrong glyph.
     */
    static List<TextPosition> perCharacter(final String word, final List<TextPosition> wordPositions) {

        if (word.length() == wordPositions.size()) {
            return wordPositions;
        }

        final List<TextPosition> expanded = new ArrayList<>(word.length());
        for (final TextPosition position : wordPositions) {
            final String unicode = position.getUnicode() == null ? ""
                    : Normalizer.normalize(position.getUnicode(), Normalizer.Form.NFKC);
            for (int i = 0; i < unicode.length(); i++) {
                expanded.add(position);
            }
        }
        if (expanded.size() == word.length()) {
            return expanded;
        }

        final List<TextPosition> proportional = new ArrayList<>(word.length());
        for (int i = 0; i < word.length(); i++) {
            proportional.add(wordPositions.get((int) ((long) i * wordPositions.size() / word.length())));
        }
        return proportional;

    }

    // The distance from where the previous glyph ends to where the next one starts.
    private static float gapWidth(final TextPosition previous, final TextPosition next) {
        return (float) Math.hypot(next.getTextMatrix().getTranslateX() - previous.getEndX(),
                next.getTextMatrix().getTranslateY() - previous.getEndY());
    }

    // One em in page units: the glyph's rendering matrix includes its font size.
    private static float em(final TextPosition position) {
        return Math.abs(position.getXScale());
    }

    /*
     * A space glyph where the previous glyph ends, toward the next one. It is no wider than a space, so a redaction box
     * that ends at the glyph after a value reaches as far as it does in a PDF written with space characters.
     */
    private static TextPosition gap(final TextPosition previous, final TextPosition next) {

        final float startX = previous.getEndX();
        final float startY = previous.getEndY();
        final float distance = gapWidth(previous, next);
        final float space = previous.getWidthOfSpace() > 0 ? previous.getWidthOfSpace() : em(previous) / 4;
        final float width = Math.min(distance, space);
        final float scale = distance > 0 ? width / distance : 0;

        final Matrix matrix = previous.getTextMatrix().clone();
        matrix.setValue(2, 0, startX);
        matrix.setValue(2, 1, startY);

        final float endX = startX + (next.getTextMatrix().getTranslateX() - startX) * scale;
        final float endY = startY + (next.getTextMatrix().getTranslateY() - startY) * scale;

        return new TextPosition(previous.getRotation(), previous.getPageWidth(), previous.getPageHeight(), matrix,
                endX, endY, previous.getHeight(), width, previous.getWidthOfSpace(), " ", new int[]{32},
                previous.getFont(), previous.getFontSize(), (int) previous.getFontSizeInPt());

    }

}
