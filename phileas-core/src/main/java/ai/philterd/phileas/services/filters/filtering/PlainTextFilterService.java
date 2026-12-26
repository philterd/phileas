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
package ai.philterd.phileas.services.filters.filtering;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.model.filtering.LeftoverCheckResult;
import ai.philterd.phileas.model.filtering.LeftoverFinding;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.LeftoverChecker;
import ai.philterd.phileas.services.ReviewSampler;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.context.DocumentPasses;
import ai.philterd.phileas.services.disambiguation.SpanDisambiguationServiceFactory;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import ai.philterd.phileas.services.documentprocessors.UnstructuredDocumentProcessor;
import ai.philterd.phileas.services.filters.postfilters.PostFilter;
import ai.philterd.phileas.services.split.SplitFactory;
import ai.philterd.phileas.services.split.SplitService;
import ai.philterd.phileas.services.split.TextSplit;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;

/**
 * Implementation of {@link FilterService} that filters plain text.
 */
public class PlainTextFilterService extends TextFilterService {

	private static final Logger LOGGER = LogManager.getLogger(PlainTextFilterService.class);

    private final UnstructuredDocumentProcessor unstructuredDocumentProcessor;

    // Bound at construction for the no-service overloads; null for a warm, per-call instance.
    private final ContextService defaultContextService;
    private final VectorService defaultVectorService;

    public PlainTextFilterService(final PhileasConfiguration phileasConfiguration,
                                  final ContextService contextService,
                                  final VectorService vectorService,
                                  final HttpClient httpClient) {

        this(phileasConfiguration, contextService, vectorService, new SecureRandom(), httpClient);

    }

    public PlainTextFilterService(final PhileasConfiguration phileasConfiguration,
                                  final ContextService contextService,
                                  final VectorService vectorService,
                                  final SecureRandom random,
                                  final HttpClient httpClient) {

        super(phileasConfiguration, random, httpClient);

        LOGGER.info("Initializing plain text filter service.");

        this.defaultContextService = contextService;
        this.defaultVectorService = vectorService;

        this.unstructuredDocumentProcessor = new UnstructuredDocumentProcessor(
                SpanDisambiguationServiceFactory.getSpanDisambiguationService(phileasConfiguration),
                phileasConfiguration.incrementalRedactionsEnabled()
        );

    }

    /** Creates a warm, reusable service whose context and vector services are supplied per call. */
    public PlainTextFilterService(final PhileasConfiguration phileasConfiguration,
                                  final HttpClient httpClient) {

        this(phileasConfiguration, new SecureRandom(), httpClient);

    }

    /** Warm, reusable service using the given thread-safe {@link SecureRandom} for anonymization. */
    public PlainTextFilterService(final PhileasConfiguration phileasConfiguration,
                                  final SecureRandom random,
                                  final HttpClient httpClient) {

        super(phileasConfiguration, random, httpClient);

        LOGGER.info("Initializing plain text filter service.");

        this.defaultContextService = null;
        this.defaultVectorService = null;

        this.unstructuredDocumentProcessor = new UnstructuredDocumentProcessor(
                SpanDisambiguationServiceFactory.getSpanDisambiguationService(phileasConfiguration),
                phileasConfiguration.incrementalRedactionsEnabled()
        );

    }

    @Override
    public TextFilterResult filter(final Policy policy, final String context, final String input) throws Exception {
        return filter(policy, context, input, FilterOptions.defaults());
    }

    /**
     * Filter text using the context and vector services bound at construction, with options for the call.
     * @param policy The {@link Policy} to apply.
     * @param context The redaction context.
     * @param input The input text.
     * @param options The {@link FilterOptions} for this call.
     * @return A {@link TextFilterResult}.
     * @throws Exception Thrown if the text cannot be filtered.
     */
    public TextFilterResult filter(final Policy policy, final String context, final String input,
                                   final FilterOptions options) throws Exception {
        requireBoundServices();
        return filter(policy, defaultContextService, defaultVectorService, context, input, options);
    }

    // Fails fast when a warm instance is used through an overload that needs construction-bound services.
    private void requireBoundServices() {
        if (defaultContextService == null || defaultVectorService == null) {
            throw new IllegalStateException(
                    "This PlainTextFilterService was created for per-call context and vector services. "
                            + "Call filter(policy, contextService, vectorService, context, input) "
                            + "(or PreparedPolicy.filter(contextService, vectorService, context, input)) instead, "
                            + "or construct it with a ContextService and VectorService.");
        }
    }

    @Override
    public TextFilterResult filter(final Policy policy, final ContextService contextService,
                                   final VectorService vectorService, final String context,
                                   final String input, final FilterOptions options) throws Exception {

        final List<Filter> filters = filterPolicyLoader.getFiltersForPolicy(policy, filterCache);
        final List<PostFilter> postFilters = getPostFiltersForPolicy(policy);

        return filter(policy, contextService, vectorService, filters, postFilters, context, input, options);

    }

    /**
     * Resolves a policy's filters and post-filters once and returns a reusable handle, so per-row
     * callers (for example a Spark or Kafka UDF) do not re-resolve the policy on every call. The
     * returned {@link PreparedPolicy} produces the same result as {@link #filter(Policy, String,
     * String)} with this policy, and is safe to reuse across calls and across threads.
     * @param policy The {@link Policy} to prepare.
     * @return A {@link PreparedPolicy} bound to the resolved filters for {@code policy}.
     * @throws Exception Thrown if the policy's filters cannot be built.
     */
    public PreparedPolicy prepare(final Policy policy) throws Exception {
        final List<Filter> filters = filterPolicyLoader.getFiltersForPolicy(policy, filterCache);
        final List<PostFilter> postFilters = getPostFiltersForPolicy(policy);
        return new PreparedPolicy(policy, filters, postFilters);
    }

    // Shared processing path used by both filter(...) overloads and a PreparedPolicy, after the
    // policy's filters and post-filters have been resolved.
    private TextFilterResult filter(final Policy policy, final ContextService callerContextService,
                                    final VectorService vectorService, final List<Filter> filters,
                                    final List<PostFilter> postFilters, final String context,
                                    final String input, final FilterOptions options) throws Exception {

        // In two passes when the policy has a document step.
        return DocumentPasses.run(callerContextService, DocumentPasses.stepsOf(filters), options, contextService ->
                filterOnce(policy, contextService, vectorService, filters, postFilters, context, input, options));

    }

    private TextFilterResult filterOnce(final Policy policy, final ContextService callerContextService,
                                        final VectorService vectorService, final List<Filter> filters,
                                        final List<PostFilter> postFilters, final String context,
                                        final String input, final FilterOptions options) throws Exception {

        // One map of DOCUMENT-scoped replacements for the whole call, apart from the caller's context.
        final ContextService contextService = DocumentContextService.forDocument(callerContextService);

        // Drawn once per request, here rather than per chunk, so splitting does not raise the chance of selection.
        final boolean reviewSampled = ReviewSampler.isSelected(policy);

        final TextFilterResult textFilterResult;

        // Resolve the splitter whenever splitting is enabled, not only when the input is large enough
        // to split, so an unsupported method fails on the first document rather than the first large one.
        final SplitService splitService = policy.getConfig().getSplitting().isEnabled()
                ? SplitFactory.getSplitService(
                        policy.getConfig().getSplitting().getMethod(),
                        policy.getConfig().getSplitting().getThreshold())
                : null;

        // Do we need to split the input text due to its size?
        if (splitService != null && input.length() >= policy.getConfig().getSplitting().getThreshold()) {

            // Pieces are cut from the input, so a value can be cut at their edges.
            DocumentContextService.beginCutParts(contextService);
            try {

                final int overlap = policy.getConfig().getSplitting().getOverlap();

                // Locating the pieces is what keeps span offsets indexing into the input, so it runs
                // with or without an overlap. Empty when they cannot be located.
                final Optional<List<TextSplit>> located = splitService.splitWithOverlap(input, overlap);

                if (located.isPresent()) {

                    // Filtered pieces cannot be concatenated when they share text, and a seam entity
                    // belongs to neither piece alone. Detect over all pieces, then apply once to the
                    // input, which also preserves its whitespace.
                    final List<Span> identifiedSpans = new LinkedList<>();
                    final List<TextSplit> splits = located.get();

                    for (int i = 0; i < splits.size(); i++) {
                        final TextSplit split = splits.get(i);
                        final List<Span> spans = unstructuredDocumentProcessor.detect(
                                contextService, policy, filters, context, i, split.text());
                        identifiedSpans.addAll(Span.shiftSpans(split.offset(), spans));
                    }

                    // Both pieces find a seam entity; dropping overlapping spans keeps one. The first pass of a call
                    // with a document step only detects.
                    textFilterResult = DocumentContextService.isRecording(contextService)
                            ? unstructuredDocumentProcessor.unchanged(context, 0, input)
                            : unstructuredDocumentProcessor.apply(vectorService, policy, postFilters, context, 0, input, identifiedSpans);

                } else {

                    // Holds all filter responses that will ultimately be combined into a single response.
                    final List<TextFilterResult> filterResponse = new LinkedList<>();

                    // Split the string.
                    final List<String> splits = splitService.split(input);

                    // Process each split.
                    for (int i = 0; i < splits.size(); i++) {
                        final TextFilterResult fr = unstructuredDocumentProcessor.process(contextService, vectorService, policy, filters, postFilters, context, i, splits.get(i));
                        filterResponse.add(fr);
                    }

                    // Combine the results into a single filterResponse object.
                    textFilterResult = TextFilterResult.combine(filterResponse, context, splitService.getSeparator());

                }

            } finally {
                DocumentContextService.endCutParts(contextService);
            }

        } else {

            // Do not split. Process the entire string at once.
            textFilterResult = unstructuredDocumentProcessor.process(contextService, vectorService, policy, filters, postFilters, context, 0, input);

        }

        // Run on the whole output, after any pieces are put back together, so a value across a seam is found.
        final LeftoverCheckResult leftoverCheck = LeftoverChecker.isDue(policy, options)
                && !DocumentContextService.isRecording(contextService)
                ? runLeftoverCheck(() -> leftoverCheck(policy, textFilterResult, options)) : null;

        if (!reviewSampled && leftoverCheck == null) {
            return textFilterResult;
        }

        final TextFilterResult result = new TextFilterResult(textFilterResult.getFilteredText(), textFilterResult.getContext(),
                textFilterResult.getPiece(), textFilterResult.getExplanation(),
                textFilterResult.getIncrementalRedactions(), textFilterResult.getTokens(), reviewSampled, leftoverCheck);
        result.setReplacedRanges(textFilterResult.getReplacedRanges());
        return result;

    }

    // Scans the filtered text, leaving out the replacements the redaction put there.
    private LeftoverCheckResult leftoverCheck(final Policy policy, final TextFilterResult textFilterResult,
                                              final FilterOptions options) throws Exception {

        final String output = textFilterResult.getFilteredText();
        final List<LeftoverFinding> findings = new ArrayList<>();

        for (final Span span : leftoverSpans(policy, leftoverCheckUsing(policy), output)) {
            if (!LeftoverChecker.isInserted(span, textFilterResult.getReplacedRanges())) {
                findings.add(LeftoverChecker.finding(span, output, options));
            }
        }

        return LeftoverCheckResult.performed(findings);

    }

    /**
     * A policy with its filters and post-filters already resolved, for repeated filtering without the
     * per-call policy resolution. Create one with {@link PlainTextFilterService#prepare(Policy)} and
     * reuse it. Like the service itself, it is safe to call concurrently on a shared instance.
     */
    public final class PreparedPolicy {

        private final Policy policy;
        private final List<Filter> filters;
        private final List<PostFilter> postFilters;

        private PreparedPolicy(final Policy policy, final List<Filter> filters, final List<PostFilter> postFilters) {
            this.policy = policy;
            this.filters = filters;
            this.postFilters = postFilters;
        }

        /**
         * Filters text using this prepared policy and the services bound at construction, without
         * re-resolving the policy.
         * @param context The redaction context.
         * @param input The input text.
         * @return A {@link TextFilterResult}.
         * @throws Exception Thrown if the text cannot be filtered.
         */
        public TextFilterResult filter(final String context, final String input) throws Exception {
            return filter(context, input, FilterOptions.defaults());
        }

        /**
         * Filters text using this prepared policy and the services bound at construction, with options for the call.
         * @param context The redaction context.
         * @param input The input text.
         * @param options The {@link FilterOptions} for this call.
         * @return A {@link TextFilterResult}.
         * @throws Exception Thrown if the text cannot be filtered.
         */
        public TextFilterResult filter(final String context, final String input, final FilterOptions options) throws Exception {
            requireBoundServices();
            return PlainTextFilterService.this.filter(policy, defaultContextService, defaultVectorService, filters, postFilters, context, input, options);
        }

        /**
         * Filters text using this prepared policy with a per-call {@link ContextService} and {@link
         * VectorService}.
         * @param contextService The {@link ContextService} for this request.
         * @param vectorService The {@link VectorService} for this request.
         * @param context The redaction context.
         * @param input The input text.
         * @return A {@link TextFilterResult}.
         * @throws Exception Thrown if the text cannot be filtered.
         */
        public TextFilterResult filter(final ContextService contextService, final VectorService vectorService,
                                       final String context, final String input) throws Exception {
            return filter(contextService, vectorService, context, input, FilterOptions.defaults());
        }

        /**
         * Filters text using this prepared policy with a per-call {@link ContextService} and {@link
         * VectorService}, and options for the call.
         * @param contextService The {@link ContextService} for this request.
         * @param vectorService The {@link VectorService} for this request.
         * @param context The redaction context.
         * @param input The input text.
         * @param options The {@link FilterOptions} for this call.
         * @return A {@link TextFilterResult}.
         * @throws Exception Thrown if the text cannot be filtered.
         */
        public TextFilterResult filter(final ContextService contextService, final VectorService vectorService,
                                       final String context, final String input, final FilterOptions options) throws Exception {
            return PlainTextFilterService.this.filter(policy, contextService, vectorService, filters, postFilters, context, input, options);
        }

    }

    @Override
    public byte[] apply(final byte[] input, final List<Span> spans) {

        final String text = new String(input);
        final StringBuilder sb = new StringBuilder(text);

        LOGGER.info("Applying {} spans from the changeset.", spans.size());

        // Page numbers don't matter for plain text, so just loop over all spans.
        // The page number for each will be 0.

        // Sort the spans by start character.
        spans.sort((s1, s2) -> Integer.compare(s2.getCharacterStart(), s1.getCharacterStart()));

        for(final Span span : spans) {

            // Replace the text with the replacement.
            sb.delete(span.getCharacterStart(), span.getCharacterEnd());
            sb.insert(span.getCharacterStart(), span.getReplacement());

        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);

    }

}
