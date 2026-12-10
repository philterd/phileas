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
package ai.philterd.phileas.services.classes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Splits text into words the way PhiSQL's cue word catalog defines them: the parts between whitespace, with every
 * character that is not a letter, a digit, or a combining mark removed, in lowercase. A part with nothing left is
 * not a word.
 */
final class CueText {

    // No cue is anywhere near this long. A longer part ends the search in its direction, so a document with no
    // whitespace is not scanned from every address in it.
    private static final int MAX_PART_LENGTH = 1000;

    /**
     * A part of the text between whitespace.
     * @param start Where it starts.
     * @param end Where it ends.
     * @param word Its word, which is empty when it has no letter or digit.
     */
    record Part(int start, int end, String word) {

        boolean isWord() {
            return !word.isEmpty();
        }

    }

    private CueText() {
    }

    static List<String> words(final String text) {
        final List<String> words = new ArrayList<>();
        for (int i = 0; i < text.length(); ) {
            if (isWhitespace(text.charAt(i))) {
                i++;
                continue;
            }
            final int start = i;
            while (i < text.length() && !isWhitespace(text.charAt(i))) {
                i++;
            }
            final String word = word(text.substring(start, i));
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    /** The parts before a position, back to the first of the given number of words, in the order of the text. */
    static List<Part> before(final String text, final int position, final int words) {
        final List<Part> parts = new ArrayList<>();
        int found = 0;
        int i = position;
        while (found < words) {
            while (i > 0 && isWhitespace(text.charAt(i - 1))) {
                i--;
            }
            final int end = i;
            while (i > 0 && !isWhitespace(text.charAt(i - 1)) && end - i <= MAX_PART_LENGTH) {
                i--;
            }
            if (i == end || end - i > MAX_PART_LENGTH) {
                break;
            }
            final Part part = new Part(i, end, word(text.substring(i, end)));
            parts.add(part);
            if (part.isWord()) {
                found++;
            }
        }
        Collections.reverse(parts);
        return parts;
    }

    /** Up to the given number of words after a position. */
    static List<String> after(final String text, final int position, final int words) {
        final List<String> found = new ArrayList<>();
        int i = position;
        while (found.size() < words) {
            while (i < text.length() && isWhitespace(text.charAt(i))) {
                i++;
            }
            final int start = i;
            while (i < text.length() && !isWhitespace(text.charAt(i)) && i - start <= MAX_PART_LENGTH) {
                i++;
            }
            if (i == start || i - start > MAX_PART_LENGTH) {
                break;
            }
            final String word = word(text.substring(start, i));
            if (!word.isEmpty()) {
                found.add(word);
            }
        }
        return found;
    }

    static List<String> wordsOf(final List<Part> parts) {
        return parts.stream().filter(Part::isWord).map(Part::word).toList();
    }

    /** Whether any of the cues is among the words, together and in order. */
    static boolean contains(final List<String> words, final List<ClassCue> cues) {
        return cues.stream().anyMatch(cue -> Collections.indexOfSubList(words, cue.words()) >= 0);
    }

    static String word(final String part) {
        final StringBuilder word = new StringBuilder(part.length());
        part.codePoints().filter(CueText::isWordCharacter).forEach(word::appendCodePoint);
        return word.toString().toLowerCase(Locale.ROOT);
    }

    static boolean isWordCharacter(final int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.DECIMAL_DIGIT_NUMBER, Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK,
                 Character.ENCLOSING_MARK -> true;
            default -> Character.isLetter(codePoint);
        };
    }

    // As .NET's char.IsWhiteSpace has it, which includes the no-break spaces, so every runtime splits alike.
    static boolean isWhitespace(final char c) {
        return Character.isSpaceChar(c) || (c >= '\t' && c <= '\r') || c == '\u0085';
    }

}
