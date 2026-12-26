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

import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.services.classes.TextAbove;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An SSN or ITIN that OCR read with a space in only some of the gaps between its digits, such as {@code 51248732 9},
 * because the form has one digit to a box. The {@code ssn} and {@code itin} filters look for it only when a policy sets
 * {@code config.ocr.textSource} to {@code ocr}. Unrelated numbers side by side, such as a form number, a line number,
 * and an amount, take the same shape, so the number needs a label. See issue #679.
 */
final class UnevenDigits {

    /**
     * Below {@link IdentifierSeparators#SPACED_DIGITS_CONFIDENCE} and {@link IdentifierSeparators#SPACED_RUN_CONFIDENCE},
     * with or without a contextual term near those. This form is not raised for a term, since it always has a label.
     */
    static final double CONFIDENCE = 0.65;

    /** The most characters between a label and the number after it on its line. */
    private static final int LABEL_REACH = 60;

    // Longer than any label, to find one that ends within reach.
    private static final int LONGEST_LABEL = 40;

    // Nine digits with a space or nothing in each gap, not in a longer run of digits, and not touching a letter or what
    // joins or marks another kind of number. The checks look past the spaces.
    private static final String BEFORE = "(?<![\\w.,/$-])(?<!\\d\\h)";
    private static final String AFTER = "(?!\\h?\\d)(?![\\w.,/$-])";
    private static final String DIGITS_AFTER_AREA = "(?:\\h?\\d){4}";

    @SuppressWarnings("java:S5843") // One pattern, so the area, group, and serial checks stay with the digits they check.
    private static final Pattern SSN = Pattern.compile(BEFORE + "(?!0\\h?0\\h?0|6\\h?6\\h?6|9)\\d\\h?\\d\\h?\\d"
            + "(?!\\h?0\\h?0)(?:\\h?\\d){2}(?!\\h?0\\h?0\\h?0\\h?0)" + DIGITS_AFTER_AREA + AFTER);

    private static final Pattern ITIN = Pattern.compile(BEFORE + "9(?:\\h?\\d){8}" + AFTER);

    // "Social security" alone is not a label for a number: "social security benefits" and "wages" are on the same forms.
    static final Pattern LABEL = Pattern.compile("social\\h+security\\h+(?:number|no\\b|#)|\\bssn\\b|\\bitin\\b"
            + "|\\bss\\h?#|\\bss\\h+no\\b|\\bsoc\\b\\.?\\h*sec\\b\\.?\\h*(?:number|no\\b|#)", Pattern.CASE_INSENSITIVE);

    static FilterPattern ssn() {
        return pattern(SSN);
    }

    static FilterPattern itin() {
        return pattern(ITIN);
    }

    private static FilterPattern pattern(final Pattern pattern) {
        return new FilterPattern.FilterPatternBuilder(pattern, CONFIDENCE).withContextualTerms(false).build();
    }

    /**
     * Whether a number has a label: just before it on its line, or, in text with positions, on a line above and directly
     * over it.
     */
    static boolean hasLabel(final String input, final int start, final int end) {
        return followsLabel(input, start) || TextAbove.isDirectlyOver(input, start, end, LABEL);
    }

    private static boolean followsLabel(final String input, final int start) {

        int from = start;
        while (from > 0 && start - from < LABEL_REACH + LONGEST_LABEL && !isLineBreak(input.charAt(from - 1))) {
            from--;
        }

        // Transparent, so a word cut where the search starts is not taken for a whole one.
        final Matcher matcher = LABEL.matcher(input).region(from, start).useTransparentBounds(true);
        while (matcher.find()) {
            if (start - matcher.end() <= LABEL_REACH) {
                return true;
            }
        }
        return false;

    }

    private static boolean isLineBreak(final char c) {
        return c == '\n' || c == '\r' || c == '\u000B' || c == '\f' || c == '\u0085' || c == '\u2028' || c == '\u2029';
    }

    private UnevenDigits() {
        // Static methods only.
    }

}
