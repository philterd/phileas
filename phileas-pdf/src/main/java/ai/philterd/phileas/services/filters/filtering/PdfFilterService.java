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
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.Explanation;
import ai.philterd.phileas.model.filtering.IncrementalRedaction;
import ai.philterd.phileas.model.filtering.LeftoverCheckResult;
import ai.philterd.phileas.model.filtering.LeftoverFinding;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.RedactedText;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.config.Pdf;
import ai.philterd.phileas.policy.graphical.BoundingBox;
import ai.philterd.phileas.policy.config.LeftoverCheck;
import ai.philterd.phileas.services.LeftoverChecker;
import ai.philterd.phileas.services.ReviewSampler;
import ai.philterd.phileas.services.classes.SurroundingText;
import ai.philterd.phileas.services.classes.TextAbove;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.context.DocumentPasses;
import ai.philterd.phileas.services.disambiguation.SpanDisambiguationServiceFactory;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import ai.philterd.phileas.services.documentprocessors.DocumentProcessor;
import ai.philterd.phileas.services.documentprocessors.UnstructuredDocumentProcessor;
import ai.philterd.phileas.services.filters.postfilters.PostFilter;
import ai.philterd.phileas.services.pdf.PdfAnnotations;
import ai.philterd.phileas.services.pdf.PdfLine;
import ai.philterd.phileas.services.pdf.PdfPagePolicies;
import ai.philterd.phileas.services.pdf.PdfRedactedText;
import ai.philterd.phileas.services.pdf.PdfRedactionOptions;
import ai.philterd.phileas.services.pdf.PdfRedactor;
import ai.philterd.phileas.services.pdf.PdfTextExtractor;
import ai.philterd.phileas.services.tokens.TokenCounter;
import ai.philterd.phileas.services.tokens.WhitespaceTokenCounter;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Implementation of {@link FilterService} that filters PDF documents.
 */
public class PdfFilterService extends BinaryFilterService {

	private static final Logger LOGGER = LogManager.getLogger(PdfFilterService.class);

    private final DocumentProcessor unstructuredDocumentProcessor;
    private final TokenCounter tokenCounter;
    private final int maxPages;
    private final long maxPixelsPerPage;
    private final long maxStreamBytes;

    // Bound at construction for the no-service overload; null for a warm, per-call instance.
    private final ContextService defaultContextService;
    private final VectorService defaultVectorService;

    public PdfFilterService(final PhileasConfiguration phileasConfiguration,
                            final ContextService contextService,
                            final VectorService vectorService,
                            final HttpClient httpClient) {

        this(phileasConfiguration, contextService, vectorService, new SecureRandom(), httpClient);

    }

    public PdfFilterService(final PhileasConfiguration phileasConfiguration,
                            final ContextService contextService,
                            final VectorService vectorService,
                            final SecureRandom random,
                            final HttpClient httpClient) {

        super(phileasConfiguration, random, httpClient);

        LOGGER.info("Initializing PDF filter service.");

        this.maxPages = phileasConfiguration.pdfMaxPages();
        this.maxPixelsPerPage = phileasConfiguration.pdfMaxPixelsPerPage();
        this.maxStreamBytes = phileasConfiguration.pdfMaxStreamBytes();

        this.defaultContextService = contextService;
        this.defaultVectorService = vectorService;

        this.tokenCounter = new WhitespaceTokenCounter();

        this.unstructuredDocumentProcessor = new UnstructuredDocumentProcessor(
                SpanDisambiguationServiceFactory.getSpanDisambiguationService(phileasConfiguration),
                phileasConfiguration.incrementalRedactionsEnabled()
        );

    }

    /** Creates a warm, reusable service whose context and vector services are supplied per call. */
    public PdfFilterService(final PhileasConfiguration phileasConfiguration,
                            final HttpClient httpClient) {

        this(phileasConfiguration, new SecureRandom(), httpClient);

    }

    /** Warm, reusable service using the given thread-safe {@link SecureRandom} for anonymization. */
    public PdfFilterService(final PhileasConfiguration phileasConfiguration,
                            final SecureRandom random,
                            final HttpClient httpClient) {

        super(phileasConfiguration, random, httpClient);

        LOGGER.info("Initializing PDF filter service.");

        this.maxPages = phileasConfiguration.pdfMaxPages();
        this.maxPixelsPerPage = phileasConfiguration.pdfMaxPixelsPerPage();
        this.maxStreamBytes = phileasConfiguration.pdfMaxStreamBytes();

        this.defaultContextService = null;
        this.defaultVectorService = null;

        this.tokenCounter = new WhitespaceTokenCounter();

        this.unstructuredDocumentProcessor = new UnstructuredDocumentProcessor(
                SpanDisambiguationServiceFactory.getSpanDisambiguationService(phileasConfiguration),
                phileasConfiguration.incrementalRedactionsEnabled()
        );

    }

    @Override
    public BinaryDocumentFilterResult filter(final Policy policy, final String context,
                                             final byte[] input, final MimeType outputMimeType) throws Exception {
        requireBoundServices();
        return filter(policy, defaultContextService, defaultVectorService, context, input, outputMimeType);
    }

    // Fails fast when a warm instance is used through an overload that needs construction-bound services.
    private void requireBoundServices() {
        if (defaultContextService == null || defaultVectorService == null) {
            throw new IllegalStateException(
                    "This PdfFilterService was created for per-call context and vector services. "
                            + "Call filter(policy, contextService, vectorService, context, input, outputMimeType) instead, "
                            + "or construct it with a ContextService and VectorService.");
        }
    }

    @Override
    public BinaryDocumentFilterResult filter(final Policy policy, final ContextService contextService,
                                             final VectorService vectorService, final String context,
                                             final byte[] input, final MimeType outputMimeType,
                                             final FilterOptions options) throws Exception {
        return filter(policy, contextService, vectorService, context, input, outputMimeType, null, options);
    }

    /**
     * Filters a PDF with a policy per page set.
     * @param policy The policy for pages not in {@code pagePolicies}. Its {@code config.pdf} settings render the output.
     * @param pagePolicies The policies assigned to page sets, or {@code null} to use {@code policy} for every page.
     * @throws IllegalArgumentException before redaction if a page set extends beyond the document's last page.
     */
    public BinaryDocumentFilterResult filter(final Policy policy, final String context, final byte[] input,
                                             final MimeType outputMimeType, final PdfPagePolicies pagePolicies) throws Exception {
        requireBoundServices();
        return filter(policy, defaultContextService, defaultVectorService, context, input, outputMimeType, pagePolicies);
    }

    /**
     * Filters a PDF with a policy per page set, using the services bound at construction and options for the call.
     * @param policy The policy for pages not in {@code pagePolicies}. Its {@code config.pdf} settings render the
     *               output, and its {@code config.review} settings apply to the document.
     * @param pagePolicies The policies assigned to page sets, or {@code null} to use {@code policy} for every page.
     * @param options The {@link FilterOptions} for this call.
     * @throws IllegalArgumentException before redaction if a page set extends beyond the document's last page.
     */
    public BinaryDocumentFilterResult filter(final Policy policy, final String context, final byte[] input,
                                             final MimeType outputMimeType, final PdfPagePolicies pagePolicies,
                                             final FilterOptions options) throws Exception {
        requireBoundServices();
        return filter(policy, defaultContextService, defaultVectorService, context, input, outputMimeType, pagePolicies, options);
    }

    /**
     * Filters a PDF with a policy per page set. One context and context service are used for the whole document.
     * @param policy The policy for pages not in {@code pagePolicies}. Its {@code config.pdf} settings render the output.
     * @param pagePolicies The policies assigned to page sets, or {@code null} to use {@code policy} for every page.
     * @throws IllegalArgumentException before redaction if a page set extends beyond the document's last page.
     */
    public BinaryDocumentFilterResult filter(final Policy policy, final ContextService contextService,
                                             final VectorService vectorService, final String context,
                                             final byte[] input, final MimeType outputMimeType,
                                             final PdfPagePolicies pagePolicies) throws Exception {
        return filter(policy, contextService, vectorService, context, input, outputMimeType, pagePolicies, FilterOptions.defaults());
    }

    /**
     * Filters a PDF with a policy per page set and options for the call. One context and context service are
     * used for the whole document.
     * @param policy The policy for pages not in {@code pagePolicies}. Its {@code config.pdf} settings render the
     *               output, and its {@code config.review} settings apply to the document.
     * @param pagePolicies The policies assigned to page sets, or {@code null} to use {@code policy} for every page.
     * @param options The {@link FilterOptions} for this call.
     * @throws IllegalArgumentException before redaction if a page set extends beyond the document's last page.
     */
    public BinaryDocumentFilterResult filter(final Policy policy, final ContextService callerContextService,
                                             final VectorService vectorService, final String context,
                                             final byte[] input, final MimeType outputMimeType,
                                             final PdfPagePolicies pagePolicies, final FilterOptions options) throws Exception {

        // In two passes when a policy of the call has a document step.
        final List<Filter> allFilters = new ArrayList<>(filterPolicyLoader.getFiltersForPolicy(policy, filterCache));
        if (pagePolicies != null) {
            for (final PdfPagePolicies.Assignment assignment : pagePolicies.getAssignments()) {
                allFilters.addAll(filterPolicyLoader.getFiltersForPolicy(assignment.policy(), filterCache));
            }
        }

        return DocumentPasses.run(callerContextService, DocumentPasses.stepsOf(allFilters), options, contextService ->
                filterOnce(policy, contextService, vectorService, context, input, outputMimeType, pagePolicies, options));

    }

    // The text extracted from a document, and the extractor, which knows its page count.
    private record Extracted(PdfTextExtractor extractor, List<PdfLine> lines) {
    }

    private BinaryDocumentFilterResult filterOnce(final Policy policy, final ContextService callerContextService,
                                                  final VectorService vectorService, final String context,
                                                  final byte[] input, final MimeType outputMimeType,
                                                  final PdfPagePolicies pagePolicies, final FilterOptions options) throws Exception {

        // One map of DOCUMENT-scoped replacements for the whole call, apart from the caller's context.
        final ContextService contextService = DocumentContextService.forDocument(callerContextService);
        // The first pass of a call with a document step only detects, and renders nothing.
        final boolean recording = DocumentContextService.isRecording(contextService);

        // One draw for the document, with the policy that also sets its rendering, not one per page or page policy.
        final boolean reviewSampled = ReviewSampler.isSelected(policy);

        final List<IncrementalRedaction> incrementalRedactions = new ArrayList<>();

        // Get the lines of text from the PDF file, once for both passes of a call with a document step.
        final Extracted extracted = DocumentContextService.reuseAcrossPasses(contextService, ByteBuffer.wrap(input), () -> {
            final PdfTextExtractor extractor = new PdfTextExtractor(maxPages, maxPixelsPerPage, maxStreamBytes);
            // An ArrayList, since lines are read by index, and the extractor's list is linked.
            return new Extracted(extractor, new ArrayList<>(extractor.getLines(input)));
        });
        final PdfTextExtractor pdfTextExtractor = extracted.extractor();
        final List<PdfLine> pdfLines = extracted.lines();

        if (pagePolicies != null) {
            pagePolicies.validate(pdfTextExtractor.getPageCount());
        }

        // A list of identified spans whose start/end are relative to the whole document.
        final Set<Span> nonRelativeSpans = new LinkedHashSet<>();

        // Track the document offset.
        int offset = 0;

        // Track the line number.
        int lineNumber = 1;

        // The filters and post-filters of each policy, keyed by its assignment (null for the default). All are
        // loaded before any text is filtered, so an invalid policy fails even on a document with no text.
        final Map<PdfPagePolicies.Assignment, List<Filter>> filtersByAssignment = new IdentityHashMap<>();
        final Map<PdfPagePolicies.Assignment, List<PostFilter>> postFiltersByAssignment = new IdentityHashMap<>();
        filtersByAssignment.put(null, filterPolicyLoader.getFiltersForPolicy(policy, filterCache));
        postFiltersByAssignment.put(null, getPostFiltersForPolicy(policy));
        if (pagePolicies != null) {
            for (final PdfPagePolicies.Assignment assignment : pagePolicies.getAssignments()) {
                filtersByAssignment.put(assignment, filterPolicyLoader.getFiltersForPolicy(assignment.policy(), filterCache));
                postFiltersByAssignment.put(assignment, getPostFiltersForPolicy(assignment.policy()));
            }
        }

        long tokens = 0;

        final boolean textOutput = options != null && options.isTextOutput();
        final PdfRedactedText redactedText = textOutput ? new PdfRedactedText(pdfTextExtractor.getPageCount()) : null;
        final Map<Integer, List<BoundingBox>> boxesByPage = new HashMap<>();

        if (textOutput) {
            // A page whose policy has no filters is not scanned, so its text is left out rather than returned as is.
            for (int page = 0; page < pdfTextExtractor.getPageCount(); page++) {
                final PdfPagePolicies.Assignment assignment = pagePolicies == null ? null : pagePolicies.assignmentFor(page + 1);
                if (filtersByAssignment.get(assignment).isEmpty()) {
                    redactedText.notScanned(page);
                }
            }
            for (final BoundingBox box : boundingBoxes(policy, pagePolicies)) {
                boxesByPage.computeIfAbsent(box.getPage() - 1, k -> new ArrayList<>()).add(box);
            }
        }

        // Each line's result and spans, with offsets into the line; null for a line whose policy has no filters.
        final List<TextFilterResult> lineResults = new ArrayList<>(pdfLines.size());
        final List<List<Span>> lineSpans = new ArrayList<>(pdfLines.size());

        // Lines a wrapped value reaches, set by the pairs.
        final boolean[] wrapped = new boolean[pdfLines.size()];

        // Each line's column, which the classes of its values are decided from.
        final Columns columns = Columns.of(pdfLines);

        // Lines, and lines detected in pairs, are cut from the page's text, so a value can be cut at their edges.
        DocumentContextService.beginCutParts(contextService);
        try {

            // Process each line looking for sensitive information in each line.
            for (int index = 0; index < pdfLines.size(); index++) {

                final PdfLine pdfLine = pdfLines.get(index);

                final PdfPagePolicies.Assignment assignment = assignmentFor(pagePolicies, pdfLine);
                final Policy linePolicy = assignment == null ? policy : assignment.policy();

                final List<Filter> filters = filtersByAssignment.get(assignment);

                // A policy may have no filters, only bounding boxes, so there is nothing to look for in its text.
                if (filters.isEmpty()) {
                    lineResults.add(null);
                    lineSpans.add(null);
                    continue;
                }

                final int piece = 0;
                tokens += tokenCounter.countTokens(pdfLine.getText());

                // Process the text.
                final String lineText = pdfLine.getText();
                final int line = index;
                final TextFilterResult textFilterResult = TextAbove.of(lineText,
                        (start, end, label) -> PdfLine.isDirectlyOver(pdfLines, line, start, end, label),
                        () -> columns.around(line, lineText, () ->
                                unstructuredDocumentProcessor.process(contextService, vectorService, linePolicy, filters,
                                        postFiltersByAssignment.get(assignment), context, piece, lineText)));

                // Add the incremental redactions to the list.
                incrementalRedactions.addAll(textFilterResult.getIncrementalRedactions());

                lineResults.add(textFilterResult);
                lineSpans.add(new ArrayList<>(textFilterResult.getExplanation().appliedSpans()));

            }

            // A value that wraps onto the line below is found by filtering each line together with that line.
            for (int above = 0; above < pdfLines.size(); above++) {

                final int below = columns.below[above];
                if (below < 0 || lineResults.get(above) == null || lineResults.get(below) == null) {
                    continue;
                }

                final PdfPagePolicies.Assignment assignment = assignmentFor(pagePolicies, pdfLines.get(above));
                final String aboveText = pdfLines.get(above).getText();
                final String belowText = pdfLines.get(below).getText();

                // In the column, the pair is at the line above's offset, so a value in it is decided as on its line.
                final String pairText = aboveText + "\n" + belowText;
                final TextFilterResult joined = columns.aroundPair(above, below, pairText, () ->
                        unstructuredDocumentProcessor.process(contextService, vectorService,
                                assignment == null ? policy : assignment.policy(), filtersByAssignment.get(assignment),
                                postFiltersByAssignment.get(assignment), context, 0, pairText));

                // Only a value with text on both lines is new; the rest was found line by line.
                for (final Span span : joined.getExplanation().appliedSpans()) {
                    final int belowEnd = span.getCharacterEnd() - aboveText.length() - 1;
                    if (span.getCharacterStart() < aboveText.length() && belowEnd > 0
                            && !aboveText.substring(span.getCharacterStart()).isBlank()
                            && !belowText.substring(0, belowEnd).isBlank()) {
                        addPart(lineSpans.get(above), aboveText, span, span.getCharacterStart(), aboveText.length(),
                                span.getReplacement());
                        addPart(lineSpans.get(below), belowText, span, 0, belowEnd, "");
                        wrapped[above] = true;
                        wrapped[below] = true;
                    }
                }

            }

        } finally {
            DocumentContextService.endCutParts(contextService);
        }

        // What annotations and form fields store is filtered whole, after the lines, which hold what they draw.
        final List<PdfAnnotations.StoredText> storedTexts = pdfTextExtractor.getAnnotationTexts();
        final List<List<Span>> storedSpans = new ArrayList<>(storedTexts.size());
        for (final PdfAnnotations.StoredText stored : storedTexts) {

            final PdfPagePolicies.Assignment assignment = assignmentFor(pagePolicies, stored);
            final List<Filter> filters = filtersByAssignment.get(assignment);

            if (filters.isEmpty()) {
                storedSpans.add(List.of());
                continue;
            }

            tokens += tokenCounter.countTokens(stored.text());

            final TextFilterResult result = unstructuredDocumentProcessor.process(contextService, vectorService,
                    assignment == null ? policy : assignment.policy(), filters, postFiltersByAssignment.get(assignment),
                    context, 0, stored.text());

            incrementalRedactions.addAll(result.getIncrementalRedactions());
            storedSpans.add(result.getExplanation().appliedSpans().stream()
                    .filter(span -> !isFoundWhereDrawn(span, stored, pdfLines, lineSpans)).toList());

        }

        if (recording) {
            // The metadata is filtered as text output does, so its parts are detected too.
            if (textOutput && options.isTextMetadata()) {
                redactMetadata(policy, filtersByAssignment.get(null), postFiltersByAssignment.get(null),
                        contextService, vectorService, context, pdfTextExtractor, redactedText, incrementalRedactions);
            }
            return BinaryDocumentFilterResult.detectedOnly(input, context);
        }

        for (int index = 0; index < pdfLines.size(); index++) {

            final PdfLine pdfLine = pdfLines.get(index);
            final PdfPagePolicies.Assignment assignment = assignmentFor(pagePolicies, pdfLine);
            final TextFilterResult textFilterResult = lineResults.get(index);

            if (textFilterResult != null) {

                // Before the spans are moved to document offsets below. Text under a bounding box is left out.
                if (textOutput) {
                    final boolean[] covered = pdfLine.coveredBy(boxesByPage.getOrDefault(pdfLine.getPageNumber(), List.of()));
                    // A line a wrapped value reaches is rebuilt from its spans, since its filtered text lacks the value.
                    final PdfRedactedText.Line line = wrapped[index]
                            ? PdfRedactedText.redactLine(pdfLine.getText(), null, List.of(), lineSpans.get(index),
                                    covered == null ? new boolean[pdfLine.getText().length()] : covered)
                            : PdfRedactedText.redactLine(pdfLine.getText(), textFilterResult.getFilteredText(),
                                    textFilterResult.getReplacedRanges(), textFilterResult.getExplanation().appliedSpans(),
                                    covered);
                    redactedText.addLine(pdfLine.getPageNumber(), lineNumber, !pdfLine.getText().isBlank(), line);
                }

                for (final Span span : lineSpans.get(index)) {

                    final int characterStart = span.getCharacterStart() + offset;
                    final int characterEnd = span.getCharacterEnd() + offset;

                    span.setCharacterStart(characterStart);
                    span.setCharacterEnd(characterEnd);
                    span.setLineNumber(lineNumber);
                    span.setPageNumber(pdfLine.getPageNumber());
                    span.setLineHash(pdfLine.getLineHash());

                    if (pagePolicies != null) {
                        span.setPageAssignment(assignment == null ? PdfPagePolicies.DEFAULT_ASSIGNMENT : assignment.label());
                    }

                    nonRelativeSpans.add(span);

                }

            }

            lineNumber++;
            offset += pdfLine.getText().length();

        }

        for (int index = 0; index < storedTexts.size(); index++) {

            final PdfAnnotations.StoredText stored = storedTexts.get(index);
            final PdfPagePolicies.Assignment assignment = assignmentFor(pagePolicies, stored);

            for (final Span span : storedSpans.get(index)) {

                span.setCharacterStart(span.getCharacterStart() + offset);
                span.setCharacterEnd(span.getCharacterEnd() + offset);
                span.setLineNumber(lineNumber);
                // A field on no page is reported on the first.
                span.setPageNumber(Math.max(stored.pageNumber(), 0));
                span.setLineHash(stored.getLineHash());

                if (pagePolicies != null) {
                    span.setPageAssignment(assignment == null ? PdfPagePolicies.DEFAULT_ASSIGNMENT : assignment.label());
                }

                nonRelativeSpans.add(span);

            }

            lineNumber++;
            offset += stored.text().length();

        }

        final List<Span> spansList = new ArrayList<>(nonRelativeSpans);

        if (textOutput) {

            if (options.isTextMetadata()) {
                tokens += redactMetadata(policy, filtersByAssignment.get(null), postFiltersByAssignment.get(null),
                        contextService, vectorService, context, pdfTextExtractor, redactedText, incrementalRedactions);
            }

            // The document is not rendered: the text is the output.
            final RedactedText text = redactedText.build();

            final LeftoverCheckResult leftoverCheck = LeftoverChecker.isDue(policy, options)
                    ? runLeftoverCheck(() -> textLeftoverCheck(policy, pagePolicies, redactedText, options)) : null;

            return new BinaryDocumentFilterResult(null, text, context, new Explanation(spansList, spansList), tokens,
                    incrementalRedactions, reviewSampled, leftoverCheck, null);

        }

        // Load the PDF config from the policy and apply to the PdfRedactionOptions that are used when
        // generating the new PDF document from the result of the redaction
        final PdfRedactionOptions pdfRedactionOptions = redactionOptions(policy.getConfig().getPdf());

        final byte[] redacted = render(policy, boundingBoxes(policy, pagePolicies), spansList, pdfRedactionOptions,
                input, outputMimeType);

        // TODO: The identified vs the applied will actually be different
        // but we are setting the same here. Fix this at some point.
        final Explanation explanation = new Explanation(spansList, spansList);

        final LeftoverCheckResult leftoverCheck = LeftoverChecker.isDue(policy, options)
                ? runLeftoverCheck(() -> leftoverCheck(policy, pagePolicies, redacted, outputMimeType, options)) : null;

        return new BinaryDocumentFilterResult(redacted, context, explanation, tokens, incrementalRedactions,
                reviewSampled, leftoverCheck);

    }

    /*
     * Scans the text of the redacted PDF line by line, as the redaction does, each line with the check built from
     * its page's policy. A page with a redaction is flattened to an image, so only pages kept as they were have
     * text to read, and none of it was inserted by the redaction. An output with no text at all is reported as
     * not checked.
     */
    private LeftoverCheckResult leftoverCheck(final Policy policy, final PdfPagePolicies pagePolicies,
                                              final byte[] redacted, final MimeType outputMimeType,
                                              final FilterOptions options) throws Exception {

        if (outputMimeType != MimeType.APPLICATION_PDF) {
            return LeftoverCheckResult.notPerformed(LeftoverCheckResult.Reason.UNREADABLE_OUTPUT);
        }

        final List<PdfLine> lines = new PdfTextExtractor(maxPages, maxPixelsPerPage, maxStreamBytes).getLines(redacted);

        if (lines.stream().allMatch(line -> line.getText().isBlank())) {
            return LeftoverCheckResult.notPerformed(LeftoverCheckResult.Reason.UNREADABLE_OUTPUT);
        }

        // The document's policy decides what the check uses on every page.
        final LeftoverCheck.Using using = leftoverCheckUsing(policy);

        final List<LeftoverFinding> findings = new ArrayList<>();
        int offset = 0;
        int lineNumber = 1;

        for (final PdfLine line : lines) {

            final PdfPagePolicies.Assignment assignment =
                    pagePolicies == null ? null : pagePolicies.assignmentFor(line.getPageNumber() + 1);
            final Policy linePolicy = assignment == null ? policy : assignment.policy();

            for (final Span span : leftoverSpans(linePolicy, using, line.getText())) {
                final LeftoverFinding finding = LeftoverChecker.finding(span, line.getText(), options,
                        line.getPageNumber(), lineNumber, 0);
                findings.add(new LeftoverFinding(finding.getFilterType(), finding.getClassification(),
                        finding.getCharacterStart() + offset, finding.getCharacterEnd() + offset,
                        finding.getConfidence(), finding.getPageNumber(), finding.getLineNumber(), 0,
                        finding.getMatchedText()));
            }

            lineNumber++;
            offset += line.getText().length();

        }

        return LeftoverCheckResult.performed(findings);

    }

    /**
     * Writes the redacted document. A call for text output does not call it.
     * @param policy The policy whose {@code config.pdf} settings render the output.
     * @param boundingBoxes The bounding boxes to draw.
     * @param spans The spans to redact.
     * @param pdfRedactionOptions The rendering options.
     * @param input The input document.
     * @param outputMimeType The output {@link MimeType}.
     * @return The redacted document.
     * @throws Exception Thrown if the document cannot be written.
     */
    protected byte[] render(final Policy policy, final List<BoundingBox> boundingBoxes, final List<Span> spans,
                            final PdfRedactionOptions pdfRedactionOptions, final byte[] input,
                            final MimeType outputMimeType) throws Exception {
        return new PdfRedactor(policy, boundingBoxes, spans, pdfRedactionOptions).process(input, outputMimeType);
    }

    /*
     * Redacts the document information entries, as "key: value" lines, with the document's policy, and sets them as
     * the metadata segment. Their spans are not added to the explanation, since they are not in a page.
     * Returns the tokens counted.
     */
    private long redactMetadata(final Policy policy, final List<Filter> filters, final List<PostFilter> postFilters,
                                final ContextService contextService, final VectorService vectorService,
                                final String context, final PdfTextExtractor extractor,
                                final PdfRedactedText redactedText,
                                final List<IncrementalRedaction> incrementalRedactions) throws Exception {

        if (filters.isEmpty()) {
            redactedText.metadataNotScanned();
            return 0;
        }

        final List<String> lines = new ArrayList<>();
        for (final Map.Entry<String, String> entry : extractor.getDocumentInformation().entrySet()) {
            // One line per entry, so a value's line breaks become spaces.
            lines.add(entry.getKey() + ": " + entry.getValue().replaceAll("\\R", " "));
        }
        final String metadata = String.join(PdfRedactedText.LINE_SEPARATOR, lines);

        if (metadata.isEmpty()) {
            redactedText.setMetadata(new PdfRedactedText.Line("", List.of()));
            return 0;
        }

        final TextFilterResult result = unstructuredDocumentProcessor.process(contextService, vectorService, policy,
                filters, postFilters, context, 0, metadata);
        incrementalRedactions.addAll(result.getIncrementalRedactions());
        redactedText.setMetadata(new PdfRedactedText.Line(result.getFilteredText(), result.getReplacedRanges()));

        return tokenCounter.countTokens(metadata);

    }

    /*
     * Scans the text output, each page's text whole with the check built from its page's policy and the metadata
     * with the document's, leaving out what the redaction inserted. A finding's offsets are into its segment.
     */
    private LeftoverCheckResult textLeftoverCheck(final Policy policy, final PdfPagePolicies pagePolicies,
                                                  final PdfRedactedText redactedText,
                                                  final FilterOptions options) throws Exception {

        final List<PdfRedactedText.Part> parts = redactedText.parts();

        if (parts.isEmpty()) {
            return LeftoverCheckResult.notPerformed(LeftoverCheckResult.Reason.UNREADABLE_OUTPUT);
        }

        final LeftoverCheck.Using using = leftoverCheckUsing(policy);
        final List<LeftoverFinding> findings = new ArrayList<>();

        for (final PdfRedactedText.Part part : parts) {

            final PdfPagePolicies.Assignment assignment = pagePolicies == null || part.pageNumber() < 0
                    ? null : pagePolicies.assignmentFor(part.pageNumber() + 1);
            final Policy partPolicy = assignment == null ? policy : assignment.policy();

            for (final Span span : leftoverSpans(partPolicy, using, part.text())) {
                if (!LeftoverChecker.isInserted(span, part.replacedRanges())) {
                    findings.add(LeftoverChecker.finding(span, part.text(), options, Math.max(part.pageNumber(), 0),
                            part.lineNumberAt(span.getCharacterStart()), 0).inSegment(part.label()));
                }
            }

        }

        return LeftoverCheckResult.performed(findings);

    }

    /*
     * The columns of a document's lines: each line linked to the line under it (PdfLine.lineUnder), across paragraph
     * breaks, and each chain of two or more lines joined with a line break, or with a blank line across a paragraph
     * break (where PdfLine.lineBelow, which a value can wrap across, finds no line). A line is filtered alone, as are
     * the pairs a value can wrap across, but the classes of its values are decided from its column, so a cue word in
     * the paragraph above counts as in plain text. A line that two lines are above stays with the one a value can wrap
     * from, and otherwise with the first.
     *
     * A value found only after a cue word looks for it on its page instead, in the lines before its own, in the order
     * they are read. In a form, a label is often not in the column of its value.
     */
    private static final class Columns {

        // The line below each line that a value can wrap onto, or -1.
        private final int[] below;
        // The line under each line in its column, or -1.
        private final int[] under;
        // Each line's column, or null for a line with none, and where the line starts in it.
        private final String[] text;
        private final int[] offset;
        // Whether a line's column continues to the line below it.
        private final boolean[] linked;
        // The text of each line's page, its lines joined with line breaks, and where the line starts in it.
        private final String[] page;
        private final int[] pageOffset;

        private Columns(final int lines) {
            this.below = new int[lines];
            this.under = new int[lines];
            this.text = new String[lines];
            this.offset = new int[lines];
            this.linked = new boolean[lines];
            this.page = new String[lines];
            this.pageOffset = new int[lines];
        }

        static Columns of(final List<PdfLine> lines) {

            final Columns columns = new Columns(lines.size());
            final boolean[] hasAbove = new boolean[lines.size()];

            for (int index = 0; index < lines.size(); index++) {
                columns.below[index] = PdfLine.lineBelow(lines, index);
                columns.under[index] = PdfLine.lineUnder(lines, index);
            }

            // The lines a value can wrap across first, so a line farther up, such as in another column, cannot take
            // the line under one right above it. lineUnder finds the line lineBelow does, where lineBelow finds one.
            for (final boolean wrapping : new boolean[]{true, false}) {
                for (int index = 0; index < lines.size(); index++) {
                    final int under = columns.under[index];
                    if (!columns.linked[index] && under >= 0 && !hasAbove[under]
                            && (columns.below[index] == under) == wrapping) {
                        hasAbove[under] = true;
                        columns.linked[index] = true;
                    }
                }
            }

            for (int start = 0; start < lines.size(); start++) {
                if (hasAbove[start] || !columns.linked[start]) {
                    continue;
                }
                final StringBuilder column = new StringBuilder();
                final List<Integer> members = new ArrayList<>();
                for (int index = start, previous = -1; ; previous = index, index = columns.under[index]) {
                    if (previous >= 0) {
                        // A blank line across a paragraph break, as plain text has.
                        column.append(columns.below[previous] == index ? "\n" : "\n\n");
                    }
                    columns.offset[index] = column.length();
                    column.append(lines.get(index).getText());
                    members.add(index);
                    if (!columns.linked[index]) {
                        break;
                    }
                }
                final String joined = column.toString();
                for (final int member : members) {
                    columns.text[member] = joined;
                }
            }

            columns.readPages(lines);

            return columns;

        }

        // Joins the lines of each page.
        private void readPages(final List<PdfLine> lines) {

            int start = 0;

            while (start < lines.size()) {
                final int pageNumber = lines.get(start).getPageNumber();
                final StringBuilder joined = new StringBuilder();
                int end = start;
                while (end < lines.size() && lines.get(end).getPageNumber() == pageNumber) {
                    pageOffset[end] = joined.length();
                    joined.append(lines.get(end).getText()).append('\n');
                    end++;
                }
                Arrays.fill(page, start, end, joined.toString());
                start = end;
            }

        }

        // Filters a line with its column around it and its page before it.
        <T> T around(final int line, final String lineText, final Callable<T> call) throws Exception {
            return text[line] == null
                    ? SurroundingText.around(lineText, lineText, 0, page[line], pageOffset[line], call)
                    : SurroundingText.around(lineText, text[line], offset[line], page[line], pageOffset[line], call);
        }

        // Filters a pair of lines with their column around them, when the pair is in one, and the page before the first.
        <T> T aroundPair(final int above, final int below, final String pairText, final Callable<T> call)
                throws Exception {
            return linked[above] && under[above] == below
                    ? SurroundingText.around(pairText, text[above], offset[above], page[above], pageOffset[above], call)
                    : SurroundingText.around(pairText, pairText, 0, page[above], pageOffset[above], call);
        }

    }

    // The page policy assigned to a line's page, or null for the default. Line pages count from 0; page sets from 1.
    private static PdfPagePolicies.Assignment assignmentFor(final PdfPagePolicies pagePolicies, final PdfLine line) {
        return pagePolicies == null ? null : pagePolicies.assignmentFor(line.getPageNumber() + 1);
    }

    // The policy for a form field on no page is the default.
    private static PdfPagePolicies.Assignment assignmentFor(final PdfPagePolicies pagePolicies,
                                                            final PdfAnnotations.StoredText stored) {
        return pagePolicies == null || stored.pageNumber() < 0 ? null : pagePolicies.assignmentFor(stored.pageNumber() + 1);
    }

    /*
     * Whether a value found in what an annotation stores was also found in what it draws. It then has a box of its own,
     * and is not reported twice.
     */
    private static boolean isFoundWhereDrawn(final Span span, final PdfAnnotations.StoredText stored,
                                             final List<PdfLine> lines, final List<List<Span>> lineSpans) {

        if (stored.rectangle() == null) {
            return false;
        }

        final BoundingBox area = new BoundingBox();
        area.setX(stored.rectangle().getLowerLeftX());
        area.setY(stored.rectangle().getLowerLeftY());
        area.setW(stored.rectangle().getWidth());
        area.setH(stored.rectangle().getHeight());

        final String value = span.getText().replaceAll("\\s", "");

        for (int index = 0; index < lines.size(); index++) {
            final PdfLine line = lines.get(index);
            if (line.getPageNumber() != stored.pageNumber() || lineSpans.get(index) == null || lineSpans.get(index).isEmpty()) {
                continue;
            }
            final boolean[] covered = line.coveredBy(List.of(area));
            for (final Span found : lineSpans.get(index)) {
                if (covered != null && covered[found.getCharacterStart()] && found.getFilterType() == span.getFilterType()
                        && found.getText().replaceAll("\\s", "").equals(value)) {
                    return true;
                }
            }
        }

        return false;

    }

    /*
     * Adds the part of a value that wraps across a line break that lies on one of the two lines. Any span already
     * found on the line that overlaps the part is folded into it, so the part covers both and none is left visible.
     */
    private static void addPart(final List<Span> spans, final String line, final Span wrapped, final int start,
                                final int end, final String replacement) {

        int from = start;
        int to = end;

        boolean folded = true;
        while (folded) {
            folded = false;
            final Iterator<Span> iterator = spans.iterator();
            while (iterator.hasNext()) {
                final Span span = iterator.next();
                if (span.getCharacterStart() < to && span.getCharacterEnd() > from) {
                    from = Math.min(from, span.getCharacterStart());
                    to = Math.max(to, span.getCharacterEnd());
                    iterator.remove();
                    folded = true;
                }
            }
        }

        final Span part = wrapped.copy();
        part.setCharacterStart(from);
        part.setCharacterEnd(to);
        part.setText(line.substring(from, to));
        part.setReplacement(replacement);

        spans.add(part);
        spans.sort(Comparator.comparingInt(Span::getCharacterStart));

    }

    // Each policy's bounding boxes on the pages that policy applies to.
    private static List<BoundingBox> boundingBoxes(final Policy policy, final PdfPagePolicies pagePolicies) {

        if (pagePolicies == null) {
            return policy.getGraphical().getBoundingBoxes();
        }

        final List<BoundingBox> boxes = new ArrayList<>();

        for (final BoundingBox box : policy.getGraphical().getBoundingBoxes()) {
            if (pagePolicies.assignmentFor(box.getPage()) == null) {
                boxes.add(box);
            }
        }

        for (final PdfPagePolicies.Assignment assignment : pagePolicies.getAssignments()) {
            for (final BoundingBox box : assignment.policy().getGraphical().getBoundingBoxes()) {
                if (assignment.contains(box.getPage())) {
                    boxes.add(box);
                }
            }
        }

        return boxes;

    }

    private PdfRedactionOptions redactionOptions(final Pdf policyPdfConfig) {
        final PdfRedactionOptions pdfRedactionOptions = new PdfRedactionOptions(
                policyPdfConfig.getDpi(),
                policyPdfConfig.getCompressionQuality(),
                policyPdfConfig.getPreserveUnredactedPages()
        );
        pdfRedactionOptions.setMaxPages(maxPages);
        pdfRedactionOptions.setMaxPixelsPerPage(maxPixelsPerPage);
        pdfRedactionOptions.setMaxStreamBytes(maxStreamBytes);
        return pdfRedactionOptions;
    }

    @Override
    public byte[] apply(final Policy policy, final byte[] input, final List<Span> spans, final MimeType outputMimeType) throws Exception {
        return apply(policy, input, spans, outputMimeType, null);
    }

    /**
     * Applies spans to a PDF, drawing each policy's bounding boxes only on the pages assigned to it.
     * @param policy The policy for pages not in {@code pagePolicies}. Its {@code config.pdf} settings render the output.
     * @param pagePolicies The policies assigned to page sets, or {@code null} to use {@code policy} for every page.
     */
    public byte[] apply(final Policy policy, final byte[] input, final List<Span> spans, final MimeType outputMimeType,
                        final PdfPagePolicies pagePolicies) throws Exception {

        // Load the PDF config from the policy and apply to the PdfRedactionOptions that are used when
        // generating the new PDF document from the result of the redaction
        final PdfRedactionOptions pdfRedactionOptions = redactionOptions(policy.getConfig().getPdf());

        // Redact those terms in the document along with any bounding boxes identified in the policy.
        final PdfRedactor redacter = new PdfRedactor(policy, boundingBoxes(policy, pagePolicies), spans, pdfRedactionOptions);
        return redacter.process(input, outputMimeType);

    }

}
