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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Base class for rules-based filters.
 */
public abstract class RulesFilter extends Filter {

    protected Set<String> contextualTerms;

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
    private boolean findNext(final Matcher matcher, final DeadlineCharSequence guardedInput) {

        guardedInput.startClock();

        try {
            return matcher.find();
        } catch (final RegexTimeoutException e) {
            throw new RegexMatchFailedException(String.format(
                    "Regex matching for filter type %s exceeded the %d ms budget on this input. "
                            + "Pattern: %s", filterType.getType(), regexTimeoutMs, matcher.pattern().pattern()));
        } catch (final StackOverflowError e) {
            // java.util.regex compiles a non-atomic repeated group into a recursive call per
            // character, so such a pattern overflows on a few thousand characters. The budget cannot
            // catch it: the failure is not slow, it is an Error. Caught only to name the pattern.
            throw new RegexMatchFailedException(String.format(
                    "Regex matching for filter type %s overflowed the stack on this input. "
                            + "Pattern: %s", filterType.getType(), matcher.pattern().pattern()));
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

            for(final FilterPattern filterPattern : analyzer.getFilterPatterns()) {

                // Match against a deadline-guarded view of the input so a catastrophic-backtracking
                // pattern (e.g. from a user-supplied identifier/section regex) is aborted rather
                // than hanging the thread. The clock is reset before each find() call.
                final DeadlineCharSequence guardedInput = new DeadlineCharSequence(input, regexTimeoutMs);
                final Matcher matcher = filterPattern.getPattern().matcher(guardedInput);

                while (findNext(matcher, guardedInput)) {

                    final String token = matcher.group(filterPattern.getGroupNumber());

                    // The token's position inside the text.
                    final int characterStart = matcher.start(filterPattern.getGroupNumber());
                    final int characterEnd = matcher.end(filterPattern.getGroupNumber());
                    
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

                        // Get the window of words around the token.
                        final String[] window = getWindow(input, characterStart, characterEnd);

                        // Get the span's replacement.
                        final String[] strategyWindow = getStrategyWindow(input, characterStart, characterEnd, window);
                        final double confidence = initialConfidence;
                        final Replacer replacer = replacer(contextService, policy, context, strategyWindow,
                                confidence, getLabel(filterPattern), filterPattern);
                        final Replacement replacement = initialReplacement(contextService, replacer, token);

                        // Create the span.
                        final Span span = pend(Span.make(characterStart, characterEnd, getFilterType(), context,
                                initialConfidence, token, replacement.getReplacement(), replacement.getSalt(),
                                ignored, replacement.isApplied(), window, priority), contextService);

                        span.setColor(replacement.getColor());
                        span.setReplacer(replacer);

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

        return postFilter(spans);
        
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
