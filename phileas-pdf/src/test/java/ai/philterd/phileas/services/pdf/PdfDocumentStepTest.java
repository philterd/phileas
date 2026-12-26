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
package ai.philterd.phileas.services.pdf;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.graphical.BoundingBox;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import com.google.gson.Gson;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * With a document step, a PDF's pages are one unit, the step runs once after every page is detected, and the
 * document is rendered once, in the second pass.
 */
class PdfDocumentStepTest {

    private static final String POLICY = "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]}}}";

    /** Counts the documents it renders. */
    static final class CountingService extends PdfFilterService {

        final AtomicInteger renders = new AtomicInteger();

        CountingService() {
            super(new PhileasConfiguration(new Properties()), new DefaultContextService(), new InMemoryVectorService(), null);
        }

        @Override
        protected byte[] render(final Policy policy, final List<BoundingBox> boundingBoxes, final List<Span> spans,
                                final PdfRedactionOptions pdfRedactionOptions, final byte[] input,
                                final MimeType outputMimeType) throws Exception {
            renders.incrementAndGet();
            return super.render(policy, boundingBoxes, spans, pdfRedactionOptions, input, outputMimeType);
        }

    }

    private static Policy policy(final DocumentStep step) {
        final Policy policy = new Gson().fromJson(POLICY, Policy.class);
        if (step != null) {
            final SsnFilterStrategy strategy = new SsnFilterStrategy() {
                @Override
                public DocumentStep getDocumentStep() {
                    return step;
                }
            };
            strategy.setStrategy(SsnFilterStrategy.REDACT);
            policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));
        }
        return policy;
    }

    private static BinaryDocumentFilterResult filter(final PdfFilterService service, final Policy policy,
                                                     final byte[] input) throws Exception {
        return service.filter(policy, new DefaultContextService(), new InMemoryVectorService(), "ctx", input,
                MimeType.APPLICATION_PDF, FilterOptions.defaults());
    }

    @Test
    void thePagesAreOneUnitAndTheDocumentIsRenderedOnce() throws Exception {

        final byte[] input = document("First 123-45-6789 here.", "Second 234-56-7890 here.");

        final List<List<String>> units = new ArrayList<>();
        final CountingService service = new CountingService();
        final BinaryDocumentFilterResult withStep = filter(service, policy(unit ->
                units.add(unit.spans().stream().map(Span::getText).toList())), input);

        Assertions.assertEquals(List.of(List.of("123-45-6789", "234-56-7890")), units);
        Assertions.assertEquals(1, service.renders.get());

        final BinaryDocumentFilterResult withoutStep = filter(new CountingService(), policy(null), input);
        Assertions.assertEquals(withoutStep.getExplanation().appliedSpans().stream().map(Span::getReplacement).toList(),
                withStep.getExplanation().appliedSpans().stream().map(Span::getReplacement).toList());
        Assertions.assertEquals(2, withStep.getExplanation().appliedSpans().size());

    }

    // A document with one line on each page.
    private static byte[] document(final String... pages) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (final String line : pages) {
                final PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(line);
                    content.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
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
    void aPdfDetectsNoMoreWithAStep() throws Exception {
        // One line on each page: two parts, and no pair of lines to detect together, since they are on different pages.
        final byte[] input = document("Ada 123-45-6789 here.", "Bo 234-56-7890 here.");
        for (final FilterOptions options : List.of(FilterOptions.defaults(),
                FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT))) {
            assertNoMoreDetections(null, 2, (httpClient, policy) ->
                    new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                            new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                            new InMemoryVectorService(), "ctx", input, MimeType.APPLICATION_PDF, options));
        }
    }

}
