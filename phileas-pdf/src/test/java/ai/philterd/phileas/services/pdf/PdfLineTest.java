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

import ai.philterd.phileas.policy.graphical.BoundingBox;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

public class PdfLineTest {

    // Eight glyphs 10 wide from x=100 on the baseline y=600; the box covers the first four as placed.
    private static final String PLACED = "חזוהדגבא";

    private static List<TextPosition> glyphs(final String placed) {
        final PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        final List<TextPosition> positions = new ArrayList<>();
        for (int i = 0; i < placed.length(); i++) {
            final float x = 100 + 10 * i;
            positions.add(new TextPosition(0, 612, 792, new Matrix(12, 0, 0, 12, x, 600), x + 10, 600, 12, 10, 3,
                    String.valueOf(placed.charAt(i)), new int[]{placed.charAt(i)}, font, 12, 12));
        }
        return positions;
    }

    private static List<BoundingBox> box() {
        final BoundingBox box = new BoundingBox();
        box.setX(95);
        box.setY(595);
        box.setW(42);
        box.setH(20);
        box.setPage(1);
        return List.of(box);
    }

    @Test
    public void leftToRightTextIsCoveredCharacterByCharacter() {

        final String text = "ABCDEFGH";
        final boolean[] covered = new PdfLine(text, 0, glyphs(text)).coveredBy(box());

        Assertions.assertArrayEquals(new boolean[]{true, true, true, true, false, false, false, false}, covered);

    }

    @Test
    public void rightToLeftTextUnderPartOfABoxIsCoveredWhole() {

        // The extractor gives the text in reading order, the reverse of the order its glyphs are placed in.
        final String text = new StringBuilder(PLACED).reverse().toString();
        final boolean[] covered = new PdfLine(text, 0, glyphs(PLACED)).coveredBy(box());

        // Each covered glyph's character, the last four of the text, must be covered.
        for (int i = 4; i < 8; i++) {
            Assertions.assertTrue(covered[i], "character " + i);
        }

    }

}
