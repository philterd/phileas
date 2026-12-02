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
package ai.philterd.phileas.services;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Replacer;
import ai.philterd.phileas.model.filtering.Selection;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.disambiguation.vector.VectorBasedSpanDisambiguationService;
import ai.philterd.phileas.services.disambiguation.vector.VectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Properties;

/**
 * A span's strategy is chosen before overlapping spans are resolved, and its replacement is made only after
 * overlaps are resolved and post-filters have run, for the spans that remain and from the text they cover then.
 */
class ReplaceAfterOverlapsTest {

    private static final String RANDOM_CONTEXT = "[{\"strategy\": \"RANDOM_REPLACE\", \"replacementScope\": \"CONTEXT\"}]";

    private static TextFilterResult filter(final String policy, final DefaultContextService contextService,
                                           final String input) throws Exception {

        final PlainTextFilterService service = new PlainTextFilterService(
                new PhileasConfiguration(new Properties()), contextService, new InMemoryVectorService(), null);

        return service.filter(new Gson().fromJson(policy, Policy.class), "context", input);

    }

    @Test
    void aSpanThatLosesAnOverlapStoresNothingInTheContext() throws Exception {

        final String input = "Account ACCT 123-45-6789 is closed.";
        final String policy = "{\"identifiers\": {"
                + "\"ssn\": {\"ssnFilterStrategies\": " + RANDOM_CONTEXT + "}, "
                + "\"identifiers\": [{\"pattern\": \"ACCT \\\\d{3}-\\\\d{2}-\\\\d{4}\", \"classification\": \"account\", "
                + "\"identifierFilterStrategies\": " + RANDOM_CONTEXT + "}]}}";

        final DefaultContextService contextService = new DefaultContextService();
        final TextFilterResult result = filter(policy, contextService, input);

        final List<Span> applied = result.getExplanation().appliedSpans();
        Assertions.assertEquals(1, applied.size(), "one of the two overlapping spans remains");

        final String kept = applied.get(0).getText();
        final String dropped = kept.equals("123-45-6789") ? "ACCT 123-45-6789" : "123-45-6789";

        Assertions.assertTrue(contextService.containsToken(kept), "the span that remains is stored");
        Assertions.assertFalse(contextService.containsToken(dropped), "the span that lost the overlap is not");

    }

    @Test
    void anIgnoredSpanStoresNothingInTheContext() throws Exception {

        final String policy = "{\"identifiers\": {\"ssn\": {\"ignored\": [\"123-45-6789\"], "
                + "\"ssnFilterStrategies\": " + RANDOM_CONTEXT + "}}}";

        final DefaultContextService contextService = new DefaultContextService();
        final TextFilterResult result = filter(policy, contextService, "SSN 123-45-6789 on file.");

        Assertions.assertEquals("SSN 123-45-6789 on file.", result.getFilteredText());
        Assertions.assertFalse(contextService.containsToken("123-45-6789"));

    }

    @Test
    void aSpanRemovedByAPostFilterStoresNothingInTheContext() throws Exception {

        // The policy's own ignored terms are applied by a post-filter, which removes the span.
        final String policy = "{\"ignored\": [{\"terms\": [\"123-45-6789\"]}], "
                + "\"identifiers\": {\"ssn\": {\"ssnFilterStrategies\": " + RANDOM_CONTEXT + "}}}";

        final DefaultContextService contextService = new DefaultContextService();
        final TextFilterResult result = filter(policy, contextService, "SSN 123-45-6789 on file.");

        Assertions.assertEquals("SSN 123-45-6789 on file.", result.getFilteredText());
        Assertions.assertTrue(result.getExplanation().appliedSpans().isEmpty());
        Assertions.assertFalse(contextService.containsToken("123-45-6789"));

    }

    @Test
    void aSpanTrimmedByAPostFilterIsReplacedFromItsTrimmedText() throws Exception {

        // The pattern takes the sentence's period; the trailing-period post-filter, on by default, trims it.
        final String policy = "{\"identifiers\": {\"identifiers\": [{\"pattern\": \"ID-\\\\d+\\\\.\", "
                + "\"classification\": \"case\", \"identifierFilterStrategies\": [{\"strategy\": \"HASH_SHA256_REPLACE\"}]}]}}";

        final TextFilterResult result = filter(policy, new DefaultContextService(), "Filed as ID-42.");

        final Span span = result.getExplanation().appliedSpans().get(0);
        Assertions.assertEquals("ID-42", span.getText());
        Assertions.assertEquals(DigestUtils.sha256Hex("ID-42"), span.getReplacement());
        Assertions.assertEquals("Filed as " + DigestUtils.sha256Hex("ID-42") + ".", result.getFilteredText());

    }

    private static Span pending(final FilterType filterType, final String replacement) {

        final Span span = Span.make(0, 9, filterType, "context", 0.9, "123456789", "123456789", "", false, true,
                new String[0], 0);

        span.setReplacer(new Replacer() {

            @Override
            public Selection select(final String token) {
                return new Selection() {

                    @Override
                    public boolean isApplied() {
                        return true;
                    }

                    @Override
                    public String getColor() {
                        return null;
                    }

                };
            }

            @Override
            public Replacement replace(final Selection selection, final String token) {
                return new Replacement(replacement);
            }

        });
        span.setPending(true);

        return span;

    }

    @Test
    void disambiguationKeepsTheWinningTypesOwnSpan() throws Exception {

        final Properties properties = new Properties();
        properties.setProperty("span.disambiguation.enabled", "true");
        properties.setProperty("span.disambiguation.vector.size", "64");

        // Always decides for SSN, so the test does not depend on trained vectors.
        final VectorBasedSpanDisambiguationService service =
                new VectorBasedSpanDisambiguationService(new PhileasConfiguration(properties)) {
                    @Override
                    public FilterType disambiguate(final VectorService vectorService, final String context,
                                                   final List<FilterType> filterTypes, final Span ambiguousSpan) {
                        return FilterType.SSN;
                    }
                };

        final Span identifier = pending(FilterType.IDENTIFIER, "from-identifier");
        final Span ssn = pending(FilterType.SSN, "from-ssn");

        // The identifier span comes first, so it is the one that used to be relabelled SSN and kept.
        final List<Span> disambiguated = service.disambiguate(new InMemoryVectorService(), "context", List.of(identifier, ssn));

        Assertions.assertEquals(1, disambiguated.size());
        Assertions.assertSame(ssn, disambiguated.get(0));
        Assertions.assertEquals(FilterType.IDENTIFIER, identifier.getFilterType(), "the losing span is not relabelled");

        disambiguated.get(0).select();
        disambiguated.get(0).replace();
        Assertions.assertEquals("from-ssn", disambiguated.get(0).getReplacement());

    }

}
