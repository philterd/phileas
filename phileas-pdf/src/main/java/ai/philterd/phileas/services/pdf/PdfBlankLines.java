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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Takes out the underscores and spaces that a value is printed over, as on a form's blank line. PDFBox sorts a line's
 * characters by where they start, so they would otherwise be mixed into the value.
 *
 * <p>An underscore under a value is left out, and one beside it is read as a space, so the blank line does not become
 * part of the value. The value's own underscores and spaces are kept. They are told from the blank line's by what
 * they were drawn with: a run of underscores and spaces with other text printed over any of it is a blank line.</p>
 */
final class PdfBlankLines {

    // A character this many times taller or shorter is not on the same line, such as a watermark across the page.
    private static final float MAX_HEIGHT_RATIO = 3;

    // Underscores between two words of one value, up to this width, are read as one space, as PdfLineJoiner would.
    private static final float MAX_GAP_EMS = 1.5f;

    private static final float MAX_WIDTH_TO_HEIGHT = 10;

    /** A character with its place along the line, measured in the direction of its text. */
    private record Glyph(TextPosition position, boolean blank, float direction, float start, float end, float y,
                         float height) {

        static Glyph of(final TextPosition position) {
            final float start = position.getXDirAdj();
            return new Glyph(position, isBlank(position), position.getDir(), start, start + position.getWidthDirAdj(),
                    position.getYDirAdj(), position.getHeightDir());
        }

        float width() {
            return end - start;
        }

        boolean underscore() {
            return blank && position.getUnicode().indexOf('_') >= 0;
        }

        // The test PDFBox sorts by, so these are the characters it would put in one line.
        boolean onLineOf(final Glyph other) {
            return direction == other.direction
                    && height <= other.height * MAX_HEIGHT_RATIO && other.height <= height * MAX_HEIGHT_RATIO
                    && (Math.abs(y - other.y) < .1 || other.y >= y - height && other.y <= y
                    || y >= other.y - other.height && y <= other.y);
        }

        float overlap(final Glyph other) {
            return Math.min(end, other.end) - Math.max(start, other.start);
        }

    }

    /** Characters sorted by where they start, to find those near a place on the line. */
    private static final class Index {

        private final List<Glyph> glyphs;
        private final float widest;

        Index(final List<Glyph> glyphs) {
            this.glyphs = new ArrayList<>(glyphs);
            this.glyphs.removeIf(glyph -> glyph.width() > glyph.height * MAX_WIDTH_TO_HEIGHT);
            this.glyphs.sort(Comparator.comparingDouble(Glyph::start));
            this.widest = (float) this.glyphs.stream().mapToDouble(Glyph::width).max().orElse(0);
        }

        List<Glyph> near(final Glyph glyph, final Set<Glyph> except) {

            final float from = glyph.start - widest - glyph.width();
            int low = 0;
            int high = glyphs.size();
            while (low < high) {
                final int middle = (low + high) >>> 1;
                if (glyphs.get(middle).start < from) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }

            final List<Glyph> near = new ArrayList<>();
            final float to = glyph.end + widest;
            for (int i = low; i < glyphs.size() && glyphs.get(i).start <= to; i++) {
                final Glyph other = glyphs.get(i);
                if (other.onLineOf(glyph) && !except.contains(other)) {
                    near.add(other);
                }
            }
            return near;

        }

    }

    private PdfBlankLines() {
    }

    /**
     * Whether a character is an underscore or a space. PDFBox must not drop these as duplicates of one another: an
     * underscore in a value is where the blank line has one too, and the value's is the one to keep.
     */
    static boolean isBlank(final TextPosition position) {
        final String text = position.getUnicode();
        return text != null && !text.isEmpty() && text.chars().allMatch(c -> c == '_' || c == ' ' || c == '\u00a0');
    }

    /** @param articles The page's characters, in the order they were drawn. */
    static void remove(final List<List<TextPosition>> articles) {
        for (final List<TextPosition> article : articles) {
            if (article.stream().anyMatch(PdfBlankLines::isBlank)) {
                final List<TextPosition> kept = read(article);
                article.clear();
                article.addAll(kept);
            }
        }
    }

    private static List<TextPosition> read(final List<TextPosition> article) {

        final List<Glyph> glyphs = article.stream().map(Glyph::of).toList();
        final List<Glyph> text = new ArrayList<>(glyphs.stream().filter(glyph -> !glyph.blank).toList());
        final Index printed = new Index(text);

        // The characters to print in place of each blank, which is null for one that is left out.
        final Map<Glyph, TextPosition> blanks = new IdentityHashMap<>();
        final List<int[]> blankLines = new ArrayList<>();
        final Duplicates duplicates = new Duplicates();

        for (int i = 0; i < glyphs.size(); i++) {
            if (glyphs.get(i).blank) {
                final int start = i;
                while (i + 1 < glyphs.size() && glyphs.get(i + 1).blank && follows(glyphs.get(i), glyphs.get(i + 1))) {
                    i++;
                }
                if (isPrintedOver(glyphs, start, i + 1, printed)) {
                    blankLines.add(new int[]{start, i + 1});
                } else {
                    for (final Glyph glyph : glyphs.subList(start, i + 1)) {
                        final boolean duplicate = duplicates.contains(glyph);
                        blanks.put(glyph, duplicate ? null : glyph.position);
                        if (!duplicate) {
                            text.add(glyph);
                        }
                    }
                }
            }
        }

        // The text over a blank line includes its own underscores and spaces.
        final Index values = blankLines.isEmpty() ? printed : new Index(text);
        final Duplicates blankLineDuplicates = new Duplicates();
        for (final int[] run : blankLines) {
            readBlankLine(glyphs, run[0], run[1], values, blankLineDuplicates, blanks);
        }

        final List<TextPosition> kept = new ArrayList<>(article.size());
        for (final Glyph glyph : glyphs) {
            final TextPosition position = glyph.blank ? blanks.get(glyph) : glyph.position;
            if (position != null) {
                kept.add(position);
            }
        }
        return kept;

    }

    private static boolean follows(final Glyph previous, final Glyph next) {
        return next.onLineOf(previous) && Math.abs(next.start - previous.end) <= Math.max(previous.height, next.height);
    }

    // The characters written just before and after a run, when they are beside it and not printed over it.
    private static Set<Glyph> beside(final List<Glyph> glyphs, final int start, final int end) {
        final Set<Glyph> beside = Collections.newSetFromMap(new IdentityHashMap<>());
        if (start > 0 && glyphs.get(start - 1).start <= glyphs.get(start).start) {
            beside.add(glyphs.get(start - 1));
        }
        if (end < glyphs.size() && glyphs.get(end).start >= glyphs.get(end - 1).start) {
            beside.add(glyphs.get(end));
        }
        return beside;
    }

    private static boolean isPrintedOver(final List<Glyph> glyphs, final int start, final int end, final Index printed) {
        final Set<Glyph> beside = beside(glyphs, start, end);
        for (final Glyph glyph : glyphs.subList(start, end)) {
            final List<Glyph> near = printed.near(glyph, beside);
            // Characters that only touch it may be its own word's, drawn separately.
            if (isInside(glyph, near) && near.stream().anyMatch(other -> other.overlap(glyph) > glyph.width() / 4)) {
                return true;
            }
            if (glyph.underscore() && near.stream()
                    .anyMatch(other -> other.overlap(glyph) > Math.min(glyph.width(), other.width()) / 2)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a blank starts within text printed over it: in or right after one character, with another following
     * before both end. This is where it would be sorted between the two.
     */
    private static boolean isInside(final Glyph glyph, final List<Glyph> near) {
        final float tolerance = glyph.width() / 10;
        float leftEnd = Float.NEGATIVE_INFINITY;
        float rightStart = Float.POSITIVE_INFINITY;
        for (final Glyph other : near) {
            if (other.start > glyph.start + tolerance) {
                rightStart = Math.min(rightStart, other.start);
            } else {
                leftEnd = Math.max(leftEnd, other.end);
            }
        }
        return leftEnd >= glyph.start - tolerance && rightStart <= Math.max(leftEnd, glyph.end) + tolerance;
    }

    private static void readBlankLine(final List<Glyph> glyphs, final int start, final int end, final Index values,
                                      final Duplicates duplicates, final Map<Glyph, TextPosition> blanks) {

        final Set<Glyph> beside = beside(glyphs, start, end);
        final List<Glyph> run = new ArrayList<>();
        final List<Boolean> under = new ArrayList<>();
        final List<Boolean> touched = new ArrayList<>();

        for (final Glyph glyph : glyphs.subList(start, end)) {
            if (duplicates.contains(glyph)) {
                blanks.put(glyph, null);
                continue;
            }
            final List<Glyph> near = values.near(glyph, beside);
            run.add(glyph);
            // Under a value, or under its last character, which has nothing after it.
            under.add(isInside(glyph, near) || near.stream().anyMatch(other ->
                    other.start <= glyph.start + glyph.width() / 10 && other.overlap(glyph) > glyph.width() / 2));
            touched.add(near.stream().anyMatch(other -> other.overlap(glyph) > glyph.width() / 10));
        }

        for (int i = 0; i < run.size(); i++) {

            if (under.get(i)) {
                blanks.put(run.get(i), i == 0 && runsIntoLabel(glyphs, start, values, beside) ? spaceBefore(run.get(i)) : null);
                continue;
            }

            int last = i;
            while (last + 1 < run.size() && !under.get(last + 1)) {
                last++;
            }

            final boolean between = i > 0 && last + 1 < run.size();
            final float gap = run.get(last).end - run.get(i).start;
            final boolean oneSpace = between && gap <= MAX_GAP_EMS * Math.abs(run.get(i).position.getXScale());

            for (int j = i; j <= last; j++) {
                final boolean besideValue = touched.get(j) || j == i && i > 0 || j == last && last + 1 < run.size();
                if (oneSpace && j > i) {
                    blanks.put(run.get(j), null);
                } else {
                    blanks.put(run.get(j), besideValue || oneSpace ? space(run.get(j)) : run.get(j).position);
                }
            }
            i = last;

        }

    }

    // Whether a value starts where the blank line does, so that it would run into the label written just before.
    private static boolean runsIntoLabel(final List<Glyph> glyphs, final int start, final Index values, final Set<Glyph> beside) {
        final Glyph first = glyphs.get(start);
        return start > 0 && beside.contains(glyphs.get(start - 1)) && follows(glyphs.get(start - 1), first)
                && values.near(first, beside).stream().noneMatch(other ->
                other.start < first.start - first.width() / 10 && other.end > first.start);
    }

    private static TextPosition space(final Glyph glyph) {
        final TextPosition from = glyph.position;
        return glyph.underscore() ? space(from, from.getTextMatrix(), from.getEndX(), from.getEndY(), from.getWidth()) : from;
    }

    // A space that ends a little way into the glyph, and starts as far before it, so it sorts ahead of the value.
    private static TextPosition spaceBefore(final Glyph glyph) {
        final TextPosition from = glyph.position;
        final Matrix matrix = from.getTextMatrix().clone();
        final float x = matrix.getTranslateX();
        final float y = matrix.getTranslateY();
        final float stepX = (from.getEndX() - x) / 5;
        final float stepY = (from.getEndY() - y) / 5;
        matrix.setValue(2, 0, x - stepX);
        matrix.setValue(2, 1, y - stepY);
        return space(from, matrix, x + stepX, y + stepY, from.getWidth() * 2 / 5);
    }

    private static TextPosition space(final TextPosition from, final Matrix matrix, final float endX, final float endY,
                                      final float width) {
        return new TextPosition(from.getRotation(), from.getPageWidth(), from.getPageHeight(), matrix, endX, endY,
                from.getHeight(), width, from.getWidthOfSpace(), " ", new int[]{32}, from.getFont(),
                from.getFontSize(), (int) from.getFontSizeInPt());
    }

    /** Finds a character drawn again in the same place, as for a bold effect, by the test PDFBox uses for others. */
    private static final class Duplicates {

        private final Map<String, TreeMap<Float, TreeSet<Float>>> seen = new HashMap<>();

        boolean contains(final Glyph glyph) {

            final float x = glyph.position.getX();
            final float y = glyph.position.getY();
            final float tolerance = glyph.position.getWidth() / glyph.position.getUnicode().length() / 3;
            final TreeMap<Float, TreeSet<Float>> same = seen.computeIfAbsent(glyph.position.getUnicode(), k -> new TreeMap<>());

            if (tolerance > 0) {
                for (final TreeSet<Float> ys : same.subMap(x - tolerance, x + tolerance).values()) {
                    if (!ys.subSet(y - tolerance, y + tolerance).isEmpty()) {
                        return true;
                    }
                }
            }

            same.computeIfAbsent(x, k -> new TreeSet<>()).add(y);
            return false;

        }

    }

}
