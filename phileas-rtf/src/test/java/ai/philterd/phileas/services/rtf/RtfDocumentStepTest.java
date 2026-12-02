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
package ai.philterd.phileas.services.rtf;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.RtfFilterService;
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
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static ai.philterd.phileas.services.rtf.RtfDocs.bytes;
import static ai.philterd.phileas.services.rtf.RtfDocs.doc;
import static ai.philterd.phileas.services.rtf.RtfDocs.text;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** With a document step, an RTF document is one unit and is filtered as it is without one. */
class RtfDocumentStepTest {

    private static final String POLICY = "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]}}}";

    private static BinaryDocumentFilterResult filter(final Policy policy, final String rtf) throws Exception {
        return new RtfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, new DefaultContextService(), new InMemoryVectorService(),
                "ctx", bytes(rtf), MimeType.APPLICATION_RTF, FilterOptions.defaults());
    }

    @Test
    void theDocumentIsOneUnit() throws Exception {

        final String rtf = doc("First 123-45-6789.\\par Second 234-56-7890.\\par");

        final List<List<String>> units = new ArrayList<>();
        final DocumentStep step = unit -> units.add(unit.spans().stream().map(Span::getText).toList());
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);
        final Policy withStep = new Gson().fromJson(POLICY, Policy.class);
        withStep.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final BinaryDocumentFilterResult result = filter(withStep, rtf);

        Assertions.assertEquals(List.of(List.of("123-45-6789", "234-56-7890")), units);
        Assertions.assertEquals(text(filter(new Gson().fromJson(POLICY, Policy.class), rtf).getDocument()),
                text(result.getDocument()));
        Assertions.assertFalse(text(result.getDocument()).contains("123-45-6789"));
        Assertions.assertFalse(text(result.getDocument()).contains("234-56-7890"));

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
    void anRtfDocumentDetectsNoMoreWithAStep() throws Exception {
        assertNoMoreDetections(null, 2, (httpClient, policy) ->
                new RtfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", bytes(doc("Ada 123-45-6789.\\par Bo 234-56-7890.\\par")),
                        MimeType.APPLICATION_RTF, FilterOptions.defaults()));
    }

}
