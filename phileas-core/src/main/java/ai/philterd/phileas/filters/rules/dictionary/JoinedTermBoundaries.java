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
package ai.philterd.phileas.filters.rules.dictionary;

import java.util.Arrays;

/**
 * Where a dictionary term can start and end when punctuation joins it to other text. A letter, digit, or underscore
 * beside a term always prevents a match. For a policy's own terms, any other character is a boundary, except that an
 * apostrophe before a letter ends a term only in a possessive {@code 's}, so not in {@code Smith'd}. The bundled lists
 * hold many ordinary words, so for them the punctuation must include one of {@code : , ; /}, and a web address or file
 * path is not divided. A possessive {@code 's} can come between a term and its boundary. See issue #715.
 */
final class JoinedTermBoundaries {

    private final String text;
    private final boolean[] starts;
    private final boolean[] ends;

    JoinedTermBoundaries(final String text, final boolean bundled) {

        this.text = text;
        this.starts = new boolean[text.length() + 1];
        this.ends = new boolean[text.length() + 1];

        int i = 0;
        while (i < text.length()) {
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            final int start = i;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i > start) {
                addToken(start, i, bundled);
            }
        }

    }

    boolean canStart(final int index) {
        return starts[index];
    }

    boolean canEnd(final int index) {
        return ends[index];
    }

    private void addToken(final int start, final int end, final boolean bundled) {

        final boolean[] divides = new boolean[end - start];
        if (bundled) {
            markSeparators(start, end, divides);
        } else {
            Arrays.fill(divides, true);
        }

        // Whether the punctuation passed since the last word character is a boundary. The edge of the token is one.
        boolean open = true;
        for (int i = start; i < end; i++) {
            starts[i] = open && (i == start || !isWordCharacter(i - 1));
            open = !isWordCharacter(i) && (open || divides[i - start]);
        }

        open = true;
        for (int i = end; i > start; i--) {
            ends[i] = (open && (i == end || !isWordCharacter(i)) && !beginsOtherEnding(i, end))
                    || (isPossessive(i, end) && ends[i + 2]);
            open = !isWordCharacter(i - 1) && (open || divides[i - 1 - start]);
        }

    }

    /** Whether an apostrophe and a letter are at {@code index}, other than a possessive {@code 's}. */
    private boolean beginsOtherEnding(final int index, final int end) {
        return index + 1 < end && isApostrophe(text.charAt(index)) && Character.isLetter(text.charAt(index + 1))
                && !isPossessive(index, end);
    }

    /** Whether a possessive {@code 's} that ends a word is at {@code index}. */
    private boolean isPossessive(final int index, final int end) {
        return index + 1 < end && isApostrophe(text.charAt(index))
                && (text.charAt(index + 1) == 's' || text.charAt(index + 1) == 'S')
                && (index + 2 == end || !isWordCharacter(index + 2));
    }

    private static boolean isApostrophe(final char c) {
        return c == '\'' || c == '\u2019';
    }

    /** A row of a CSV file or a JSON object can be one token, so each of its values is checked for an address alone. */
    private void markSeparators(final int start, final int end, final boolean[] divides) {

        int valueStart = start;
        for (int i = start; i <= end; i++) {

            if (i < end && !isValueSeparator(text.charAt(i))) {
                continue;
            }
            if (i < end) {
                divides[i - start] = text.charAt(i) != '"';
            }
            if (!isAddressOrPath(start, valueStart, i)) {
                for (int k = valueStart; k < i; k++) {
                    divides[k - start] = text.charAt(k) == ':' || text.charAt(k) == '/';
                }
            }
            valueStart = i + 1;

        }

    }

    private static boolean isValueSeparator(final char c) {
        return c == ',' || c == ';' || c == '"';
    }

    /**
     * Whether the value at {@code [start, end)} looks like a web address or file path: it has a backslash, a slash that
     * begins a path, as in {@code /home} and {@code https://}, or a slash along with a period before a lowercase letter
     * or digit, as in {@code example.com/a} but not {@code Dr.Smith/Jones}.
     */
    private boolean isAddressOrPath(final int tokenStart, final int start, final int end) {

        boolean hasSlash = false;
        for (int i = start; i < end; i++) {
            if (text.charAt(i) == '\\') {
                return true;
            }
            hasSlash |= text.charAt(i) == '/';
        }
        if (!hasSlash) {
            return false;
        }

        // Whether a slash here would begin a path. One after a closing quotation mark, as in "John"/Jones, would not.
        boolean beginsPath = start == tokenStart || text.charAt(start - 1) != '"'
                || start - 1 == tokenStart || !isWordCharacter(start - 2);

        for (int i = start; i < end; i++) {
            final char c = text.charAt(i);
            final char next = i + 1 < end ? text.charAt(i + 1) : ' ';
            if (c == '/' && beginsPath && (next == '/' || (i + 1 < end && isWordCharacter(i + 1)))) {
                return true;
            }
            if (c == '.' && i > start && Character.isLetterOrDigit(text.charAt(i - 1))
                    && (Character.isLowerCase(next) || Character.isDigit(next))) {
                return true;
            }
            beginsPath = !isWordCharacter(i) && (beginsPath || c == ':' || c == '=');
        }

        return false;

    }

    /** A letter, digit, or underscore, or a combining mark, which belongs to the letter before it. */
    private boolean isWordCharacter(final int index) {
        final char c = text.charAt(index);
        final int codePoint = Character.isLowSurrogate(c) ? text.codePointBefore(index + 1) : text.codePointAt(index);
        if (Character.isLetterOrDigit(codePoint) || codePoint == '_') {
            return true;
        }
        final int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

}
