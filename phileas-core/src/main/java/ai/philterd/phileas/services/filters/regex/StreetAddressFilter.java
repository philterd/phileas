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
import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.filters.ClassCueWords;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.classes.AddressClassifier;
import ai.philterd.phileas.services.classes.SurroundingText;
import ai.philterd.phileas.services.context.ContextService;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class StreetAddressFilter extends RegexFilter {

    // Directionals, longest forms first so a full word wins over its abbreviation.
    private static final String DIRECTIONAL =
            "(?:Northeast|Northwest|Southeast|Southwest|North|South|East|West|NE|NW|SE|SW|N|S|E|W)";

    // Street types, each long form before its abbreviation so the whole word is preferred.
    private static final String STREET_TYPE =
            "(?:Street|St|Avenue|Ave|Boulevard|Blvd|Drive|Dr|Road|Rd|Lane|Ln|Way|Court|Ct|Place|Pl|Circle|Cir" +
            "|Highway|Hwy|Parkway|Pkwy|Square|Sq|Trail|Trl|Terrace|Ter|Turnpike|Tpke|Expressway|Expy|Freeway|Fwy" +
            "|Crossing|Xing|Crescent|Cres|Plaza|Plz|Landing|Lndg|Gardens|Garden|Gdns|Commons|Manor|Mnr|Ridge|Rdg" +
            "|Point|Pt|Grove|Grv|Alley|Aly|Cove|Cv|Bend|Bnd|Loop|Pike|Path|Mews|Row|Run|Walk|Close)";

    // The street types that are abbreviations, so a period after one is part of the word.
    private static final String ABBREVIATED_STREET_TYPE =
            "(?:St|Ave|Blvd|Dr|Rd|Ln|Ct|Pl|Cir|Hwy|Pkwy|Sq|Trl|Ter|Tpke|Expy|Fwy|Xing|Cres|Plz|Lndg|Gdns|Mnr|Rdg" +
            "|Pt|Grv|Aly|Cv|Bnd)";

    // Unit / secondary-address designators and the unit number after them. The address pattern is
    // case-insensitive, so [A-Z] matches lowercase letters too.
    private static final String UNIT_WORD = "(?:Apt|Apartment|Suite|Ste|Unit|Bldg|Building|Floor|Fl|Room|Rm)";
    private static final String UNIT_NUMBER = "\\.?[ \\t]*#?[ \\t]*[A-Z0-9-]+";

    // A unit on the street's line, as in "123 Main St, Apt 4B".
    private static final String SAME_LINE_UNIT =
            "[, \\t]+(?:" + UNIT_WORD + "|#)" + UNIT_NUMBER;

    // A unit alone on the next line, ignoring spaces and tabs around it. "Apt 4B" below the street is
    // folded in, "Room 5 is booked" is not. The designator must be a whole word, so "Steve" is not
    // "Ste" "ve".
    private static final String NEXT_LINE_UNIT =
            "[, \\t]*(?:\\r\\n|[\\r\\n])[ \\t]*(?:" + UNIT_WORD + "(?![A-Z])|#)" + UNIT_NUMBER +
            "(?=[ \\t]*(?:[\\r\\n]|\\z))";

    // A unit folded into the span when present.
    private static final String UNIT =
            "(?:" + SAME_LINE_UNIT + "|" + NEXT_LINE_UNIT + ")?";

    // A unit number with a digit in it, so a sentence that starts with a unit word, as in "Unit tests pass" or "Room for
    // all", is not taken for a unit.
    private static final String UNIT_NUMBER_WITH_DIGIT = "\\.?[ \\t]*#?[ \\t]*[A-Z]*\\d[A-Z0-9-]*\\b";

    // The period after the street type. After an abbreviation, as in "Oak Ave.", the period is part of the word and is
    // taken. After a full word, as in "Main Street.", it ends the sentence and is left out, unless a unit follows it,
    // on the same line, as in "Main Street. Apt 4B", or alone on the next line. See issue #658.
    private static final String STREET_TYPE_PERIOD =
            "(?:(?<=\\b" + ABBREVIATED_STREET_TYPE + ")\\.|\\.(?=[ \\t]+" + UNIT_WORD + "(?![A-Z])" + UNIT_NUMBER_WITH_DIGIT +
            "|[ \\t]*#[ \\t]*\\d|" + NEXT_LINE_UNIT + "))?";

    // A street address: a house number (optionally a range and/or a trailing letter), an optional
    // leading directional, one to five name words (ordinals, saint/abbreviated names, etc.), a
    // street type, an optional trailing directional, and an optional unit. The parts are joined by
    // spaces and tabs only, so a match does not run from one line into the next (a ZIP code at the
    // end of a line and "Dear Dr." on the next are not an address). Only a unit alone on the next
    // line is taken past the street's line.
    private static final Pattern ADDRESS = Pattern.compile(
            "\\b\\d{1,6}(?:-\\d{1,6})?[A-Za-z]?[ \\t]+" +
            "(?:" + DIRECTIONAL + "[ \\t]+)?" +
            "(?:[A-Za-z0-9'.-]+[ \\t]+){1,5}" +
            STREET_TYPE + "\\b" + STREET_TYPE_PERIOD +
            "(?:[ \\t]+" + DIRECTIONAL + "\\b)?" +
            UNIT,
            Pattern.CASE_INSENSITIVE);

    // A PO box, e.g. "PO Box 1234", "P.O. Box 56", "Post Office Box 789", on one line.
    private static final Pattern PO_BOX = Pattern.compile(
            "\\b(?:P\\.?[ \\t]?O\\.?[ \\t]?Box|Post[ \\t]+Office[ \\t]+Box)[ \\t]+\\d+\\b",
            Pattern.CASE_INSENSITIVE);

    /** The patterns that find street addresses, in the order they are tried. */
    static final List<Pattern> PATTERNS = List.of(ADDRESS, PO_BOX);

    private final AddressClassifier addressClassifier;

    public StreetAddressFilter(FilterConfiguration filterConfiguration) {
        this(filterConfiguration, null);
    }

    /**
     * Creates a street address filter.
     * @param filterConfiguration The filter's configuration.
     * @param classCues The policy's cue words for residential and organizational addresses, or {@code null} for the
     *                  defaults.
     */
    public StreetAddressFilter(FilterConfiguration filterConfiguration, Map<String, ClassCueWords> classCues) {
        this(filterConfiguration, classCues, null);
    }

    /**
     * Creates a street address filter.
     * @param filterConfiguration The filter's configuration.
     * @param classCues The policy's cue words for residential and organizational addresses, or {@code null} for the
     *                  defaults. Used only when {@code addressClassifier} is {@code null}.
     * @param addressClassifier Decides the class of an address, shared with the ZIP code filter, or {@code null} to
     *                          decide it from {@code classCues}.
     */
    public StreetAddressFilter(FilterConfiguration filterConfiguration, Map<String, ClassCueWords> classCues,
                               AddressClassifier addressClassifier) {
        super(FilterType.STREET_ADDRESS, filterConfiguration);

        this.addressClassifier = addressClassifier == null ? new AddressClassifier(classCues, windowSize)
                : addressClassifier;

        final FilterPattern addressFilterPattern = new FilterPattern.FilterPatternBuilder(ADDRESS, 0.85).build();
        final FilterPattern poBoxFilterPattern = new FilterPattern.FilterPatternBuilder(PO_BOX, 0.85).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("address");
        this.contextualTerms.add("location");

        this.analyzer = new Analyzer(contextualTerms, addressFilterPattern, poBoxFilterPattern);

    }

    @Override
    protected SpanClassifier spanClassifier(final String input) {
        // In a PDF, the line's column, so cue words on the lines around an address count.
        final SurroundingText around = SurroundingText.of(input);
        final String text = around.text();
        final int offset = around.offset();
        return new SpanClassifier() {

            @Override
            public Set<String> classify(final int start, final int end) {
                return Set.of(addressClassifier.classifyStreetAddress(text, start + offset, end + offset));
            }

            @Override
            public Decided decide(final int start, final int end) {
                final ClassDecision decision = addressClassifier.decideStreetAddress(text, start + offset,
                        end + offset);
                return decision == null ? new Decided(classify(start, end), null)
                        : new Decided(Set.of(decision.className()), decision);
            }

        };
    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        return new Filtered(context, spans);

    }

}
