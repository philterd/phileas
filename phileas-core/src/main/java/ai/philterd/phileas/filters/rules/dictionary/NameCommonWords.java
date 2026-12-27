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
package ai.philterd.phileas.filters.rules.dictionary;

import ai.philterd.phileas.model.filtering.FilterType;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * First names and surnames in the bundled lists that are also common English words, such as {@code Will},
 * {@code Grant}, and {@code Brown}, and the check for whether one is used as a name. See issues #587 and #698.
 */
final class NameCommonWords {

    /** Bundled first names that are abbreviations in all capitals, such as {@code MI}, unless a name is next to them. */
    private static final Set<String> ABBREVIATIONS = Set.of("ab", "ace", "asa", "mi");

    private static final Set<String> TITLES = Set.of("capt", "col", "doctor", "dr", "gen", "gov", "hon", "lt",
            "miss", "mr", "mrs", "ms", "mx", "prof", "professor", "pt", "rep", "rev", "sen", "sgt");

    /** The shortest word in all capitals that is taken as a name across a comma, as in {@code SMITH, WILL}. */
    private static final int MIN_NAME_BEFORE_COMMA = 4;

    /** Each common word, and whether a capital letter is enough to take it as a name. */
    private static final Map<String, Boolean> FIRST_NAMES = load("first-name-common-words.txt");
    private static final Map<String, Boolean> SURNAMES = load("surname-common-words.txt");

    private NameCommonWords() {
    }

    /**
     * Whether the bundled first name or surname at {@code [start, end)} is used as a name.
     * @param filterType {@link FilterType#FIRST_NAME} or {@link FilterType#SURNAME}.
     * @param text The text.
     * @param start The match's start.
     * @param end The match's end.
     */
    static boolean isName(final FilterType filterType, final String text, final int start, final int end) {
        return filterType == FilterType.SURNAME ? isSurname(text, start, end) : isName(text, start, end);
    }

    /** Whether the bundled surname at {@code [start, end)} is used as a name, by the rules for a first name. */
    static boolean isSurname(final String text, final int start, final int end) {
        return isName(SURNAMES, text, start, end);
    }

    /**
     * Whether the bundled first name at {@code [start, end)} is used as a name. One that is not a common word always
     * is. A common word is when it begins with a capital letter and:
     * <ul>
     *     <li>is usually a name when it does, such as {@code Rose}, or</li>
     *     <li>follows a title, or is alone on its line, or</li>
     *     <li>in all capitals, is next to another word in all capitals or follows a colon, or</li>
     *     <li>otherwise, does not begin a sentence, or comes before another capitalized word or a number.</li>
     * </ul>
     * @param text The text.
     * @param start The match's start.
     * @param end The match's end.
     */
    static boolean isName(final String text, final int start, final int end) {
        return isName(FIRST_NAMES, text, start, end);
    }

    private static boolean isName(final Map<String, Boolean> words, final String text, final int start, final int end) {

        final String word = text.substring(start, end);
        final String key = DictionaryFilter.matchKey(word);
        final boolean capitals = isCapitals(word);
        final boolean abbreviation = capitals && words == FIRST_NAMES && ABBREVIATIONS.contains(key);
        final Boolean capitalIsEnough = words.get(key);

        if (capitalIsEnough == null && !abbreviation) {
            return true;
        }
        if (!Character.isUpperCase(word.charAt(0))) {
            return false;
        }
        if (followsTitle(text, start)) {
            return true;
        }
        if (abbreviation) {
            final String before = wordBefore(text, start);
            final String after = wordAfter(text, end);
            return (isCapitals(before) && isListedName(before)) || (isCapitals(after) && isListedName(after));
        }
        if (capitalIsEnough || isAloneOnLine(text, start, end)) {
            return true;
        }
        if (capitals) {
            return isCapitals(wordBefore(text, start)) || isCapitals(wordAfter(text, end))
                    || isNameAcrossComma(text, start, end) || followsColon(text, start);
        }
        return !beginsSentence(text, start) || isBeforeName(text, end);

    }

    /** Whether a word has two or more letters, all of them capitals. */
    private static boolean isCapitals(final String word) {
        return word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT)) && !word.equals(word.toLowerCase(Locale.ROOT));
    }

    /** Whether a word is a bundled surname, or a bundled first name that is not a common word or an abbreviation. */
    private static boolean isListedName(final String word) {
        final String key = DictionaryFilter.matchKey(word);
        if (key.isEmpty() || ABBREVIATIONS.contains(key)) {
            return false;
        }
        try {
            return DictionaryFilter.getPredefinedDictionary(FilterType.SURNAME).lowerCaseTerms().contains(key)
                    || (!FIRST_NAMES.containsKey(key)
                    && DictionaryFilter.getPredefinedDictionary(FilterType.FIRST_NAME).lowerCaseTerms().contains(key));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Whether what comes after {@code end} makes the match a name: a capitalized word, an initial and a period, a hyphen
     * and a capital letter, a comma and a bundled name, or a number, as in a row of a table.
     */
    private static boolean isBeforeName(final String text, final int end) {

        if (end < text.length() - 1 && text.charAt(end) == '-') {
            return Character.isUpperCase(text.charAt(end + 1));
        }
        if (end < text.length() && text.charAt(end) == ',') {
            final String word = wordAfter(text, end + 1);
            return isCapitalized(word) && isListedName(word);
        }

        final int begin = skipSpace(text, end);
        if (begin > end && begin < text.length() && Character.isDigit(text.charAt(begin))) {
            return true;
        }

        final String next = wordAfter(text, end);
        if (!isCapitalized(next)) {
            return false;
        }
        if (next.length() == 1) {
            return begin + 1 < text.length() && text.charAt(begin + 1) == '.';
        }
        // In all capitals it can be an abbreviation, as in "Given ASA".
        return !isCapitals(next) || isListedName(next);

    }

    private static boolean isCapitalized(final String word) {
        return !word.isEmpty() && Character.isUpperCase(word.charAt(0));
    }

    private static boolean followsColon(final String text, final int start) {
        final int before = skipSpaceBack(text, start);
        return before > 0 && text.charAt(before - 1) == ':';
    }

    private static boolean isNameAcrossComma(final String text, final int start, final int end) {
        final int before = skipSpaceBack(text, start);
        if (before > 0 && text.charAt(before - 1) == ',') {
            final String word = wordEndingAt(text, before - 1);
            if (isCapitals(word) && word.length() >= MIN_NAME_BEFORE_COMMA) {
                return true;
            }
        }
        if (end < text.length() && text.charAt(end) == ',') {
            final String word = wordAfter(text, end + 1);
            return isCapitals(word) && word.length() >= MIN_NAME_BEFORE_COMMA;
        }
        return false;
    }

    private static boolean followsTitle(final String text, final int start) {
        int end = skipSpaceBack(text, start);
        if (end == start) {
            return false;
        }
        if (end > 0 && text.charAt(end - 1) == '.') {
            end--;
        }
        return TITLES.contains(wordEndingAt(text, end).toLowerCase(Locale.ROOT));
    }

    /** Whether the line has no letters or digits other than the match, as in a list of names or a cell. */
    private static boolean isAloneOnLine(final String text, final int start, final int end) {
        for (int i = start - 1; i >= 0 && !isLineBreak(text.charAt(i)); i--) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return false;
            }
        }
        for (int i = end; i < text.length() && !isLineBreak(text.charAt(i)); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a word is the first in a sentence: at the start of the text, or after a blank line, a list bullet, or
     * a period, question mark, or exclamation point. A line break alone does not begin one, since text wraps.
     */
    private static boolean beginsSentence(final String text, final int start) {

        int lineBreaks = 0;
        for (int i = start - 1; i >= 0; i--) {

            final char c = text.charAt(i);

            if (c == '\n') {
                if (++lineBreaks > 1) {
                    return true;
                }
            } else if (c == '.') {
                // Not after an initial or "e.g.", as in "J. Grant".
                return wordEndingAt(text, i).length() != 1;
            } else if (c == '!' || c == '?') {
                return true;
            } else if (Character.isLetterOrDigit(c) || c == ',' || c == ':' || c == ';') {
                return false;
            }
            // Anything else is whitespace, a quotation mark, a bracket, or a bullet.

        }

        return true;

    }

    /** The word after {@code end}, with only whitespace between them and no blank line. Empty if there is none. */
    private static String wordAfter(final String text, final int end) {
        final int begin = skipSpace(text, end);
        if (begin == end) {
            return "";
        }
        int finish = begin;
        while (finish < text.length() && isWordCharacter(text, finish)) {
            finish++;
        }
        return text.substring(begin, finish);
    }

    /** The word before {@code start}, with only whitespace between them and no blank line. Empty if there is none. */
    private static String wordBefore(final String text, final int start) {
        final int end = skipSpaceBack(text, start);
        return end == start ? "" : wordEndingAt(text, end);
    }

    private static String wordEndingAt(final String text, final int end) {
        int begin = end;
        while (begin > 0 && isWordCharacter(text, begin - 1)) {
            begin--;
        }
        return text.substring(begin, end);
    }

    /** The end of the whitespace at {@code from}, or {@code from} if it has a blank line. */
    private static int skipSpace(final String text, final int from) {
        int lineBreaks = 0;
        int i = from;
        while (i < text.length() && isSpace(text.charAt(i))) {
            if (text.charAt(i) == '\n' && ++lineBreaks > 1) {
                return from;
            }
            i++;
        }
        return i;
    }

    /** The start of the whitespace that ends at {@code from}, or {@code from} if it has a blank line. */
    private static int skipSpaceBack(final String text, final int from) {
        int lineBreaks = 0;
        int i = from;
        while (i > 0 && isSpace(text.charAt(i - 1))) {
            if (text.charAt(i - 1) == '\n' && ++lineBreaks > 1) {
                return from;
            }
            i--;
        }
        return i;
    }

    /** A letter, or an apostrophe between two letters, as in {@code O'Brien}. */
    private static boolean isWordCharacter(final String text, final int i) {
        final char c = text.charAt(i);
        return Character.isLetter(c) || ((c == '\'' || c == '\u2019') && i > 0 && i < text.length() - 1
                && Character.isLetter(text.charAt(i - 1)) && Character.isLetter(text.charAt(i + 1)));
    }

    /** Whitespace, including the no-break space. */
    private static boolean isSpace(final char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static boolean isLineBreak(final char c) {
        return c == '\n' || c == '\r';
    }

    private static Map<String, Boolean> load(final String fileName) {

        final Map<String, Boolean> words = new HashMap<>();

        try (InputStream inputStream = NameCommonWords.class.getClassLoader().getResourceAsStream(fileName);
             final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    final String[] parts = line.trim().split(" ");
                    words.put(DictionaryFilter.matchKey(parts[0]), parts.length > 1);
                }
            }

        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }

        return Map.copyOf(words);

    }

}
