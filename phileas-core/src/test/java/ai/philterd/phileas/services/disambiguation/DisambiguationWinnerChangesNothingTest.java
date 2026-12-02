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
import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.disambiguation.vector.VectorBasedSpanDisambiguationService;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import ai.philterd.phileas.services.documentprocessors.UnstructuredDocumentProcessor;
import ai.philterd.phileas.services.filters.regex.IdentifierFilter;
import ai.philterd.phileas.services.filters.regex.SsnFilter;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.IdentifierFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * When disambiguation chooses a type whose span changes no text, because none of its strategies' conditions holds
 * or it is ignored, a span of another type at the same place that does change the text still redacts the value.
 */
class DisambiguationWinnerChangesNothingTest {

    private static final String INPUT = "The number 123456789 is here.";

    // A bare nine-digit value is claimed by both the SSN filter and the identifier at the same place. The policy
    // names both types, since a filter only looks for a type its policy has.
    private static final Policy POLICY = new Gson().fromJson("{\"identifiers\": {\"ssn\": {}, "
            + "\"identifiers\": [{\"pattern\": \"\\\\b\\\\d{9}\\\\b\", \"classification\": \"id\"}]}}", Policy.class);

    private static FilterConfiguration configuration(final AbstractFilterStrategy strategy, final Set<String> ignored) {
        return new FilterConfiguration.FilterConfigurationBuilder().withStrategies(List.of(strategy)).withWindowSize(5)
                .withIgnored(ignored).build();
    }

    private static TextFilterResult filter(final IdentifierFilterStrategy identifierStrategy) throws Exception {
        return filter(identifierStrategy, Set.of());
    }

    private static TextFilterResult filter(final IdentifierFilterStrategy identifierStrategy,
                                           final Set<String> identifierIgnored) throws Exception {

        final Properties properties = new Properties();
        properties.setProperty("span.disambiguation.enabled", "true");

        // Always decides for the identifier, so the test does not depend on trained vectors.
        final VectorBasedSpanDisambiguationService disambiguation =
                new VectorBasedSpanDisambiguationService(new PhileasConfiguration(properties)) {
                    @Override
                    public FilterType disambiguate(final VectorService vectorService, final String context,
                                                   final List<FilterType> filterTypes, final Span ambiguousSpan) {
                        return FilterType.IDENTIFIER;
                    }
                };

        final Filter ssn = new SsnFilter(configuration(new SsnFilterStrategy(), Set.of()));
        final Filter identifier = new IdentifierFilter(configuration(identifierStrategy, identifierIgnored), "id",
                "\\b\\d{9}\\b", true, 0);

        return new UnstructuredDocumentProcessor(disambiguation, false).process(new DefaultContextService(),
                new InMemoryVectorService(), POLICY, List.of(ssn, identifier), List.of(), "context", 0, INPUT);

    }

    @Test
    void aWinnerWhoseConditionDoesNotHoldLeavesTheValueToTheOtherType() throws Exception {

        final IdentifierFilterStrategy strategy = new IdentifierFilterStrategy();
        strategy.setConditions("token == \"000000000\"");

        Assertions.assertEquals("The number {{{REDACTED-ssn}}} is here.", filter(strategy).getFilteredText());

    }

    @Test
    void anIgnoredWinnerLeavesTheValueToTheOtherType() throws Exception {
        Assertions.assertEquals("The number {{{REDACTED-ssn}}} is here.",
                filter(new IdentifierFilterStrategy(), Set.of("123456789")).getFilteredText());
    }

    @Test
    void aWinnerThatChangesTheTextIsKeptAlone() throws Exception {

        final TextFilterResult result = filter(new IdentifierFilterStrategy());

        Assertions.assertEquals("The number {{{REDACTED-id}}} is here.", result.getFilteredText());
        Assertions.assertEquals(1, result.getExplanation().appliedSpans().size());

    }

}
