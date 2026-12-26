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

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.Cue;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A filter whose values have no fixed format, so a value counts only when a cue word comes within
 * {@code windowSize} tokens before it. The policy can replace the default value pattern and add to or
 * replace the default cue words. Where values of two such filters overlap, the one whose cue word is nearer
 * the value is kept.
 */
public abstract class CueWordFilter extends RegexFilter {

    /**
     * The filter types a value found by a cue word gives way to where one covers the whole value: each of these
     * is validated by its format or check digit, so it is the better reading of the text. One inside the value
     * does not outrank it, so the value is redacted whole rather than leaving part of it in the text.
     */
    public static final Set<FilterType> YIELDS_TO = EnumSet.of(FilterType.MBI, FilterType.SSN, FilterType.NPI,
            FilterType.PHONE_NUMBER, FilterType.DATE);

    // What joins two values of a list: spaces, a comma or semicolon, "and", "or", or "&", with any spaces. The second
    // run of spaces may only follow the comma or semicolon, so no run of spaces can be split between two quantifiers
    // and a long gap that is not a separator fails in linear time.
    private static final Pattern LIST_SEPARATOR = Pattern.compile("\\s*(?:[,;]\\s*)?(?:(?:and|or)\\s+|&\\s*)?", Pattern.CASE_INSENSITIVE);

    protected final CueWords cueWords;

    protected CueWordFilter(final FilterType filterType, final FilterConfiguration filterConfiguration,
                            final Collection<String> defaultCueWords, final Collection<String> cueWords,
                            final boolean useDefaultCueWords) {
        super(filterType, filterConfiguration);

        if(!useDefaultCueWords && (cueWords == null || cueWords.isEmpty())) {
            throw new IllegalArgumentException("The " + filterType.getType() + " filter sets defaultCueWords "
                    + "to false with no cueWords, so no value could follow a cue word.");
        }

        this.cueWords = new CueWords(defaultCueWords, cueWords, useDefaultCueWords);

    }

    /**
     * The filter patterns for the value: the policy's patterns, which replace the default, or the default.
     */
    protected static List<FilterPattern> valuePatterns(final String defaultPattern, final List<String> patterns) {

        final List<String> regexes = patterns == null || patterns.isEmpty() ? List.of(defaultPattern) : patterns;
        final List<FilterPattern> filterPatterns = new ArrayList<>();

        for(final String regex : regexes) {
            filterPatterns.add(new FilterPattern.FilterPatternBuilder(Pattern.compile(regex), 0.90).build());
        }

        return filterPatterns;

    }

    /**
     * Whether a cue word comes within windowSize tokens before the value, in a PDF also on the lines before it on its
     * page.
     */
    protected boolean followsCueWord(final String input, final int characterStart) {
        return cueWords.nearestInPage(input, characterStart, windowSize) != null;
    }

    /**
     * Marks a span as found by a cue word: it gives way to a validated identifier that covers it whole, and to an
     * overlapping value of another cue word filter whose cue word is nearer.
     */
    protected void foundByCueWord(final String input, final Span span) {
        span.setYieldsTo(YIELDS_TO);
        span.setCue(cueWords.nearestInPage(input, span.getCharacterStart(), windowSize));
    }

    /**
     * Resolves the spans this filter found: drops overlapping spans, then applies
     * {@link #sameShapeInListsAfterEachCue(String, List)}, which relies on the spans having no overlaps and being in
     * order.
     * @param input The text the spans were found in.
     * @param spans The filter's spans.
     * @return The spans to keep, in order of their start.
     */
    protected static List<Span> resolveSpans(final String input, final List<Span> spans) {
        return sameShapeInListsAfterEachCue(input, Span.dropOverlappingSpans(spans));
    }

    /**
     * Drops, after each cue word, a value in a list with the kept value before it when the two differ in shape. A cue word
     * names one kind of value, so a list of them after it, as in {@code MRN 00482913, 00482914}, shares a shape,
     * while a value in another shape joined to the list only by spaces, {@code and}, {@code or}, {@code &}, a comma, or a semicolon, as
     * {@code AB-1234} in {@code MRN MR4471902 and AB-1234}, is a different kind of value the cue word does not name.
     * A value after other words, such as a label of its own as in {@code Member ID ABC12345, MRN 123456}, is kept
     * whatever its shape, since the label may name a value no filter in the policy detects. Spans not found by a cue
     * word are kept. See issue #657.
     * @param input The text the spans were found in.
     * @param spans The filter's spans, with no overlaps and in order of their start, as
     *              {@link Span#dropOverlappingSpans(List)} returns them.
     * @return The spans to keep, in their order.
     */
    private static List<Span> sameShapeInListsAfterEachCue(final String input, final List<Span> spans) {

        final Map<Cue, Span> previousByCue = new HashMap<>();
        final List<Span> kept = new ArrayList<>(spans.size());

        for(final Span span : spans) {
            if(span.getCue() != null) {
                // A dropped value is not part of the list, so the next value is compared with the last one kept.
                final Span previous = previousByCue.get(span.getCue());
                if(previous != null
                        && LIST_SEPARATOR.matcher(input.substring(previous.getCharacterEnd(), span.getCharacterStart())).matches()
                        && !shape(previous.getText()).equals(shape(span.getText()))) {
                    continue;
                }
                previousByCue.put(span.getCue(), span);
            }
            kept.add(span);
        }

        return kept;

    }

    /**
     * A value's shape: its runs of letters as {@code A}, its runs of digits as {@code 9}, and every other character as
     * itself, so {@code MR4471902} is {@code A9} and {@code AB-1234} is {@code A-9}. The length of a run is not part of
     * the shape, so values of one kind that differ in length, such as {@code 482913} and {@code 1048291}, share it.
     */
    private static String shape(final String value) {

        final StringBuilder shape = new StringBuilder(value.length());
        value.codePoints().forEach(c -> {
            final char kind = Character.isLetter(c) ? 'A' : Character.isDigit(c) ? '9' : 0;
            if(kind == 0) {
                shape.appendCodePoint(c);
            } else if(shape.isEmpty() || shape.charAt(shape.length() - 1) != kind) {
                shape.append(kind);
            }
        });
        return shape.toString();

    }

}
