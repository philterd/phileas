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
import java.util.regex.Pattern;

public class MacAddressFilter extends RegexFilter {

    // The Cisco and unseparated forms also match version numbers, years, hashes, and IDs, so they need
    // a contextual term near the match.
    private final FilterPattern cisco;
    private final FilterPattern unseparated;

    public MacAddressFilter(FilterConfiguration filterConfiguration) {
        super(FilterType.MAC_ADDRESS, filterConfiguration);

        // Six groups of two, or eight for an EUI-64 identifier, separated by ":" or "-". The lookarounds
        // keep a match from starting or ending inside a longer run of groups, so none of it is left.
        final Pattern macAddressPattern = Pattern.compile("(?<![0-9A-Fa-f][:-])\\b([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})"
                + "(?:(?:[:-][0-9A-Fa-f]{2}){2})?\\b(?![:-][0-9A-Fa-f])");
        final FilterPattern macAddress1 = new FilterPattern.FilterPatternBuilder(macAddressPattern, 0.90).build();

        // Cisco's form: three groups of four, separated by ".".
        final Pattern ciscoPattern = Pattern.compile("(?<![0-9A-Za-z])(?<![0-9A-Za-z]\\.)"
                + "[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}\\.[0-9A-Fa-f]{4}(?![0-9A-Za-z])(?!\\.[0-9A-Za-z])");
        cisco = new FilterPattern.FilterPatternBuilder(ciscoPattern, 0.90).build();

        // Twelve digits with no separators.
        final Pattern unseparatedPattern = Pattern.compile("(?<![0-9A-Za-z#])[0-9A-Fa-f]{12}(?![0-9A-Za-z])");
        unseparated = new FilterPattern.FilterPatternBuilder(unseparatedPattern, 0.90).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("mac");
        this.contextualTerms.add("network");

        this.analyzer = new Analyzer(contextualTerms, macAddress1, cisco, unseparated);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        return new Filtered(context, spans);

    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {
        return (filterPattern != cisco && filterPattern != unseparated)
                || hasContextualTerm(contextualTerms, input, characterStart, characterEnd);
    }

}
