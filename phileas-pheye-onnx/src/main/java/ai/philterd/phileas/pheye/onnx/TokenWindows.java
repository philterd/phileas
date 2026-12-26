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

import java.util.ArrayList;
import java.util.List;

/**
 * Divides words into overlapping windows of at most a number of tokens. The model's memory grows steeply with
 * the tokens in one call, and a word can be any number of tokens.
 *
 * <p>Each window owns some of its words, and every word is owned by exactly one window. A window includes at
 * least the {@code maxWidth - 1} words after the last one it owns, so every span starting at a word it owns
 * lies wholly inside it.
 */
final class TokenWindows {

    /** The most words of context on each side of a window's owned words, beyond those a span needs. */
    private static final int CONTEXT_WORDS = 32;

    /** A window over word indices: the model sees {@code [start, end)} and reports {@code [ownedStart, ownedEnd)}. */
    record Window(int start, int end, int ownedStart, int ownedEnd) {}

    private TokenWindows() {
    }

    /**
     * The most tokens of one word to use when text is over the limit. The widest span and the words after it
     * then always fit in a window.
     */
    static int maxTokensPerWord(final int maxTokens, final int maxWidth) {
        return Math.max(1, maxTokens / (2 * maxWidth));
    }

    /**
     * The windows for the words.
     * @param tokens The tokens in each word. When they total more than {@code maxTokens}, none may be more than
     *               {@link #maxTokensPerWord}.
     * @param maxTokens The most tokens in a window, at least {@code 2 * maxWidth}.
     * @param maxWidth The most words one span can cover.
     * @return The windows, in order.
     */
    static List<Window> of(final int[] tokens, final int maxTokens, final int maxWidth) {

        final List<Window> windows = new ArrayList<>();
        int start = 0;
        int ownedStart = 0;

        while (true) {

            int end = start;
            int total = 0;
            while (end < tokens.length && total + tokens[end] <= maxTokens) {
                total += tokens[end++];
            }

            if (end == tokens.length) {
                windows.add(new Window(start, end, ownedStart, end));
                return windows;
            }

            final int ownedEnd = Math.min(end - (maxWidth - 1), contextStart(tokens, end, maxTokens / 4));
            windows.add(new Window(start, end, ownedStart, ownedEnd));

            start = contextStart(tokens, ownedEnd, maxTokens / 4);
            ownedStart = ownedEnd;

        }

    }

    /** The first of the words before {@code end} that fit in the context's words and tokens. */
    private static int contextStart(final int[] tokens, final int end, final int maxTokens) {
        int start = end;
        int total = 0;
        while (start > 0 && end - start < CONTEXT_WORDS && total + tokens[start - 1] <= maxTokens) {
            total += tokens[--start];
        }
        return start;
    }

}
