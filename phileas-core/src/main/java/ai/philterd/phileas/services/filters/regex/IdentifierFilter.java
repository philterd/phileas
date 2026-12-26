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
import ai.philterd.phileas.services.validators.SpanValidator;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.regex.Pattern;

public class IdentifierFilter extends RegexFilter {

    private final SpanValidator validator;

    // The cue words a value must follow, or null to keep every match.
    private final CueWords cueWords;

    public IdentifierFilter(FilterConfiguration filterConfiguration, String classification, String regex, boolean caseSensitive, int groupNumber) {
        this(filterConfiguration, classification, regex, caseSensitive, groupNumber, null);
    }

    public IdentifierFilter(FilterConfiguration filterConfiguration, String classification, String regex, boolean caseSensitive, int groupNumber, SpanValidator validator) {
        this(filterConfiguration, classification, regex, caseSensitive, groupNumber, validator, null);
    }

    /**
     * @param cueWords The cue words a value must follow within the window to be identified, or null to identify every
     *                 match of the pattern.
     * @throws IllegalArgumentException If the cue words are empty or one is blank.
     */
    public IdentifierFilter(FilterConfiguration filterConfiguration, String classification, String regex, boolean caseSensitive, int groupNumber, SpanValidator validator, List<String> cueWords) {
        super(FilterType.IDENTIFIER, filterConfiguration);

        // The classification is the label a strategy gets, e.g. for %l in a redaction format.
        this.classification = classification;
        this.validator = validator;
        this.cueWords = cueWords == null ? null : cueWords(classification, cueWords);

        final Pattern pattern;

        if(caseSensitive) {
            pattern = Pattern.compile(regex);
        } else {
            pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        }

        final FilterPattern id1 = new FilterPattern.FilterPatternBuilder(pattern, 0.90)
                .withClassification(classification)
                .withGroupNumber(groupNumber)
                .build();

        this.contextualTerms = new HashSet<>();
        this.analyzer = new Analyzer(contextualTerms, id1);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> rawSpans = findSpans(contextService, policy, analyzer, input, context);

        if(cueWords != null) {
            for(final Span span : rawSpans) {
                span.setCue(cueWords.nearestInPage(input, span.getCharacterStart(), windowSize));
                // Every custom identifier has the same filter type, so the filter tells them apart.
                span.setCueSource(this);
            }
        }

        // With no validator, every regex match is kept. With a validator, a match is kept only
        // if it passes (for example a checksum), so a generic identifier can reject format-valid
        // but invalid values.
        if(validator == null) {
            return new Filtered(context, rawSpans);
        }

        final List<Span> spans = new LinkedList<>();

        for(final Span span : rawSpans) {
            if(span.isAlwaysValid() || validator.validate(span)) {
                spans.add(span);
            }
        }

        return new Filtered(context, spans);

    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {
        return cueWords == null || cueWords.nearestInPage(input, characterStart, windowSize) != null;
    }

    private static CueWords cueWords(final String classification, final List<String> cueWords) {

        if(cueWords.isEmpty() || cueWords.stream().anyMatch(IdentifierFilter::isBlank)) {
            throw new IllegalArgumentException("The identifier filter for " + classification + " has "
                    + (cueWords.isEmpty() ? "an empty list of cueWords" : "a blank cue word")
                    + ", which no value could follow.");
        }

        return new CueWords(List.of(), cueWords, false);

    }

    // The characters the PhiSQL compilers count as whitespace.
    private static boolean isBlank(final String cueWord) {
        return cueWord == null || cueWord.codePoints()
                .allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x85);
    }

}
