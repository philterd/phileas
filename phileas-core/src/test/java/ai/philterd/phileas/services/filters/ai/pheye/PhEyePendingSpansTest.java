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
package ai.philterd.phileas.services.filters.ai.pheye;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentPasses;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.disambiguation.NoOpSpanDisambiguationService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.documentprocessors.UnstructuredDocumentProcessor;
import ai.philterd.phileas.services.strategies.ai.PhEyeFilterStrategy;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A PhEye span found without a replacement ends up as it does when the filter is used on its own: replaced when a
 * strategy applies, kept but not replaced when it is ignored, and removed when no strategy's condition holds.
 */
public class PhEyePendingSpansTest {

    private static final String INPUT = "Ann was seen.";

    private static PhEyeFilter filter(final String condition, final Set<String> ignored) throws Exception {
        return filter(condition, ignored, mock(HttpClient.class));
    }

    private static PhEyeFilter filter(final String condition, final Set<String> ignored,
                                      final HttpClient httpClient) throws Exception {

        final String response = "[{\"start\": 0, \"end\": 3, \"label\": \"Person\", \"text\": \"Ann\", \"score\": 0.9}]";

        when(httpClient.execute(any(), ArgumentMatchers.<HttpClientResponseHandler<String>>any())).thenAnswer(invocation -> {
            final HttpClientResponseHandler<String> handler = invocation.getArgument(1);
            final ClassicHttpResponse httpResponse = mock(ClassicHttpResponse.class);
            when(httpResponse.getCode()).thenReturn(200);
            when(httpResponse.getEntity()).thenReturn(new StringEntity(response));
            return handler.handleResponse(httpResponse);
        });

        final PhEyeFilterStrategy strategy = new PhEyeFilterStrategy();
        strategy.setStrategy("REDACT");
        strategy.setRedactionFormat("{{{REDACTED-%t}}}");
        strategy.setConditions(condition);

        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy)).withIgnored(ignored).build();

        final PhEyeConfiguration phEyeConfiguration = new PhEyeConfiguration("http://localhost:18080");
        phEyeConfiguration.setLabels(List.of("Person"));

        return new PhEyeFilter(configuration, phEyeConfiguration, false, new HashMap<>(), FilterType.PH_EYE, httpClient);

    }

    /** The spans the filter finds on its own, and the result of the pipeline, which detects and then applies. */
    private static void assertPipelineMatchesStandalone(final PhEyeFilter filter, final String expectedText,
                                                        final int expectedIdentified) throws Exception {

        final Policy policy = new Policy();

        final List<Span> standalone = filter.filter(new DefaultContextService(), policy, "context", 0, INPUT).getSpans();

        final TextFilterResult result = new UnstructuredDocumentProcessor(new NoOpSpanDisambiguationService(), false)
                .process(new DefaultContextService(), new InMemoryVectorService(), policy, List.of(filter), List.of(),
                        "context", 0, INPUT);

        Assertions.assertEquals(expectedText, result.getFilteredText());
        Assertions.assertEquals(expectedIdentified, standalone.size());
        Assertions.assertEquals(expectedIdentified, result.getExplanation().identifiedSpans().size());

    }

    @Test
    void aCallWithADocumentStepAsksTheModelOncePerPart() throws Exception {

        final HttpClient httpClient = mock(HttpClient.class);
        final PhEyeFilter filter = filter(null, Set.of(), httpClient);
        final List<Integer> spansSeen = new ArrayList<>();
        final DocumentStep step = unit -> spansSeen.add(unit.spans().size());

        final UnstructuredDocumentProcessor processor = new UnstructuredDocumentProcessor(new NoOpSpanDisambiguationService(), false);
        final TextFilterResult result = DocumentPasses.run(new DefaultContextService(), Set.of(step), contextService ->
                processor.process(contextService, new InMemoryVectorService(), new Policy(), List.of(filter), List.of(),
                        "context", 0, INPUT));

        Assertions.assertEquals("{{{REDACTED-person}}} was seen.", result.getFilteredText());
        Assertions.assertEquals(List.of(1), spansSeen);
        // One detection request; the detector also reads the model's limits, with a GET.
        verify(httpClient, times(1)).execute(ArgumentMatchers.isA(HttpPost.class),
                ArgumentMatchers.<HttpClientResponseHandler<String>>any());

    }

    @Test
    void aSpanAStrategyAppliesToIsReplaced() throws Exception {
        assertPipelineMatchesStandalone(filter(null, Set.of()), "{{{REDACTED-person}}} was seen.", 1);
    }

    @Test
    void anIgnoredSpanIsKeptButNotReplaced() throws Exception {
        assertPipelineMatchesStandalone(filter(null, Set.of("Ann")), INPUT, 1);
    }

    @Test
    void aSpanNoConditionHoldsForIsRemoved() throws Exception {
        assertPipelineMatchesStandalone(filter("confidence > 0.95", Set.of()), INPUT, 0);
    }

}
