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
package ai.philterd.phileas.services.ooxml;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.OoxmlFilterService;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import com.google.gson.Gson;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * With a document step, each worksheet row is a unit of its own, and a cell's replacement reads its row's unit;
 * a Word or Excel document detects no more than without one.
 */
class OfficeDocumentStepTest {

    @Test
    void eachRowIsAUnit() throws Exception {

        final List<List<String>> units = new ArrayList<>();
        final DocumentStep step = unit -> {
            units.add(unit.spans().stream().map(Span::getText).toList());
            unit.put("row", unit.spans().size());
        };

        final List<Object> seen = new ArrayList<>();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }

            @Override
            public Replacement getReplacement(final ContextService contextService, final String label, final String context,
                                              final String token, final String[] window, final Crypto crypto, final FPE fpe,
                                              final AnonymizationService anonymizationService,
                                              final FilterPattern filterPattern) throws Exception {
                final DocumentUnit unit = DocumentContextService.currentUnit(contextService);
                seen.add(unit == null ? null : unit.get("row"));
                return super.getReplacement(contextService, label, context, token, window, crypto, fpe,
                        anonymizationService, filterPattern);
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);

        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{}}}", Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final byte[] workbook = OoxmlTestFixtures.xlsx(List.of(
                new String[]{"name", "ssn", "other"},
                new String[]{"A", "123-45-6789", "234-56-7890"},
                new String[]{"B", "345-67-8901", ""}));

        final BinaryDocumentFilterResult result = new OoxmlFilterService(new PhileasConfiguration(new Properties()), null)
                .filter(policy, new DefaultContextService(), new InMemoryVectorService(), "ctx", workbook,
                        MimeType.APPLICATION_XLSX, FilterOptions.defaults());

        // The whole call, then each of the three rows.
        Assertions.assertEquals(List.of(List.of(), List.of(), List.of("123-45-6789", "234-56-7890"),
                List.of("345-67-8901")), units);

        // Each replacement saw its own row's unit.
        Assertions.assertEquals(List.of(2, 2, 1), seen);
        Assertions.assertEquals(3, result.getExplanation().appliedSpans().size());

    }

    @Test
    void aWorkbooksContentOutsideCellsBelongsToNoUnit() throws Exception {

        final List<List<String>> units = new ArrayList<>();
        final DocumentStep step = unit -> {
            units.add(unit.spans().stream().map(Span::getText).toList());
            unit.put("row", unit.spans().stream().map(Span::getText).toList());
        };

        // Each value replaced, with what its unit's step stored, or "none" outside any unit.
        final Map<String, Object> seen = new LinkedHashMap<>();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }

            @Override
            public Replacement getReplacement(final ContextService contextService, final String label, final String context,
                                              final String token, final String[] window, final Crypto crypto, final FPE fpe,
                                              final AnonymizationService anonymizationService,
                                              final FilterPattern filterPattern) throws Exception {
                final DocumentUnit unit = DocumentContextService.currentUnit(contextService);
                seen.put(token, unit == null ? "none" : unit.get("row"));
                return super.getReplacement(contextService, label, context, token, window, crypto, fpe,
                        anonymizationService, filterPattern);
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);

        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{}}}", Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final byte[] workbook = SpreadsheetDocs.createXlsxWithLegacyComment(List.of(
                new String[]{"name", "ssn"},
                new String[]{"A", "123-45-6789"}), "A1", "Check 234-56-7890.");

        final BinaryDocumentFilterResult result = new OoxmlFilterService(new PhileasConfiguration(new Properties()), null)
                .filter(policy, new DefaultContextService(), new InMemoryVectorService(), "ctx", workbook,
                        MimeType.APPLICATION_XLSX, FilterOptions.defaults());

        // The whole call, then the two rows; the comment is in none of them.
        Assertions.assertEquals(List.of(List.of(), List.of(), List.of("123-45-6789")), units);

        // The cell's value saw its row; the comment's saw no unit, and was still replaced.
        Assertions.assertEquals(Map.of("123-45-6789", List.of("123-45-6789"), "234-56-7890", "none"), seen);
        Assertions.assertEquals(2, result.getExplanation().appliedSpans().size());

    }

    @Test
    void anEmbeddedWorkbookIsDetectedWithItsDocumentAndTheStepRunsOnce() throws Exception {

        final byte[] document = OoxmlTestFixtures.docxWithEmbeddedXlsx("Ada 123-45-6789.", OoxmlTestFixtures.xlsx(List.of(
                new String[]{"name", "ssn"}, new String[]{"Bo", "234-56-7890"})));

        final List<List<String>> units = new ArrayList<>();
        final DocumentStep step = unit -> units.add(unit.spans().stream().map(Span::getText).toList());
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);
        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{}}}", Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        new OoxmlFilterService(new PhileasConfiguration(new Properties()), null).filter(policy,
                new DefaultContextService(), new InMemoryVectorService(), "ctx", document, MimeType.APPLICATION_DOCX,
                FilterOptions.defaults());

        // The document, then the embedded workbook's header row and data row, each its own unit.
        Assertions.assertEquals(List.of(List.of("123-45-6789"), List.of(), List.of("234-56-7890")), units);

        // A paragraph and four cells.
        assertNoMoreDetections(null, 5, (httpClient, phEyePolicy) ->
                new OoxmlFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(phEyePolicy, new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", document, MimeType.APPLICATION_DOCX, FilterOptions.defaults()));

    }

    /** Answers every PhEye request with no spans, and counts the detection requests, which are posts. */
    private static HttpClient countingPhEye(final AtomicInteger detections) throws Exception {
        final HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.execute(any(), ArgumentMatchers.<HttpClientResponseHandler<String>>any())).thenAnswer(invocation -> {
            if (invocation.getArgument(0) instanceof HttpPost) {
                detections.incrementAndGet();
            }
            final HttpClientResponseHandler<String> handler = invocation.getArgument(1);
            final ClassicHttpResponse response = mock(ClassicHttpResponse.class);
            when(response.getCode()).thenReturn(200);
            when(response.getEntity()).thenReturn(new StringEntity("[]"));
            return handler.handleResponse(response);
        });
        return httpClient;
    }

    /** A policy with SSNs and a PhEye detector, and with a document step on the SSN strategy if units is given. */
    private static Policy phEyePolicy(final String config, final List<DocumentUnit> units) {
        final Policy policy = new Gson().fromJson("{\"identifiers\": {\"ssn\": {\"ssnFilterStrategies\": [{\"strategy\": \"REDACT\"}]}, "
                + "\"pheyes\": [{\"phEyeConfiguration\": {\"endpoint\": \"http://localhost:18080\", \"labels\": [\"Person\"]}}]}"
                + (config == null ? "" : ", \"config\": " + config) + "}", Policy.class);
        if (units != null) {
            final SsnFilterStrategy strategy = new SsnFilterStrategy() {
                @Override
                public DocumentStep getDocumentStep() {
                    return units::add;
                }
            };
            strategy.setStrategy(SsnFilterStrategy.REDACT);
            policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));
        }
        return policy;
    }

    @FunctionalInterface
    private interface Call {
        void run(HttpClient httpClient, Policy policy) throws Exception;
    }

    /**
     * Requires a call without a document step to make the given number of detection requests, one for each part, as
     * a single pass does, and a call with one to make as many: the second pass reuses the first pass's detections.
     */
    private static void assertNoMoreDetections(final String config, final int parts, final Call call) throws Exception {

        final AtomicInteger without = new AtomicInteger();
        call.run(countingPhEye(without), phEyePolicy(config, null));

        final AtomicInteger with = new AtomicInteger();
        final List<DocumentUnit> units = new ArrayList<>();
        call.run(countingPhEye(with), phEyePolicy(config, units));

        Assertions.assertFalse(units.isEmpty(), "the call ran in two passes");
        Assertions.assertEquals(parts, without.get(), "without a step, each part is detected once");
        Assertions.assertEquals(without.get(), with.get(), "the second pass reused the first pass's detections");

    }

    @Test
    void wordAndExcelDetectNoMoreWithAStep() throws Exception {
        // Two paragraphs, then six cells.
        assertNoMoreDetections(null, 2, (httpClient, policy) ->
                new OoxmlFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", OoxmlTestFixtures.docx("Ada 123-45-6789.", "Bo 234-56-7890."),
                        MimeType.APPLICATION_DOCX, FilterOptions.defaults()));
        assertNoMoreDetections(null, 6, (httpClient, policy) ->
                new OoxmlFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", OoxmlTestFixtures.xlsx(List.of(
                                new String[]{"name", "ssn"}, new String[]{"Ada", "123-45-6789"},
                                new String[]{"Bo", "234-56-7890"})),
                        MimeType.APPLICATION_XLSX, FilterOptions.defaults()));
    }

}
