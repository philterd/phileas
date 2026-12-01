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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

public class PdfLineJoinerTest {

    @Test
    public void wordsOnOneLineAreJoinedWithAGapGlyph() {

        final PdfLineJoiner joiner = new PdfLineJoiner();

        Assertions.assertNull(joiner.add("ab", glyphs("ab", 72)));
        joiner.wordSeparator();
        Assertions.assertNull(joiner.add("cd", glyphs("cd", 100)));

        final PdfLineJoiner.Line line = joiner.flush();

        Assertions.assertEquals("ab cd", line.text());
        Assertions.assertEquals(5, line.textPositions().size());

        // The gap glyph starts where "b" ends, toward "c", and is no wider than a space.
        final TextPosition gap = line.textPositions().get(2);
        Assertions.assertEquals(" ", gap.getUnicode());
        Assertions.assertEquals(72 + 2 * 6, gap.getXDirAdj(), 0.001);
        Assertions.assertEquals(3, gap.getWidthDirAdj(), 0.001);

    }

    @Test
    public void aGapWiderThanOneAndAHalfEmsStartsANewLine() {

        // At 12 pt, a gap of more than 18 pt, as between columns or table cells, is not a word gap.
        final PdfLineJoiner joiner = new PdfLineJoiner();

        joiner.add("ab", glyphs("ab", 72));
        joiner.wordSeparator();
        final PdfLineJoiner.Line first = joiner.add("cd", glyphs("cd", 84 + 18.5f));

        Assertions.assertEquals("ab", first.text());
        Assertions.assertEquals("cd", joiner.flush().text());

        joiner.add("ab", glyphs("ab", 72));
        joiner.wordSeparator();
        Assertions.assertNull(joiner.add("cd", glyphs("cd", 84 + 17.5f)));
        Assertions.assertEquals("ab cd", joiner.flush().text());

    }

    @Test
    public void aWordWithoutASeparatorStartsANewLine() {

        final PdfLineJoiner joiner = new PdfLineJoiner();

        Assertions.assertNull(joiner.add("one", glyphs("one", 72)));
        final PdfLineJoiner.Line first = joiner.add("two", glyphs("two", 72));

        Assertions.assertEquals("one", first.text());
        Assertions.assertEquals("two", joiner.flush().text());
        Assertions.assertNull(joiner.flush());

    }

    @Test
    public void aLigatureGlyphStandsForEachOfItsCharacters() {

        // PDFBox normalizes the ligature U+FB01 in a word's text to "fi", one glyph for two characters.
        final List<TextPosition> positions = new ArrayList<>();
        positions.add(glyph("ﬁ", 72));
        positions.add(glyph("n", 78));
        positions.add(glyph("e", 84));

        final List<TextPosition> perCharacter = PdfLineJoiner.perCharacter("fine", positions);

        Assertions.assertEquals(4, perCharacter.size());
        Assertions.assertSame(positions.get(0), perCharacter.get(0));
        Assertions.assertSame(positions.get(0), perCharacter.get(1));
        Assertions.assertSame(positions.get(1), perCharacter.get(2));
        Assertions.assertSame(positions.get(2), perCharacter.get(3));

    }

    @Test
    public void otherwiseEachCharacterGetsTheGlyphAtItsShareOfTheWord() {

        final List<TextPosition> positions = glyphs("xy", 72);

        final List<TextPosition> perCharacter = PdfLineJoiner.perCharacter("abcd", positions);

        Assertions.assertEquals(List.of(positions.get(0), positions.get(0), positions.get(1), positions.get(1)),
                perCharacter);

    }

    @Test
    public void wordsAfterALigatureStayMatchedToTheirGlyphs() {

        final PdfLineJoiner joiner = new PdfLineJoiner();

        final List<TextPosition> fine = new ArrayList<>();
        fine.add(glyph("ﬁ", 72));
        fine.add(glyph("n", 78));
        fine.add(glyph("e", 84));
        joiner.add("fine", fine);
        joiner.wordSeparator();
        final List<TextPosition> value = glyphs("123", 100);
        joiner.add("123", value);

        final PdfLineJoiner.Line line = joiner.flush();

        Assertions.assertEquals(line.text().length(), line.textPositions().size());
        Assertions.assertSame(value.get(0), line.textPositions().get(line.text().indexOf("123")));

    }

    // 12 pt glyphs 6 points wide, one per character, starting at x on a baseline at y = 700, with a 3 pt space.
    private static List<TextPosition> glyphs(final String text, final float x) {
        final List<TextPosition> glyphs = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            glyphs.add(glyph(text.substring(i, i + 1), x + i * 6));
        }
        return glyphs;
    }

    private static TextPosition glyph(final String unicode, final float x) {
        return new TextPosition(0, 612, 792, new Matrix(12, 0, 0, 12, x, 700), x + 6, 700, 10, 6, 3, unicode,
                new int[]{unicode.charAt(0)}, null, 1, 12);
    }

}
