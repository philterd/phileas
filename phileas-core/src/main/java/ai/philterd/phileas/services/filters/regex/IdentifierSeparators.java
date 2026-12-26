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
package ai.philterd.phileas.services.filters.regex;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Regular expression fragments for the separators of hyphenated U.S. and Canadian identifiers (SSN,
 * ITIN, EIN, and Canadian SIN), shared so that each filter accepts exactly the same separators.
 */
public final class IdentifierSeparators {

    // Around digits written one to a box: not touching a letter or digit, and not part of a longer run of single digits.
    private static final String NOT_IN_A_LONGER_RUN_BEFORE = "(?<!\\w)(?<!\\d\\h)";
    private static final String NOT_IN_A_LONGER_RUN_AFTER = "(?!\\h\\d)(?!\\w)";

    /**
     * The ASCII hyphen and its substitutes, for use inside a character class: the soft hyphen, the
     * U+2010 dash block (including the non-breaking hyphen), the minus sign, and the small and
     * fullwidth forms.
     */
    public static final String HYPHENS = "-\\u00AD\\u2010-\\u2015\\u2212\\uFE58\\uFE63\\uFF0D";

    /**
     * The hyphens that join digits into one longer token, for use inside a character class: the
     * ASCII hyphen, the soft hyphen, U+2010 and U+2011, the figure dash, the minus sign, and the small
     * and fullwidth hyphen-minus. An identifier may not begin or end next to one of these, as in
     * {@code 123-45-6789123-45-6789}. The en dash, em dash, horizontal bar, and small em dash are
     * left out: they are accepted between an identifier's groups, but next to one they are
     * punctuation, such as an em dash (U+2014) after an identifier in a sentence, or an en dash (U+2013)
     * joining a range of two identifiers.
     */
    public static final String JOINING_HYPHENS = "-\\u00AD\\u2010-\\u2012\\u2212\\uFE63\\uFF0D";

    /**
     * A hyphen the identifier may be wrapped across. Requiring the hyphen before the line break keeps
     * numbers on separate lines from matching. Horizontal whitespace may come before the hyphen as well
     * as after it, as in {@code 123 - 45 - 6789}, which OCR output often gives. See issue #600.
     * Whitespace is never part of a digit group, so the runs are possessive.
     */
    public static final String WRAP = "\\h*+[" + HYPHENS + "]\\h*+(?:\\R\\h*+)?+";

    /**
     * Joins an identifier's digit groups with a dot between each, as in {@code 123.45.6789}. A match
     * may not be part of a longer run of dotted numbers, such as an IP address, a version string, or
     * a larger number with dots between its thousands, so it may not follow a digit and a dot or be followed
     * by a dot and a digit. A period that ends a sentence is not part of the match. See issue #600.
     *
     * <p>Slashes are not accepted between groups: digit groups joined by slashes are dates, fractions,
     * and case or reference numbers far more often than these identifiers.</p>
     *
     * <p>Each filter matches the dotted form with its own pattern, at {@link #DOTTED_CONFIDENCE}.</p>
     */
    public static String dotted(final String... groups) {
        return "(?<!\\d\\.)" + String.join("\\.", groups) + "(?!\\.\\d)";
    }

    /**
     * The initial confidence of an identifier written with dots between its groups, as in
     * {@code 123.45.6789}. Ordinary numbers take the same shape, such as a map coordinate like
     * {@code 40.7127753} for an EIN or an amount with dots between its thousands for a SIN, so it is
     * lower than the other forms. With a contextual term nearby it is 0.75, so a strategy condition such
     * as {@code confidence >= 0.75} redacts a dotted value only when a term is near it. See issue #600.
     */
    public static final double DOTTED_CONFIDENCE = 0.70;

    /**
     * Joins an identifier's three digit groups. Both separators are the same kind: a hyphen, wrapped
     * or not, with or without whitespace around it, one horizontal space, or nothing. Allowing each to
     * be chosen on its own let a ZIP+4 such as {@code 52168-1208} match as an SSN, with nothing after
     * the first group and a hyphen after the second. See issues #460 and #600. The dotted form is
     * matched separately, with {@link #dotted}.
     */
    public static String join(final String first, final String second, final String third) {
        return first + "(?:" + WRAP + second + WRAP + "|\\h" + second + "\\h|" + second + ")" + third;
    }

    /**
     * The initial confidence of an identifier written one digit to a box. Any run of single digits
     * written this way matches, such as a row of scores in a table, so it is lower than the other
     * forms, and a strategy condition can tell the two apart.
     */
    public static final double SPACED_DIGITS_CONFIDENCE = 0.75;

    /**
     * Joins single-digit patterns with one horizontal whitespace character between each. An
     * identifier written one digit to a box, as in the SSN fields on Form 1040, is read from the form
     * with a space between every digit: {@code 5 1 2 4 8 7 3 2 9}. Each pattern matches one digit and
     * may start with a lookahead, which sees the spaces too. A match may not be part of a longer run
     * of digits written this way, and may not touch a letter or digit. See issue #544.
     */
    public static String spacedDigits(final String... digits) {
        return NOT_IN_A_LONGER_RUN_BEFORE + String.join("\\h", digits) + NOT_IN_A_LONGER_RUN_AFTER;
    }

    // Between two groups of boxes, such as the 3, 2, and 4 boxes of an SSN field: the one space between any two
    // boxes, a wider gap of two or three, or a printed hyphen or substitute, such as the en dash on Form W-7, with
    // or without a space on each side.
    private static final String GROUP_GAP = "(?:\\h{1,3}|\\h?[" + HYPHENS + "]\\h?)";

    /**
     * Joins groups of single-digit patterns as {@link #spacedDigits} does, allowing a wider gap or a hyphen between
     * groups, as a form prints its groups of boxes: {@code 5 1 2  4 8  7 3 2 9} or {@code 5 1 2 - 4 8 - 7 3 2 9}.
     * Any of {@link #HYPHENS} counts as the hyphen. See issue #687.
     * Within a group the digits have one space between each, and every gap between groups is the same. See issue #544.
     */
    public static String spacedDigitGroups(final String[]... groups) {
        final StringBuilder pattern = new StringBuilder(NOT_IN_A_LONGER_RUN_BEFORE);
        for (int i = 0; i < groups.length; i++) {
            // A form prints every gap alike, so each gap after the first must be the same as the first.
            if (i == 1) {
                pattern.append("(?<groupGap>").append(GROUP_GAP).append(')');
            } else if (i > 1) {
                pattern.append("\\k<groupGap>");
            }
            pattern.append(String.join("\\h", groups[i]));
        }
        return pattern.append(NOT_IN_A_LONGER_RUN_AFTER).toString();
    }

    /**
     * The initial confidence of an SSN or ITIN in a run of them written one digit to a box, as matched by
     * {@link #SPACED_RUN}. It is lower than {@link #SPACED_DIGITS_CONFIDENCE} because nearly any row of 18, 27, or 36
     * single digits divides into valid values, so a strategy condition can leave these out. See issue #678.
     */
    public static final double SPACED_RUN_CONFIDENCE = 0.70;

    // Nine digits with one space between each: an ITIN, or an SSN with its area, group, and serial checks.
    private static final String SPACED_SSN_OR_ITIN = "(?:9|(?!0\\h0\\h0|6\\h6\\h6)[0-8](?=\\h\\d\\h\\d\\h(?!0\\h0)\\d\\h\\d\\h(?!0\\h0\\h0\\h0)))"
            + "(?:\\h\\d){8}";

    /**
     * Two to four SSNs or ITINs side by side, one digit to a box, with one space between every digit, as the text of the
     * dependents table on Form 1040 reads: {@code 5 1 2 4 8 7 3 2 9 2 1 7 4 5 6 8 0 3}. The whole run must divide into
     * valid values and may not be part of a longer run. A run can hold both SSNs and ITINs, so each filter takes its own
     * values from it with {@link #spacedRunParts}. See issue #678.
     */
    public static final Pattern SPACED_RUN = Pattern.compile(NOT_IN_A_LONGER_RUN_BEFORE + SPACED_SSN_OR_ITIN
            + "(?:\\h" + SPACED_SSN_OR_ITIN + "){1,3}" + NOT_IN_A_LONGER_RUN_AFTER);

    /**
     * The values of one kind in a match of {@link #SPACED_RUN}, as {@code {start, end}} pairs in order.
     * @param itins {@code true} for the ITINs, which begin with 9, or {@code false} for the SSNs.
     */
    static List<int[]> spacedRunParts(final String input, final int start, final int end, final boolean itins) {
        final List<int[]> parts = new ArrayList<>();
        // Nine digits and the eight spaces between them, then the space before the next value.
        for (int position = start; position < end; position += 18) {
            if ((input.charAt(position) == '9') == itins) {
                parts.add(new int[]{position, position + 17});
            }
        }
        return parts;
    }

    private IdentifierSeparators() {
        // Constants only.
    }

}
