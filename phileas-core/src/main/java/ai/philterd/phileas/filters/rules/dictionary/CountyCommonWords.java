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

import java.util.Set;
import java.util.regex.Pattern;

/**
 * County names in the bundled list that are also common English words, such as {@code Cook}, {@code Day}, and
 * {@code Lake}, and the check for whether one is used as a county. See issue #586.
 */
final class CountyCommonWords {

    private static final Set<String> WORDS = CityCommonWords.load("county-common-words.txt");

    // How far from a match to look, so that a long list or run of spaces costs no more than a short one.
    private static final int REACH = 200;

    private static final String NAME = "\\p{Lu}[\\p{L}.']*+(?: \\p{Lu}[\\p{L}.']*+){0,3}";
    private static final String SEPARATOR = "\\s*+(?:,?\\s*+(?<=[\\s,])(?:and|or|&)\\s|,)\\s*+";

    // "Cook County", "Union Parish", and "Cook, Lake, and Will counties".
    private static final Pattern BEFORE_COUNTY = Pattern.compile(
            "(?:" + SEPARATOR + NAME + "){0,12}\\s++(?i:county|counties|parish|parishes)\\b", Pattern.UNICODE_CHARACTER_CLASS);

    // "Cook Co., Illinois". Without a state, "Co." is more often a company.
    private static final Pattern BEFORE_CO = Pattern.compile("\\s++co\\b\\.?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    // "County of Cook", and "Counties of Cook and Lake".
    private static final Pattern AFTER_COUNTY_OF = Pattern.compile("\\b(?i:county|counties|parish|parishes)\\s++[Oo][Ff]\\s++"
            + "(?:" + NAME + SEPARATOR + "){0,12}[(\"']?$", Pattern.UNICODE_CHARACTER_CLASS);

    // "County: Cook", and "County Name: Cook".
    private static final Pattern AFTER_LABEL = Pattern.compile(
            "\\b(?:county|counties|parish|parishes)(?:\\s++name)?\\s*+[:=]\\s*+[(\"']?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    private CountyCommonWords() {
    }

    /** Whether a county name, in any case, is also a common word. */
    static boolean isCommonWord(final String county) {
        return WORDS.contains(DictionaryFilter.matchKey(county));
    }

    /**
     * Whether the text at {@code [start, end)} is in a location context.
     * @param text The text.
     * @param start The match's start.
     * @param end The match's end.
     * @return {@code true} if the match begins with a capital letter and is in a city's location context (see
     * {@link CityCommonWords#inLocationContext(String, int, int)}), is named as a county, or is alone on its line or in its
     * table cell.
     */
    static boolean inLocationContext(final String text, final int start, final int end) {

        if (start >= end || !Character.isUpperCase(text.charAt(start))) {
            return false;
        }

        return CityCommonWords.inLocationContext(text, start, end)
                || isNamedAsCounty(text, start, end)
                || isAloneInCell(text, start, end);

    }

    /** Whether the text is the only word on its line, or between tabs or vertical bars. */
    private static boolean isAloneInCell(final String text, final int start, final int end) {
        for (int i = start - 1; i >= 0 && !isCellBreak(text.charAt(i)); i--) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return false;
            }
        }
        for (int i = end; i < text.length() && !isCellBreak(text.charAt(i)); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isCellBreak(final char c) {
        return c == '\t' || c == '|' || NameCommonWords.isLineBreak(c);
    }

    private static boolean isNamedAsCounty(final String text, final int start, final int end) {

        final String after = text.substring(end, Math.min(text.length(), end + REACH));

        if (BEFORE_COUNTY.matcher(after).lookingAt()) {
            return true;
        }

        final var company = BEFORE_CO.matcher(after);
        if (company.lookingAt() && CityCommonWords.followedByState(text, end + company.end())) {
            return true;
        }

        final String before = text.substring(Math.max(0, start - REACH), start);
        return AFTER_COUNTY_OF.matcher(before).find() || AFTER_LABEL.matcher(before).find();

    }

}
