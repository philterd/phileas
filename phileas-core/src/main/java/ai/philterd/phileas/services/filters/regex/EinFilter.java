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
 * third and fifth digits), so the spaced form {@code NN NNNNNNN} and a bare nine-digit run are
 * detected only when a cue word such as "EIN" or "Tax ID" is near: without one they are ambiguous
 * with an SSN and other identifiers (issue #674).</p>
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
     * The cue words that make a spaced or unseparated number an EIN, the same list as phileas-python
     * and phileas-dotnet (issue #674). A cue counts within the filter's window of words on either
     * side of the number, as a contextual term does.
     */
    private static final Set<String> CUE_TERMS = Set.of(
            "ein", "fein", "employer identification number", "tax id", "tin");

    private final boolean onlyValidPrefixes;

    // The spaced and unseparated pattern, whose matches need a cue word near them.
    private FilterPattern cuedPattern;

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

        // NN NNNNNNN with one space, or nine digits with no separator. Neither form says it is an EIN
        // on its own, so a match is kept only with a cue word near it (see accepts). The same
        // longer-token boundaries as the hyphenated form apply.
        final Pattern cued = Pattern.compile("(?<![\\w" + joining + "])(?:\\d{2} \\d{7}|\\d{9})(?![\\w" + joining + "])");
        this.cuedPattern = new FilterPattern.FilterPatternBuilder(cued, 0.90).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("ein");
        this.contextualTerms.add("tin");
        this.contextualTerms.add("fein");
        this.contextualTerms.add("employer");
        this.contextualTerms.add("tax");

        this.analyzer = new Analyzer(contextualTerms, ein1, ein2, cuedPattern);

    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {
        // A spaced or unseparated number is an EIN only when a cue word is near it, so a bare
        // nine-digit number with an SSN cue, or with no cue at all, is left to the SSN filter.
        return filterPattern != cuedPattern
                || hasContextualTerm(CUE_TERMS, input, characterStart, characterEnd);
    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        if(onlyValidPrefixes) {
            // Keep only EINs whose two-digit prefix is one the IRS issues. The prefix is always the
            // first two characters, whatever the hyphen or line break that follows it.
            spans.removeIf(span -> !VALID_PREFIXES.contains(span.getText().substring(0, 2)));
        }

        return new Filtered(context, spans);

    }

}
