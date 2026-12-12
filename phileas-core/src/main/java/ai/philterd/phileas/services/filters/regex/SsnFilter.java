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

public class SsnFilter extends RegexFilter {

    public SsnFilter(FilterConfiguration filterConfiguration) {
        super(FilterType.SSN, filterConfiguration);

        // Between the groups of an SSN: both a hyphen or hyphen substitute, wrapped or not, both one
        // horizontal space, or both nothing.
        final String area = "(?!000|666)[0-8]\\d{2}";
        final String group = "(?!00)\\d{2}";
        final String serial = "(?!0000)\\d{4}";
        final String ssn = IdentifierSeparators.join(area, group, serial);

        // A match may not begin or end partway through a longer run of digits: that is what let a
        // fragment straddling two unseparated SSNs match while neither SSN did. Repeating the SSN
        // between the boundaries keeps SSNs written with nothing between them redacted, as a single
        // span covering the run, while a run that does not divide evenly into SSNs (an account
        // number, say) still matches nothing. The repetition is bounded because the engine recurses
        // once per iteration. See issue #343.
        final Pattern ssnPattern = Pattern.compile("(?<!\\w)(?:" + ssn + "){1,8}(?!\\w)");
        final FilterPattern ssn1 = new FilterPattern.FilterPatternBuilder(ssnPattern, 0.90).build();

        // One digit to a box, as in the SSN fields on Form 1040, with the same area, group, and serial
        // checks written to allow for the spaces. See issue #544.
        final String digit = "\\d";
        final Pattern spacedPattern = Pattern.compile(IdentifierSeparators.spacedDigitGroups(
                new String[]{"(?!0\\h0\\h0|6\\h6\\h6|9)" + digit, digit, digit},
                new String[]{"(?!0\\h0)" + digit, digit},
                new String[]{"(?!0\\h0\\h0\\h0)" + digit, digit, digit, digit}));
        final FilterPattern ssn2 = new FilterPattern.FilterPatternBuilder(spacedPattern, IdentifierSeparators.SPACED_DIGITS_CONFIDENCE).build();

        // Dots between the groups, at a lower confidence. See issue #600.
        final Pattern dottedPattern = Pattern.compile("(?<!\\w)" + IdentifierSeparators.dotted(area, group, serial) + "(?!\\w)");
        final FilterPattern ssn3 = new FilterPattern.FilterPatternBuilder(dottedPattern, IdentifierSeparators.DOTTED_CONFIDENCE).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("ssn");
        // Two words, so "social insurance", a Canadian SIN term, does not also raise an SSN.
        this.contextualTerms.add("social security");
        this.contextualTerms.add("ssid");

        this.analyzer = new Analyzer(contextualTerms, ssn1, ssn2, ssn3);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        return new Filtered(context, spans);

    }

}
