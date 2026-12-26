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
package ai.philterd.phileas.filters.rules;

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.ConfidenceModifier;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Position;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Replacer;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.RegexMatchFailedException;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.utils.CollectionUtils;
import org.apache.commons.lang3.Strings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Base class for rules-based filters.
 */
public abstract class RulesFilter extends Filter {

    protected Set<String> contextualTerms;

    /** The confidence added when one of a filter's contextual terms is near a match. The result is capped at 1.0. */
    public static final double CONTEXTUAL_TERM_BOOST = 0.05;

    // No term is anywhere near this long. A longer word ends the search in that direction, so each match scans a
    // bounded distance, even in a long line with no whitespace, such as a CSV row of identifiers.
    private static final int MAX_CONTEXT_WORD_LENGTH = 64;

    // Each term split into normalized words, made once per term rather than once per match.
    private static final Map<String, List<String>> TERM_PHRASES = new ConcurrentHashMap<>();

    /**
     * Creates a new rule-based filter.
     * @param filterType The @{link FilterType} of the filter.
     * @param filterConfiguration The {@link FilterConfiguration} for the filter.
     */
    public RulesFilter(final FilterType filterType, final FilterConfiguration filterConfiguration) {
        super(filterType, filterConfiguration);
    }

    // TODO: Move this to Filter.java to all filters can have access to it.
    /**
     * Provides the ability to apply a post filter to identified spans.
     * This can be used to remove false positives.
     * Override this function in subclasses.
     * @param spans The identified spans.
     * @return A subset of the input spans.
     */
    public List<Span> postFilter(final List<Span> spans) {
        return spans;
    }

    /**
     * Advances the matcher to the next match under a per-attempt time budget. Returns
     * <code>false</code> when there is no further match. A match attempt that exceeds the budget or
     * overflows the stack throws {@link RegexMatchFailedException}, failing the document rather than
     * returning it filtered by every pattern but this one. See issue #357.
     */
    protected boolean findNext(final Matcher matcher, final DeadlineCharSequence guardedInput) {

        guardedInput.startClock();

        try {
            return matcher.find();
        } catch (final RegexTimeoutException e) {
            final String summary = String.format("Regex matching for filter type %s exceeded the %d ms budget on "
                    + "this input.", filterType.getType(), regexTimeoutMs);
            throw new RegexMatchFailedException(summary + " Pattern: " + matcher.pattern().pattern(), summary);
        } catch (final StackOverflowError e) {
            // java.util.regex compiles a non-atomic repeated group into a recursive call per
            // character, so such a pattern overflows on a few thousand characters. The budget cannot
            // catch it: the failure is not slow, it is an Error. Caught only to name the pattern.
            final String summary = String.format("Regex matching for filter type %s overflowed the stack on this "
                    + "input.", filterType.getType());
            throw new RegexMatchFailedException(summary + " Pattern: " + matcher.pattern().pattern(), summary);
        }

    }

    /**
     * Find {@link Span spans} matching the {@link Pattern}.
     * @param policy The {@link Policy} to use.
     * @param analyzer A filter {@link Analyzer}.
     * @param input The text input.
     * @param context The context.
     * @return A list of matching {@link Span spans}.
     */
    protected List<Span> findSpans(final ContextService contextService, final Policy policy, final Analyzer analyzer, final String input, final String context) throws Exception {

        final List<Span> spans = new LinkedList<>();

        // The start and end of each span in spans, packed into one long.
        final Set<Long> spanRanges = new HashSet<>();

        // Is this filter enabled for this policy? If not just return empty list.
        if(policy.getIdentifiers().hasFilter(filterType)) {

            final SpanClassifier classifier = testsClasses ? spanClassifier(input) : null;

            for(final FilterPattern filterPattern : analyzer.getFilterPatterns()) {

                // Match against a deadline-guarded view of the input so a catastrophic-backtracking
                // pattern (e.g. from a user-supplied identifier/section regex) is aborted rather
                // than hanging the thread. The clock is reset before each find() call.
                final DeadlineCharSequence guardedInput = new DeadlineCharSequence(input, regexTimeoutMs);
                final Matcher matcher = filterPattern.getPattern().matcher(guardedInput);

                while (findNext(matcher, guardedInput)) {

                    // Each part of the match gets its own span: the whole match, unless the filter splits it,
                    // such as a run of SSNs written with nothing between them.
                    final int matchStart = matcher.start(filterPattern.getGroupNumber());
                    final int matchEnd = matcher.end(filterPattern.getGroupNumber());

                    for (final int[] part : parts(input, matchStart, matchEnd, filterPattern)) {

                        // The token's position inside the text.
                        final int characterStart = part[0];
                        final int characterEnd = part[1];
                        // The whole match's token comes from the matcher, as before. Only a part the filter split
                        // out is read from the input.
                        final String token = characterStart == matchStart && characterEnd == matchEnd
                                ? matcher.group(filterPattern.getGroupNumber())
                                : input.substring(characterStart, characterEnd);

                        // A match the filter rejects, such as one failing a check digit, gets no span, so no
                        // replacement is made or recorded for it.
                        if(!accepts(input, characterStart, characterEnd, filterPattern)) {
                            continue;
                        }

                        // Is there already a span encompassing this location?
                        // If so just quit. This means the first match wins.
                        if(spanRanges.add(((long) characterStart << 32) | characterEnd)) {

                            // Is this term ignored?
                            boolean ignored = isIgnored(token);

                            // TODO: PHL-119: Adjust the confidence based on the initial confidence.
                            // TODO: Should this be an option? Use "simple" confidence values or "calculated"?
                            double initialConfidence = filterPattern.getInitialConfidence();

                            // Look at the ConfidenceModifiers (if there are any).
                            if(CollectionUtils.isNotEmpty(filterPattern.getConfidenceModifiers())) {

                                for(final ConfidenceModifier modifier : filterPattern.getConfidenceModifiers()) {

                                    if(modifier.getConfidenceCondition() == ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_BEFORE) {
                                        if(characterStart > 0) {
                                            if (Strings.CI.equals(String.valueOf(input.charAt(characterStart - 1)), modifier.getCharacters())) {
                                                if(modifier.getConfidenceDelta() != 0) {
                                                    initialConfidence += modifier.getConfidenceDelta();
                                                } else {
                                                    initialConfidence = modifier.getConfidence();
                                                }
                                            }
                                        }
                                    }

                                    if(modifier.getConfidenceCondition() == ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_AFTER) {
                                        if(characterEnd < input.length()) {
                                            if (Strings.CI.equals(String.valueOf(input.charAt(characterEnd)), modifier.getCharacters())) {
                                                if(modifier.getConfidenceDelta() != 0) {
                                                    initialConfidence += modifier.getConfidenceDelta();
                                                } else {
                                                    initialConfidence = modifier.getConfidence();
                                                }
                                            }
                                        }
                                    }

                                    if(modifier.getConfidenceCondition() == ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_SURROUNDING) {
                                        if(characterStart > 0 && characterEnd < input.length()) {
                                            if (Strings.CI.equals(String.valueOf(input.charAt(characterStart - 1)), modifier.getCharacters())) {
                                                if (Strings.CI.equals(String.valueOf(input.charAt(characterEnd)), modifier.getCharacters())) {
                                                    if(modifier.getConfidenceDelta() != 0) {
                                                        initialConfidence += modifier.getConfidenceDelta();
                                                    } else {
                                                        initialConfidence = modifier.getConfidence();
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if(modifier.getConfidenceCondition() == ConfidenceModifier.ConfidenceCondition.CHARACTER_REGEX_SURROUNDING) {
                                        if(characterStart > 0 && characterEnd < input.length()) {
                                            if (modifier.getMatchingPattern().matcher(input.substring(characterStart - 1, characterStart)).matches()) {
                                                if (modifier.getMatchingPattern().matcher(input.substring(characterEnd, characterEnd + 1)).matches()) {
                                                    if(modifier.getConfidenceDelta() != 0) {
                                                        initialConfidence += modifier.getConfidenceDelta();
                                                    } else {
                                                        initialConfidence = modifier.getConfidence();
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Make sure the confidence is between 0 and 1.
                                if(initialConfidence < 0) {
                                    initialConfidence = 0;
                                }

                                if(initialConfidence > 1) {
                                    initialConfidence = 1;
                                }

                            }

                            if (filterPattern.usesContextualTerms()) {
                                initialConfidence = applyContextualTerms(analyzer.getContextualTerms(), initialConfidence,
                                        input, characterStart, characterEnd);
                            }

                            // Get the window of words around the token.
                            final String[] window = getWindow(input, characterStart, characterEnd);

                            // Get the span's replacement.
                            final String[] strategyWindow = getStrategyWindow(input, characterStart, characterEnd, window);
                            final double confidence = initialConfidence;
                            final Decided decided = classifier == null ? null
                                    : classifier.decide(characterStart, characterEnd);
                            final Replacer replacer = replacer(contextService, policy, context, strategyWindow,
                                    confidence, getLabel(filterPattern), filterPattern,
                                    decided == null ? null : decided.classes());
                            final Replacement replacement = initialReplacement(contextService, replacer, token);

                            // Create the span.
                            final Span span = pend(Span.make(characterStart, characterEnd, getFilterType(), context,
                                    initialConfidence, token, replacement.getReplacement(), replacement.getSalt(),
                                    ignored, replacement.isApplied(), window, priority), contextService);

                            span.setColor(replacement.getColor());
                            span.setStrategy(replacement.getStrategy());
                            span.setReplacer(replacer);
                            if (decided != null) {
                                span.setClassDecision(decided.decision());
                            }

                            // TODO: Add "format" to Span.make() so we don't have to make a separate call here.
                            span.setPattern(filterPattern.getFormat());

                            // TODO: Add "alwaysValid" to Span.make() so we don't have to make a separate call here.
                            span.setAlwaysValid(filterPattern.isAlwaysValid());

                            // TODO: Add "classification" to Span.make() so we don't have to make a separate call here.
                            span.setClassification(filterPattern.getClassification());

                            spans.add(span);

                        }

                    }

                }

            }

        }

        return postFilter(spans);
        
    }

    /**
     * Raises a match's confidence by {@link #CONTEXTUAL_TERM_BOOST} when any of the terms appears within the filter's
     * window size in words before or after the match, capped at 1.0, so where two filters find the same text, the one
     * whose term is nearby ranks first. Words are split on whitespace and never include the match itself. A word
     * matches a term case-insensitively once punctuation at either end is trimmed from both, so {@code SIN:} matches
     * {@code sin}. A term of several words matches the same words in a row on one side of the match. The boost is
     * applied once, however many terms appear. A word longer than 64 characters ends the search on its side.
     * @param terms The filter's contextual terms, or {@code null}.
     * @param confidence The match's confidence.
     * @param input The text the match is in.
     * @param start The start of the match in the text.
     * @param end The end of the match in the text.
     * @return The confidence, raised when a term is near.
     */
    protected double applyContextualTerms(final Set<String> terms, final double confidence, final String input,
                                          final int start, final int end) {

        if (hasContextualTerm(terms, input, start, end)) {
            // Rounded so the sum is the decimal it reads as: 0.90 + 0.05 is otherwise 0.9500000000000001,
            // which would outrank a 0.95 span and fail a "confidence == 0.95" condition.
            return Math.min(1.0, BigDecimal.valueOf(confidence + CONTEXTUAL_TERM_BOOST)
                    .setScale(6, RoundingMode.HALF_EVEN).doubleValue());
        }

        return confidence;

    }

    /**
     * Whether any of the terms appears within the filter's window size in words before or after a match, matched as
     * {@link #applyContextualTerms} matches them.
     * @param terms The filter's contextual terms, or {@code null}.
     * @param input The text the match is in.
     * @param start The start of the match in the text.
     * @param end The end of the match in the text.
     * @return {@code true} if a term is near the match.
     */
    protected boolean hasContextualTerm(final Set<String> terms, final String input, final int start, final int end) {

        if (terms == null || terms.isEmpty() || windowSize <= 0) {
            return false;
        }

        final List<String> before = wordsBefore(input, start, windowSize);
        final List<String> after = wordsAfter(input, end, windowSize);

        for (final String term : terms) {
            final List<String> phrase = TERM_PHRASES.computeIfAbsent(term, RulesFilter::toPhrase);
            if (!phrase.isEmpty() && (containsPhrase(before, phrase) || containsPhrase(after, phrase))) {
                return true;
            }
        }

        return false;

    }

    // Whitespace as .NET's char.IsWhiteSpace has it, so the words match phileas-dotnet's: Unicode space separators
    // (including the no-break space), tab through carriage return, and next line.
    private static boolean isContextWhitespace(final char c) {
        return Character.isSpaceChar(c) || (c >= '\t' && c <= '\r') || c == '\u0085';
    }

    // Up to count words ending at start, nearest last. Characters between the previous whitespace and the match count
    // as a word, so the "SIN:" of "SIN:046454286" is seen.
    private static List<String> wordsBefore(final String input, final int start, final int count) {
        final List<String> words = new ArrayList<>();
        int i = start;
        while (words.size() < count) {
            while (i > 0 && isContextWhitespace(input.charAt(i - 1))) {
                i--;
            }
            if (i == 0) {
                break;
            }
            final int wordEnd = i;
            while (i > 0 && !isContextWhitespace(input.charAt(i - 1)) && wordEnd - i < MAX_CONTEXT_WORD_LENGTH) {
                i--;
            }
            if (i > 0 && !isContextWhitespace(input.charAt(i - 1))) {
                break;
            }
            words.add(normalizeContextWord(input.substring(i, wordEnd)));
        }
        Collections.reverse(words);
        return words;
    }

    private static List<String> wordsAfter(final String input, final int end, final int count) {
        final List<String> words = new ArrayList<>();
        int i = end;
        while (words.size() < count) {
            while (i < input.length() && isContextWhitespace(input.charAt(i))) {
                i++;
            }
            if (i == input.length()) {
                break;
            }
            final int wordStart = i;
            while (i < input.length() && !isContextWhitespace(input.charAt(i)) && i - wordStart < MAX_CONTEXT_WORD_LENGTH) {
                i++;
            }
            if (i < input.length() && !isContextWhitespace(input.charAt(i))) {
                break;
            }
            words.add(normalizeContextWord(input.substring(wordStart, i)));
        }
        return words;
    }

    // A word that is only punctuation, such as a dash between two clauses, still counts toward the window, so the
    // window is the same number of words wherever punctuation falls; it can never match a term.
    private static String normalizeContextWord(final String word) {
        int first = 0;
        int last = word.length() - 1;
        while (first <= last && !Character.isLetterOrDigit(word.charAt(first))) {
            first++;
        }
        while (last >= first && !Character.isLetterOrDigit(word.charAt(last))) {
            last--;
        }
        return word.substring(first, last + 1).toLowerCase(Locale.ROOT);
    }

    private static List<String> toPhrase(final String term) {
        final List<String> phrase = new ArrayList<>();
        for (final String word : term.split("\\s+")) {
            final String normalized = normalizeContextWord(word);
            if (!normalized.isEmpty()) {
                phrase.add(normalized);
            }
        }
        return List.copyOf(phrase);
    }

    private static boolean containsPhrase(final List<String> words, final List<String> phrase) {
        for (int i = 0; i + phrase.size() <= words.size(); i++) {
            if (words.subList(i, i + phrase.size()).equals(phrase)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets the label a strategy receives for a match, such as for %l in a redaction format.
     * @param filterPattern The {@link FilterPattern} that matched.
     * @return The pattern's classification, or the filter's when the pattern has none.
     */
    /**
     * The window given to the filter's strategies when a span's replacement is made. The span keeps the
     * full window either way. Unless overridden, the strategies get the full window.
     * @param input The text input.
     * @param characterStart The start of the span in the input.
     * @param characterEnd The end of the span in the input.
     * @param window The span's window.
     * @return The window for the strategies.
     */
    protected String[] getStrategyWindow(final String input, final int characterStart, final int characterEnd,
                                         final String[] window) {
        return window;
    }

    /** Decides the classes of the matches in one text. */
    @FunctionalInterface
    protected interface SpanClassifier {

        /**
         * The classes of a match, which may be empty.
         * @param characterStart The start of the match in the text.
         * @param characterEnd The end of the match in the text.
         * @return The classes.
         */
        Set<String> classify(int characterStart, int characterEnd);

        /**
         * The classes of a match, and how they were decided when a decision model may have decided them.
         * @param characterStart The start of the match in the text.
         * @param characterEnd The end of the match in the text.
         * @return The classes, and the decision or {@code null}.
         */
        default Decided decide(final int characterStart, final int characterEnd) {
            return new Decided(classify(characterStart, characterEnd), null);
        }

    }

    /**
     * The classes of a match, and how they were decided.
     * @param classes The classes.
     * @param decision How they were decided, for explain output, or {@code null} unless a decision model may have
     *                 decided them.
     */
    public record Decided(Set<String> classes, ClassDecision decision) {
    }

    /**
     * The classifier for the matches in a text, for conditions such as {@code token is "birthdate"}. Called once per
     * text, and only when a strategy's condition tests a class.
     * @param input The text input.
     * @return The classifier, or {@code null} when the filter's values have no classes.
     */
    protected SpanClassifier spanClassifier(final String input) {
        return null;
    }

    /**
     * The parts of a match that each become a span, as {@code {start, end}} pairs in order. By default the
     * whole match is one part. A filter whose pattern matches several values written together, such as a
     * run of SSNs with nothing between them, returns the range of each value, so each gets its own span and
     * its own replacement.
     * @param input The text the match is in.
     * @param characterStart The start of the match.
     * @param characterEnd The end of the match.
     * @param filterPattern The pattern that matched.
     * @return The parts of the match, each within it.
     */
    protected List<int[]> parts(final String input, final int characterStart, final int characterEnd,
                                final FilterPattern filterPattern) {
        return List.of(new int[]{characterStart, characterEnd});
    }

    /**
     * Whether a match becomes a span. Called for each match before its replacement is made, so a filter
     * that validates matches (a check digit, a cue word) can reject one without side effects. Accepts
     * every match unless overridden.
     * @param input The text input.
     * @param characterStart The start of the match in the input.
     * @param characterEnd The end of the match in the input.
     * @param filterPattern The {@link FilterPattern} that matched.
     * @return <code>true</code> if the match becomes a span.
     */
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {
        return true;
    }

    protected String getLabel(final FilterPattern filterPattern) {
        return filterPattern.getClassification() != null ? filterPattern.getClassification() : classification;
    }

    /**
     * Get n-grams from text up to a given length.
     * @param text The text from which to extract n-grams.
     * @param length The max length of n-grams to extract.
     * @return N-grams as a map of {@link Position} to the n-gram itself.
     */
    public Map<Position, String> getNgramsUpToLength(String text, int length) {

        final Map<Position, String> ngrams = new HashMap<>();

        for(int n = length; n > 0; n--) {
            ngrams.putAll(getNgramsOfLength(text, n));
        }

        return ngrams;

    }

    /**
     * Get n-grams from text having a given length.
     * @param text The text from which to extract n-grams.
     * @param length The length of n-grams to extract.
     * @return N-grams as a map of {@link Position} to the n-gram itself.
     */
    public Map<Position, String> getNgramsOfLength(String text, int length) {

        final Map<Position, String> ngramsWithIndexes = new HashMap<>();

        if (length < 1) {
            return ngramsWithIndexes;
        }

        // Split on any run of whitespace, recording where each word starts and ends so an n-gram's
        // position is that of the words it was built from.
        final List<int[]> words = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            final int wordStart = i;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i > wordStart) {
                words.add(new int[]{wordStart, i});
            }
        }

        // An n-gram is the original text from its first word's start to its last word's end, so it
        // keeps the document's own separators.
        for (int w = 0; w <= words.size() - length; w++) {
            final int start = words.get(w)[0];
            final int end = words.get(w + length - 1)[1];
            ngramsWithIndexes.put(new Position(start, end), text.substring(start, end));
        }

        return ngramsWithIndexes;

    }

}
