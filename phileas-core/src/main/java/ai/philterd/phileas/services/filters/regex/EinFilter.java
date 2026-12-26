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
package ai.philterd.phileas.services.filters.regex;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.Cue;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Detects U.S. Employer Identification Numbers (EIN), the federal tax ID with canonical form
 * {@code NN-NNNNNNN} (two digits, hyphen, seven digits).
 *
 * <p>This is the only filter that detects the {@code NN-NNNNNNN} form. The hyphen may be any hyphen
 * substitute the SSN filter accepts, with whitespace around it, or a dot, and the EIN may be wrapped
 * across a line break after a hyphen (see {@link IdentifierSeparators}). The separator after the
 * second digit is what distinguishes an EIN from an SSN (whose canonical form hyphenates after the
 * third and fifth digits).</p>
 *
 * <p>A space in place of the hyphen, or no separator, is accepted only after one of {@link #CUE_WORDS},
 * because nine digits on their own are ambiguous with SSN and other identifiers. With no separator, a
 * nearer cue word for another nine-digit identifier, such as {@code SSN}, rules the EIN out. See issue #674.</p>
 */
public class EinFilter extends RegexFilter {

    /**
     * The two-digit prefixes the IRS currently issues (the campus/online assignment prefixes).
     * Source: IRS "How EINs are Assigned and Valid EIN Prefixes".
     */
    private static final Set<String> VALID_PREFIXES = Set.of(
            "01", "02", "03", "04", "05", "06",
            "10", "11", "12", "13", "14", "15", "16",
            "20", "21", "22", "23", "24", "25", "26", "27",
            "30", "31", "32", "33", "34", "35", "36", "37", "38", "39",
            "40", "41", "42", "43", "44", "45", "46", "47", "48",
            "50", "51", "52", "53", "54", "55", "56", "57", "58", "59",
            "60", "61", "62", "63", "64", "65", "66", "67", "68",
            "71", "72", "73", "74", "75", "76", "77",
            "80", "81", "82", "83", "84", "85", "86", "87", "88",
            "90", "91", "92", "93", "94", "95", "98", "99");

    /**
     * The cue words, one of which must come before an EIN written with a space or no separator. Each matches
     * the start of a longer label too, such as {@code Employer Identification Number} or {@code Tax ID No.}
     * Keep the list the same in phileas-python and phileas-dotnet as they add these forms.
     */
    private static final List<String> CUE_WORDS = List.of("ein", "fein", "tin", "employer identification",
            "employer id", "tax identification", "tax id", "taxid", "tax-id", "taxpayer identification", "taxpayer id");

    // Labels of the other nine-digit identifiers. One nearer an unseparated number than the EIN's cue word names it.
    private static final List<String> OTHER_CUE_WORDS = List.of("ssn", "social security", "ssid", "itin", "sin",
            "social insurance", "routing", "passport");

    // Below the ITIN filter's confidence when a term such as "TIN" is near for both, so an unseparated number
    // beginning with 9, as every ITIN does, stays an ITIN when both filters are on.
    private static final double UNSEPARATED_NINE_CONFIDENCE = 0.85;

    private final CueWords cueWords = new CueWords(CUE_WORDS, null, true);
    private final CueWords otherCueWords = new CueWords(OTHER_CUE_WORDS, null, true);

    private final FilterPattern spaced;
    private final FilterPattern unseparated;
    private final FilterPattern unseparatedNine;

    private final boolean onlyValidPrefixes;

    public EinFilter(final FilterConfiguration filterConfiguration) {
        this(filterConfiguration, false);
    }

    public EinFilter(final FilterConfiguration filterConfiguration, final boolean onlyValidPrefixes) {
        super(FilterType.EIN, filterConfiguration);

        this.onlyValidPrefixes = onlyValidPrefixes;

        // NN-NNNNNNN, with the hyphen required. It may be a hyphen substitute, with whitespace around
        // it, and the EIN may be wrapped across a line break after it. A dot may take the hyphen's
        // place, as in NN.NNNNNNN (issue #600), matched by its own pattern below. A joining hyphen counts as part of a longer token, so
        // a match may not begin or end next to one: without that, "45-6789123" out of
        // "123-45-6789123-45-6789" was an EIN.
        final String joining = IdentifierSeparators.JOINING_HYPHENS;
        final Pattern einPattern = Pattern.compile("(?<![\\w" + joining + "])\\d{2}" + IdentifierSeparators.WRAP
                + "\\d{7}(?![\\w" + joining + "])");
        final FilterPattern ein1 = new FilterPattern.FilterPatternBuilder(einPattern, 0.90).build();

        // A dot in place of the hyphen, at a lower confidence: a decimal such as the map coordinate 40.7127753
        // has the same shape.
        final Pattern dottedPattern = Pattern.compile("(?<![\\w" + joining + "])" + IdentifierSeparators.dotted("\\d{2}", "\\d{7}")
                + "(?![\\w" + joining + "])");
        final FilterPattern ein2 = new FilterPattern.FilterPatternBuilder(dottedPattern, IdentifierSeparators.DOTTED_CONFIDENCE).build();

        // A space or nothing in place of the hyphen, accepted only after a cue word. Not part of a decimal or
        // dotted number.
        final String before = "(?<![\\w" + joining + "])(?<!\\d\\.)";
        final String after = "(?![\\w" + joining + "])(?!\\.\\d)";
        this.spaced = new FilterPattern.FilterPatternBuilder(
                Pattern.compile(before + "\\d{2}\\h\\d{7}" + after), 0.90).build();
        this.unseparated = new FilterPattern.FilterPatternBuilder(
                Pattern.compile(before + "[0-8]\\d{8}" + after), 0.90).build();
        this.unseparatedNine = new FilterPattern.FilterPatternBuilder(
                Pattern.compile(before + "9\\d{8}" + after), UNSEPARATED_NINE_CONFIDENCE).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("ein");
        this.contextualTerms.add("tin");
        this.contextualTerms.add("fein");
        this.contextualTerms.add("employer");
        this.contextualTerms.add("tax");
        this.contextualTerms.add("taxpayer");
        this.contextualTerms.add("taxid");
        this.contextualTerms.add("tax-id");

        this.analyzer = new Analyzer(contextualTerms, ein1, ein2, spaced, unseparated, unseparatedNine);

    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {

        final boolean noSeparator = filterPattern == unseparated || filterPattern == unseparatedNine;

        if(filterPattern != spaced && !noSeparator) {
            return true;
        }

        final Cue cue = cueWords.nearest(input, characterStart, windowSize);

        if(cue == null || !noSeparator) {
            return cue != null;
        }

        final Cue other = otherCueWords.nearest(input, characterStart, windowSize);

        return other == null || cue.isNearerThan(other);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        if(onlyValidPrefixes) {
            // Keep only EINs whose two-digit prefix is one the IRS issues. The prefix is always the
            // first two characters, whatever separator, if any, follows it.
            spans.removeIf(span -> !VALID_PREFIXES.contains(span.getText().substring(0, 2)));
        }

        return new Filtered(context, spans);

    }

}
