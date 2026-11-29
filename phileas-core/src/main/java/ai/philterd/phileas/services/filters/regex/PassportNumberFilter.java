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

public class PassportNumberFilter extends RegexFilter {

    private final FilterPattern passportUSNumeric;
    private final CueWords cueWords;

    public PassportNumberFilter(FilterConfiguration filterConfiguration) {
        super(FilterType.PASSPORT_NUMBER, filterConfiguration);

        // https://www.e-verify.gov/about-e-verify/e-verify-data/e-verify-enhancements/june-2011
        // U.S. Passport numbers must be between six and nine alphanumeric characters (letters and numbers).
        // The "C" that precedes a U.S. Passport Card number is no longer case sensitive.
        // U.S. visa numbers must be exactly eight alphanumeric characters (letters and numbers). Entering a visa number is still optional though if an employee provides one, we encourage you to enter it, as doing so may prevent a tentative nonconfirmation (TNC).

        // U.S. Passports Issued: 1981-Current
        // PHL-123: Set the regex such that the initial two digits are valid and not just 0-9.
        // See the chart at https://passportinfo.com/blog/what-is-my-passport-number/.

        final FilterPattern passportUS01 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(01)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS02 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(02)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS03 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(03)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS04 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(04)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS05 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(05)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS06 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(06)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS07 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(07)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS08 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(08)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS09 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(09)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS10 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(10)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS11 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(11)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS12 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(12)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS13 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(13)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS14 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(14)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS15 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(15)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS16 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(16)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS17 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(17)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS20 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(20)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS21 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(21)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS30 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(30)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS40 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(40)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS50 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(50)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS60 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(60)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS80 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(80)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();
        final FilterPattern passportUS90 = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b(90)[A-Z0-9]{4,8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();

        // Next generation U.S. passport book, issued since 2021: "a letter followed by 8 numbers".
        // See https://travel.state.gov/en/passports/apply/help/security-design.html.
        // A letter and eight digits is also the shape of many order and reference codes, so, like the prefix
        // patterns, it counts only after a cue word (see accepts). Its confidence is above the driver's license
        // patterns (0.50), which also match it, so after a cue word it is a passport number when both filters
        // are enabled.
        final FilterPattern passportUSNextGeneration = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b[A-Z][0-9]{8}\\b", Pattern.CASE_INSENSITIVE), 0.90).withClassification("US").build();

        // All-numeric 9-digit US passport book number. Its confidence (0.55) is set above the
        // driver's-license 9-digit shape (0.50) so a bare 9-digit number resolves to the passport
        // type when both filters are enabled. Registered last so a number that also matches a
        // specific prefix pattern above, after a cue word, keeps that higher-confidence,
        // more-specific match.
        this.passportUSNumeric = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b[0-9]{9}\\b"), 0.55).withClassification("US").build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("passport");
        this.contextualTerms.add("passports");
        // A cue word must be followed by punctuation or a space, so joined forms, such as the keys of JSON,
        // CSV, and logs, are cue words of their own. Text is compared lower-cased, so passportNumber matches.
        this.contextualTerms.add("passport-number");
        this.contextualTerms.add("passport-no.");
        this.contextualTerms.add("passport_number");
        this.contextualTerms.add("passport_no");
        this.contextualTerms.add("passportnumber");
        this.contextualTerms.add("passportno");
        this.cueWords = new CueWords(contextualTerms, null, true);

        this.analyzer = new Analyzer(contextualTerms,
                passportUS01,
                passportUS02,
                passportUS03,
                passportUS04,
                passportUS05,
                passportUS06,
                passportUS07,
                passportUS08,
                passportUS09,
                passportUS10,
                passportUS11,
                passportUS12,
                passportUS13,
                passportUS14,
                passportUS15,
                passportUS16,
                passportUS17,
                passportUS20,
                passportUS21,
                passportUS30,
                passportUS40,
                passportUS50,
                passportUS60,
                passportUS80,
                passportUS90,
                passportUSNextGeneration,
                passportUSNumeric);

    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {

        // A prefix pattern matches any 6 to 10 character token starting with those digits, such as an order
        // or invoice number, and the next generation pattern any letter and eight digits, so they count only
        // after a cue word such as "passport" (issues #545 and #558). A value that is the whole input, such as a
        // CSV field or a spreadsheet cell, has no text around it to hold a cue word, so it counts without one, as
        // prefix numbers did before cue words were required: its column, which could, is not part of the input.
        return filterPattern == passportUSNumeric || isWholeInput(input, characterStart, characterEnd)
                || cueWords.precede(input, characterStart, windowSize);

    }

    private static boolean isWholeInput(final String input, final int characterStart, final int characterEnd) {
        return input.substring(0, characterStart).isBlank() && input.substring(characterEnd).isBlank();
    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        return new Filtered(context, spans);

    }

}