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
package ai.philterd.phileas.filters.rules.dictionary;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Position;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Replacer;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.ContextService;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A dictionary filter that matches terms by exact, case-insensitive lookup in a set.
 *
 * <p>The backing lookup is an in-memory {@link Set}, which is already O(1), so this filter
 * intentionally does not use a bloom pre-filter: a bloom filter cannot make an O(1) set lookup
 * faster — it only adds work (hashing every token) and memory (a second structure) — regardless of
 * how many terms the dictionary contains. It is used for both custom dictionaries and the
 * predefined file-based dictionaries (cities, counties, names, and so on) when fuzzy matching is
 * not enabled.</p>
 */
public class SetDictionaryFilter extends DictionaryFilter {

    private final Set<String> lowerCaseTerms;
    private int maxNgramSize = 0;
    private boolean commonWordsNeedContext = false;
    private boolean commonWordsNeedNameContext = false;

    /**
     * Creates a new set-based dictionary filter whose terms are loaded from the dictionary file
     * bundled for the given {@link FilterType} (for example the predefined city, county, or name
     * dictionaries).
     * @param filterType The {@link FilterType type} of the filter.
     * @param filterConfiguration The {@link FilterConfiguration} for the filter.
     * @throws IOException If the dictionary file cannot be read.
     */
    public SetDictionaryFilter(final FilterType filterType,
                               final FilterConfiguration filterConfiguration) throws IOException {

        super(filterType, filterConfiguration);

        // Reuse the shared, process-wide predefined dictionary so the large term set is not
        // duplicated per FilterService instance.
        final PredefinedDictionary dictionary = getPredefinedDictionary(filterType);
        this.lowerCaseTerms = dictionary.lowerCaseTerms();
        this.maxNgramSize = dictionary.maxNgramSize();
        this.commonWordsNeedContext = filterType == FilterType.LOCATION_CITY || filterType == FilterType.LOCATION_COUNTY;
        this.commonWordsNeedNameContext = filterType == FilterType.FIRST_NAME || filterType == FilterType.SURNAME;

    }

    /**
     * Creates a new set-based dictionary filter.
     * @param filterType The {@link FilterType type} of the filter.
     * @param filterConfiguration The {@link FilterConfiguration} for the filter.
     * @param terms A set of terms that will be in the dictionary.
     * @param classification A classification label for the type of information.
     */
    public SetDictionaryFilter(final FilterType filterType,
                               final FilterConfiguration filterConfiguration,
                               final Set<String> terms,
                               final String classification) {

        super(filterType, filterConfiguration);

        this.lowerCaseTerms = new HashSet<>();
        this.classification = classification;

        // Lowercase each term and find the max n-gram size, which is the maximum number of
        // whitespace-separated words in any single dictionary entry.
        for(final String term : terms) {
            maxNgramSize = Math.max(maxNgramSize, wordCount(term));
            lowerCaseTerms.add(matchKey(term));
        }

    }

    @Override
    public Filtered filter(final ContextService contextService, final Policy policy, final String context, final int piece, final String text) throws Exception {

        final List<Span> spans = new LinkedList<>();

        final Map<Position, String> ngrams = getNgramsUpToLength(text, maxNgramSize);

        for(final Position position : ngrams.keySet()) {

            final String ngram = ngrams.get(position);

            // Match the token as-is, or with surrounding (leading/trailing) punctuation removed so a
            // term is still found when it is adjacent to punctuation — for example "Boston" in the
            // text "...visited Boston." where the whitespace tokenizer produces the token "Boston.".
            // begin/end bound the matched portion within the token so the resulting span covers only
            // the term, not the punctuation.
            int begin = 0;
            int end = ngram.length();
            boolean matched = lowerCaseTerms.contains(matchKey(ngram));

            if (!matched) {
                while (begin < end && !Character.isLetterOrDigit(ngram.charAt(begin))) {
                    begin++;
                }
                while (end > begin && !Character.isLetterOrDigit(ngram.charAt(end - 1))) {
                    end--;
                }
                if (begin != 0 || end != ngram.length()) {
                    matched = lowerCaseTerms.contains(matchKey(ngram.substring(begin, end)));
                }
                // "Smith's" is the term "Smith". Tried last, so a term that ends in 's, such as "St. Mary's", matches whole.
                if (!matched && endsWithPossessive(ngram, begin, end)
                        && lowerCaseTerms.contains(matchKey(ngram.substring(begin, end - 2)))) {
                    matched = true;
                    end -= 2;
                }
            }

            final int characterStart = position.getStart() + begin;
            final int characterEnd = position.getStart() + end;

            // A bundled city or county name that is also a common word, such as "Call", needs a location context.
            if (matched && commonWordsNeedContext
                    && isCommonLocation(normalizeWhitespace(ngram.substring(begin, end)))
                    && !inLocationContext(text, characterStart, characterEnd)) {
                matched = false;
            }

            // A bundled first name or surname that is also a common word, such as "Will", must be used as a name.
            if (matched && commonWordsNeedNameContext && !NameCommonWords.isName(filterType, text, characterStart, characterEnd)) {
                matched = false;
            }

            if (matched) {

                // Get the original token to get the right casing.
                final String originalToken = text.substring(characterStart, characterEnd);

                // Set the meta values for the span.
                final boolean isIgnored = isIgnored(originalToken);
                final double confidence = 1.0;
                final String[] window = getWindow(text, characterStart, characterEnd);

                final Replacer replacer = replacer(contextService, policy, context, window, confidence, classification, null);
                final Replacement replacement = initialReplacement(contextService, replacer, originalToken);

                final Span span = pend(Span.make(characterStart, characterEnd, getFilterType(), context,
                        confidence, originalToken, replacement.getReplacement(), replacement.getSalt(),
                        isIgnored, replacement.isApplied(), window, priority), contextService);

                span.setColor(replacement.getColor());
                span.setStrategy(replacement.getStrategy());
                span.setClassification(classification);
                span.setReplacer(replacer);
                spans.add(span);

            }

        }

        return new Filtered(context, spans);

    }

    /** Whether {@code [begin, end)} is a word followed by {@code 's}, with a straight or curly apostrophe. */
    private static boolean endsWithPossessive(final String text, final int begin, final int end) {
        return end - begin > 2
                && (text.charAt(end - 1) == 's' || text.charAt(end - 1) == 'S')
                && (text.charAt(end - 2) == '\'' || text.charAt(end - 2) == '\u2019');
    }

}
