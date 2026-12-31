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
 *
 * <p>A word that is not a term is also searched for terms that punctuation joins to other text, as in
 * {@code Name:Smith}. See {@link JoinedTermBoundaries}.</p>
 */
public class SetDictionaryFilter extends DictionaryFilter {

    private final Set<String> lowerCaseTerms;
    private final Map<Integer, int[]> termLengths;
    private final boolean bundled;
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
        this.termLengths = dictionary.termLengths();
        this.maxNgramSize = dictionary.maxNgramSize();
        this.bundled = true;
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

        this.termLengths = termLengths(lowerCaseTerms);
        this.bundled = false;

    }

    @Override
    public Filtered filter(final ContextService contextService, final Policy policy, final String context, final int piece, final String text) throws Exception {

        final List<Span> spans = new LinkedList<>();

        final JoinedTermBoundaries boundaries = new JoinedTermBoundaries(text, bundled);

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

            if (matched) {
                addSpan(spans, contextService, policy, context, text, position.getStart() + begin, position.getStart() + end);
                continue;
            }

            // Tried last, so a term that contains punctuation, such as "Smith-Jones", matches whole.
            for (final int[] joined : findJoinedTerms(ngram, position.getStart(), boundaries)) {
                if (!bundled || !NameCommonWords.isMonthInDate(text, joined[0], joined[1])) {
                    addSpan(spans, contextService, policy, context, text, joined[0], joined[1]);
                }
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

    /**
     * Finds the terms in an n-gram that punctuation joins to other text, as in {@code Name:Smith} and
     * {@code Smith/Jones}. A term starts in the first word of the n-gram and ends in the last. The longest is taken
     * where several start.
     * @param ngram The n-gram.
     * @param offset The start of the n-gram in the text.
     * @param boundaries Where a term can start and end in the text.
     * @return The start and end of each term in the text.
     */
    private List<int[]> findJoinedTerms(final String ngram, final int offset, final JoinedTermBoundaries boundaries) {

        // The index in the n-gram of each character of its match key, which can be shorter than the n-gram.
        final int[] indexes = new int[ngram.length() + 1];
        int keyLength = 0;
        int words = 1;
        int firstWordEnd = -1;
        int lastWordStart = 0;

        for (int i = 0; i < ngram.length(); i++) {
            if (Character.isWhitespace(ngram.charAt(i))) {
                if (Character.isWhitespace(ngram.charAt(i - 1))) {
                    continue;
                }
                words++;
                firstWordEnd = firstWordEnd < 0 ? keyLength : firstWordEnd;
                lastWordStart = keyLength + 1;
            } else if (ngram.charAt(i) == '\u0307' && i > 0 && "iI\u0130\u0131".indexOf(ngram.charAt(i - 1)) >= 0) {
                continue;
            }
            indexes[keyLength++] = i;
        }
        indexes[keyLength] = ngram.length();
        firstWordEnd = firstWordEnd < 0 ? keyLength : firstWordEnd;

        final int[] lengths = termLengths.get(words);
        if (lengths == null) {
            return List.of();
        }

        final List<int[]> terms = new LinkedList<>();

        for (int start = 0; start < firstWordEnd; start++) {

            if (!boundaries.canStart(offset + indexes[start])) {
                continue;
            }

            for (final int length : lengths) {

                final int end = start + length;
                if (end > keyLength || end <= lastWordStart || !boundaries.canEnd(offset + indexes[end])) {
                    continue;
                }

                if (lowerCaseTerms.contains(matchKey(ngram.substring(indexes[start], indexes[end])))) {
                    terms.add(new int[]{offset + indexes[start], offset + indexes[end]});
                    start = end - 1;
                    break;
                }

            }

        }

        return terms;

    }

    /** Adds a span for the term at {@code [characterStart, characterEnd)}, unless it is a common word without its context. */
    private void addSpan(final List<Span> spans, final ContextService contextService, final Policy policy, final String context,
                         final String text, final int characterStart, final int characterEnd) throws Exception {

        // Get the original token to get the right casing.
        final String originalToken = text.substring(characterStart, characterEnd);

        // A bundled city or county name that is also a common word, such as "Call", needs a location context.
        if (commonWordsNeedContext && isCommonLocation(normalizeWhitespace(originalToken))
                && !inLocationContext(text, characterStart, characterEnd)) {
            return;
        }

        // A bundled first name or surname that is also a common word, such as "Will", must be used as a name.
        if (commonWordsNeedNameContext && !NameCommonWords.isName(filterType, text, characterStart, characterEnd, true)) {
            return;
        }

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
