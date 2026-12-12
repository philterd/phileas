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
package ai.philterd.phileas.pheye.onnx;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenWindowsTest {

    @Test
    void wordsWithinTheLimitAreOneWindow() {
        assertEquals(List.of(new TokenWindows.Window(0, 4, 0, 4)), TokenWindows.of(new int[]{10, 20, 30, 40}, 100, 2));
    }

    @Test
    void wordsOverTheLimitAreDivided() {
        final int[] tokens = new int[100];
        Arrays.fill(tokens, 20);
        assertTrue(TokenWindows.of(tokens, 1024, 12).size() > 1);
        check(tokens, 1024, 12);
    }

    @Test
    void everyWordIsOwnedOnceAndEverySpanFitsItsWindow() {

        final Random random = new Random(633);

        for (int i = 0; i < 5000; i++) {
            final int maxWidth = 1 + random.nextInt(14);
            final int maxTokens = 2 * maxWidth + random.nextInt(i % 2 == 0 ? 20 : 1200);
            final int most = 1 + random.nextInt(TokenWindows.maxTokensPerWord(maxTokens, maxWidth));
            final int[] tokens = random.ints(1 + random.nextInt(512), 1, most + 1).toArray();
            check(tokens, maxTokens, maxWidth);
        }

    }

    /** Every word at the most tokens allowed is the case with the least room to advance. */
    @Test
    void wordsAtTheMostTokensAllowedStillAdvance() {
        for (int maxWidth = 1; maxWidth <= 40; maxWidth++) {
            for (int maxTokens = 2 * maxWidth; maxTokens < 2 * maxWidth + 200; maxTokens++) {
                final int[] tokens = new int[200];
                Arrays.fill(tokens, TokenWindows.maxTokensPerWord(maxTokens, maxWidth));
                check(tokens, maxTokens, maxWidth);
            }
        }
    }

    private static void check(final int[] tokens, final int maxTokens, final int maxWidth) {

        int owned = 0;
        for (final TokenWindows.Window window : TokenWindows.of(tokens, maxTokens, maxWidth)) {
            assertEquals(owned, window.ownedStart(), "the windows own every word once, in order");
            assertTrue(window.ownedEnd() > window.ownedStart(), "each window owns a word");
            assertTrue(window.start() <= window.ownedStart());
            assertTrue(Arrays.stream(tokens, window.start(), window.end()).sum() <= maxTokens, "within the limit");
            assertTrue(Math.min(window.ownedEnd() - 1 + maxWidth, tokens.length) <= window.end(),
                    "the widest span from the last owned word is inside the window");
            owned = window.ownedEnd();
        }
        assertEquals(tokens.length, owned);

    }

}
