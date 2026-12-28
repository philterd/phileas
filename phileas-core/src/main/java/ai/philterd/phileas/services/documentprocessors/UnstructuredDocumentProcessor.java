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
package ai.philterd.phileas.services.documentprocessors;

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.model.filtering.Explanation;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.IncrementalRedaction;
import ai.philterd.phileas.model.filtering.IncrementalRedactionHistory;
import ai.philterd.phileas.model.filtering.ReplacedRange;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.config.Analysis;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.disambiguation.SpanDisambiguationService;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import ai.philterd.phileas.services.filters.postfilters.IgnoreListFilter;
import ai.philterd.phileas.services.filters.postfilters.PostFilter;
import ai.philterd.phileas.services.tokens.TokenCounter;
import ai.philterd.phileas.services.tokens.WhitespaceTokenCounter;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.commons.codec.digest.DigestUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Predicate;

import static java.util.stream.Collectors.toList;

/**
 * Processes and filters unstructured text documents.
 */
public class UnstructuredDocumentProcessor implements DocumentProcessor {

    private static final Logger LOGGER = LogManager.getLogger(UnstructuredDocumentProcessor.class);

    private final SpanDisambiguationService spanDisambiguationService;
    private final boolean incrementalRedactionsEnabled;
    private final TokenCounter tokenCounter;

    public UnstructuredDocumentProcessor(final SpanDisambiguationService spanDisambiguationService,
                                         final boolean incrementalRedactionsEnabled) {

        this.spanDisambiguationService = spanDisambiguationService;
        this.incrementalRedactionsEnabled = incrementalRedactionsEnabled;
        this.tokenCounter = new WhitespaceTokenCounter();

    }

    /** A missing analysis section means the default, enabled. */
    private static boolean disambiguationAllowed(final Policy policy) {
        final Analysis analysis = policy.getConfig().getAnalysis();
        return analysis == null || analysis.isSpanDisambiguation();
    }

    @Override
    public TextFilterResult process(final ContextService contextService, final VectorService vectorService,
                                    final Policy policy, final List<Filter> filters, final List<PostFilter> postFilters,
                                    final String context, final int piece, final String input) throws Exception {

        final List<Span> identifiedSpans = detect(contextService, policy, filters, context, piece, input);

        // The first pass of a call with a document step only detects: the text is returned as it is.
        if(DocumentContextService.isRecording(contextService)) {
            return unchanged(context, piece, input);
        }

        return apply(vectorService, policy, postFilters, context, piece, input, identifiedSpans);

    }

    /**
     * Runs the filters over one piece of text.
     *
     * @return The spans found, with offsets relative to the given text.
     */
    public List<Span> detect(final ContextService contextService, final Policy policy, final List<Filter> filters,
                             final String context, final int piece, final String input) throws Exception {

        // The second pass of a call with a document step reuses what the first found in this part.
        final DocumentContextService document = DocumentContextService.of(contextService);
        if(document != null) {
            final List<Span> recorded = document.recorded(filters, context, piece, input);
            if(recorded != null) {
                return recorded;
            }
            // Filtered correctly, but the document step did not see this part's spans.
            if(document.isReplaying()) {
                LOGGER.warn("A part of the document was not detected in the first pass, so the document step did not see it.");
            }
        }

        final List<Span> identifiedSpans = new LinkedList<>();

        for(final Filter filter : filters) {

            // Spans are found without a strategy chosen or a replacement made; apply(...) does both.
            final Filtered filtered = filter.detect(contextService, policy, context, piece, input);
            identifiedSpans.addAll(filtered.getSpans());

        }

        if(document != null) {
            document.record(filters, context, piece, input, identifiedSpans);
        }

        return identifiedSpans;

    }

    /**
     * Disambiguates, de-duplicates and post-filters the given spans, then applies them to the text.
     * The span offsets must be relative to the text given here.
     */
    public TextFilterResult apply(final VectorService vectorService, final Policy policy,
                                  final List<PostFilter> postFilters, final String context, final int piece,
                                  final String input, final List<Span> spans) throws Exception {

        // Choose each pending span's strategy, which decides whether it changes the text. Resolving overlaps
        // depends on that, so it comes first; the replacement is made only for the spans that remain, below.
        List<Span> identifiedSpans = select(spans);

        // A span on the policy's ignore lists changes no text either, so it is marked before overlaps are resolved.
        IgnoreListFilter.markIgnored(input, identifiedSpans, postFilters);

        // Drop spans that yield to another first. Disambiguation gives spans covering the same text a single
        // filter type, which could otherwise be the type of the span that yields.
        identifiedSpans = Span.dropYieldingSpans(identifiedSpans);

        // A policy can turn this off but not on: the service is a no-op when off globally.
        if(disambiguationAllowed(policy)) {
            identifiedSpans = spanDisambiguationService.disambiguate(vectorService, context, identifiedSpans);
        }

        // Resolve overlapping spans.
        identifiedSpans = Span.resolveOverlappingSpans(identifiedSpans, input);

        // Sort the spans based on the confidence.
        identifiedSpans.sort(Comparator.comparing(Span::getConfidence));

        // Perform post-filtering on the spans.
        for(final PostFilter postFilter : postFilters) {
            if(!postFilter.skipped()) {
                identifiedSpans = postFilter.filter(input, identifiedSpans);
            }
        }

        // Make the replacements, from the text each span covers now that overlaps are resolved and post-filters
        // have trimmed it.
        identifiedSpans = replace(identifiedSpans);

        // The spans that will be persisted. Has to be a deep copy because the shift
        // below will change the indexes. Doing this to save the original locations of the spans.
        List<Span> appliedSpans = identifiedSpans.stream().filter(Span::isApplied)
                .filter(Predicate.not(Span::isIgnored)).map(Span::copy).collect(toList());

        // TODO: Set a flag on each "span" not in appliedSpans indicating it was not used.

        // Define the explanation.
        final Explanation explanation = new Explanation(appliedSpans, identifiedSpans);

        final List<IncrementalRedaction> incrementalRedactions = new ArrayList<>();
        final long tokens = tokenCounter.countTokens(input);

        // The spans do not overlap (resolveOverlappingSpans, and post filters only shorten spans), so the
        // output is built in one pass. appliedSpans keeps the original locations for the Explanation.
        final List<Span> orderedSpans = appliedSpans.stream()
                .sorted(Comparator.comparingInt(Span::getCharacterStart))
                .collect(toList());

        final StringBuilder sb = new StringBuilder(input.length());
        final String[] hashes = new String[incrementalRedactionsEnabled ? orderedSpans.size() : 0];
        final List<ReplacedRange> replacedRanges = new ArrayList<>(orderedSpans.size());
        int copiedTo = 0;

        for(int i = 0; i < orderedSpans.size(); i++) {

            final Span span = orderedSpans.get(i);

            // Get the replacement. This might be the token itself or an anonymized version.
            final String replacement = span.getReplacement();

            sb.append(input, copiedTo, span.getCharacterStart());
            final int replacedStart = sb.length();
            sb.append(replacement);
            replacedRanges.add(new ReplacedRange(replacedStart, sb.length()));
            copiedTo = span.getCharacterEnd();

            if(incrementalRedactionsEnabled) {
                // Hash the text at this point: the replacements so far and the rest of the input. The text is
                // only kept long enough to hash it; each IncrementalRedaction rebuilds it from the history below.
                hashes[i] = DigestUtils.sha256Hex(sb + input.substring(copiedTo));
            }

        }

        sb.append(input, copiedTo, input.length());

        if(incrementalRedactionsEnabled && !orderedSpans.isEmpty()) {
            final IncrementalRedactionHistory history = new IncrementalRedactionHistory(input, orderedSpans);
            for(int i = 0; i < orderedSpans.size(); i++) {
                incrementalRedactions.add(new IncrementalRedaction(hashes[i], orderedSpans.get(i), history, i));
            }
        }

        final TextFilterResult result = new TextFilterResult(sb.toString(), context, piece, explanation, incrementalRedactions, tokens);
        result.setReplacedRanges(replacedRanges);
        return result;

    }

    /**
     * Chooses the strategy of each pending span, and removes a span that is kept only when it changes the text
     * if no strategy applies to it.
     */
    private static List<Span> select(final List<Span> spans) throws Exception {

        final List<Span> selected = new ArrayList<>(spans.size());

        for(final Span span : spans) {
            span.select();
            if(!(span.isKeptOnlyWhenChanged() && span.isPending() && !span.isApplied())) {
                selected.add(span);
            }
        }

        return selected;

    }

    /**
     * Makes the replacement of each pending span, and removes a span that is kept only when it changes the text
     * if its replacement equals its text ignoring case. An ignored span is not replaced, so it is kept.
     */
    private static List<Span> replace(final List<Span> spans) throws Exception {

        final List<Span> replaced = new ArrayList<>(spans.size());

        for(final Span span : spans) {
            final boolean keptOnlyWhenChanged = span.isKeptOnlyWhenChanged() && span.isPending()
                    && span.isApplied() && !span.isIgnored();
            span.replace();
            if(!(keptOnlyWhenChanged && Strings.CI.equals(span.getReplacement(), span.getText()))) {
                replaced.add(span);
            }
        }

        return replaced;

    }

    /**
     * The result for a part in the first pass of a call with a document step: the text as it is, with no spans.
     * @param context The context.
     * @param piece The piece number.
     * @param input The part's text.
     * @return The result.
     */
    public TextFilterResult unchanged(final String context, final int piece, final String input) {
        return new TextFilterResult(input, context, piece, new Explanation(new ArrayList<>(), new ArrayList<>()),
                new ArrayList<>(), tokenCounter.countTokens(input));
    }

}
