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
package ai.philterd.phileas.services.disambiguation;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.disambiguation.vector.VectorBasedSpanDisambiguationService;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Spans of different types at the same location are disambiguated even when their confidences differ, and the
 * span of the chosen type is kept whatever its confidence.
 */
class CompetingSpanConfidenceTest {

    @Test
    void spansWithDifferentConfidencesAreDisambiguated() {

        final Properties properties = new Properties();
        properties.setProperty("span.disambiguation.enabled", "true");
        properties.setProperty("span.disambiguation.vector.size", "64");

        final AtomicInteger decisions = new AtomicInteger();

        // Always decides for SSN, the less confident span, so the test does not depend on trained vectors.
        final VectorBasedSpanDisambiguationService service =
                new VectorBasedSpanDisambiguationService(new PhileasConfiguration(properties)) {
                    @Override
                    public FilterType disambiguate(final VectorService vectorService, final String context,
                                                   final List<FilterType> filterTypes, final Span ambiguousSpan) {
                        decisions.incrementAndGet();
                        return FilterType.SSN;
                    }
                };

        final Span identifier = Span.make(0, 9, FilterType.IDENTIFIER, "context", 0.9, "123456789",
                "{{{REDACTED-id}}}", "", false, true, new String[0], 0);
        final Span ssn = Span.make(0, 9, FilterType.SSN, "context", 0.5, "123456789",
                "{{{REDACTED-ssn}}}", "", false, true, new String[0], 0);

        final List<Span> disambiguated = service.disambiguate(new InMemoryVectorService(), "context", List.of(identifier, ssn));

        Assertions.assertTrue(decisions.get() > 0, "the spans were disambiguated");
        Assertions.assertEquals(List.of(ssn), disambiguated);

    }

}
