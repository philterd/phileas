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
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.context.DocumentPasses;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.CsvFilterService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.split.CharacterCountSplitService;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import com.google.gson.Gson;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A policy whose strategy has a {@link DocumentStep} is filtered in two passes: the step runs once per unit with
 * every span of the unit, before any replacement is made, and strategies read what it stored.
 */
class DocumentStepTest {

    private static final String INPUT = "SSNs 123-45-6789 and 234-56-7890 were given.";
    private static final String POLICY = "{\"identifiers\": {\"ssn\": {\"ssnFilterStrategies\": [{\"strategy\": \"REDACT\"}]}}}";

    /** Records each unit it runs for, and stores the number of spans in the unit. */
    static final class CountingStep implements DocumentStep {

        final List<DocumentUnit> units = new ArrayList<>();

        @Override
        public void run(final DocumentUnit unit) {
            units.add(unit);
            unit.put(CountingStep.class, unit.spans().size());
        }

    }

    /** An SSN strategy with a document step, which records what the step stored when it makes a replacement. */
    static class StepStrategy extends SsnFilterStrategy {

        final CountingStep step = new CountingStep();
        final List<Object> seen = new ArrayList<>();

        StepStrategy() {
            setStrategy(REDACT);
        }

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
            seen.add(unit == null ? null : unit.get(CountingStep.class));
            return super.getReplacement(contextService, label, context, token, window, crypto, fpe,
                    anonymizationService, filterPattern);
        }

    }

    private static TextFilterResult filter(final Policy policy, final String input) throws Exception {
        final PlainTextFilterService service = new PlainTextFilterService(
                new PhileasConfiguration(new Properties()), new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(policy, "context", input);
    }

    @Test
    void theStepRunsOnceWithEverySpanBeforeAnyReplacement() throws Exception {

        final TextFilterResult withoutStep = filter(new Gson().fromJson(POLICY, Policy.class), INPUT);

        final StepStrategy strategy = new StepStrategy();
        final Policy policy = new Gson().fromJson(POLICY, Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final TextFilterResult withStep = filter(policy, INPUT);

        Assertions.assertEquals(1, strategy.step.units.size(), "the whole call is one unit");
        Assertions.assertEquals(2, strategy.step.units.get(0).spans().size());
        Assertions.assertTrue(strategy.step.units.get(0).spans().stream().allMatch(Span::isPending));

        // Each replacement, made in the second pass, saw both spans through the step's state.
        Assertions.assertEquals(List.of(2, 2), strategy.seen);

        Assertions.assertEquals(withoutStep.getFilteredText(), withStep.getFilteredText());
        Assertions.assertEquals(withoutStep.getExplanation().appliedSpans().size(),
                withStep.getExplanation().appliedSpans().size());

    }

    @Test
    void withoutAStepTheCallRunsOnce() throws Exception {

        final Policy policy = new Gson().fromJson(POLICY, Policy.class);
        final List<Object> seen = new ArrayList<>();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public Replacement getReplacement(final ContextService contextService, final String label, final String context,
                                              final String token, final String[] window, final Crypto crypto, final FPE fpe,
                                              final AnonymizationService anonymizationService,
                                              final FilterPattern filterPattern) throws Exception {
                seen.add(DocumentContextService.currentUnit(contextService));
                return super.getReplacement(contextService, label, context, token, window, crypto, fpe,
                        anonymizationService, filterPattern);
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        filter(policy, INPUT);

        Assertions.assertEquals(2, seen.size(), "each span replaced once");
        Assertions.assertTrue(seen.stream().allMatch(unit -> unit == null), "no unit outside a two-pass call");

    }

    @Test
    void aSpanWhoseStrategyLeavesItsTextUnchangedDoesNotHideAnOverlappingSpan() throws Exception {

        // The identifier's match is longer than the SSN's and overlaps it, but no condition of its strategy holds, so
        // after the document step its strategy leaves the text unchanged and it must not win the overlap.
        final Policy policy = new Gson().fromJson("{\"identifiers\": {\"ssn\": {}, \"identifiers\": [{"
                + "\"pattern\": \"SSN \\\\d{3}-\\\\d{2}-\\\\d{4}\", \"classification\": \"id\", \"identifierFilterStrategies\": "
                + "[{\"strategy\": \"REDACT\", \"condition\": \"token == \\\"none\\\"\"}]}]}}", Policy.class);
        final List<DocumentUnit> units = new ArrayList<>();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return units::add;
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final TextFilterResult result = filter(policy, "Her SSN 123-45-6789 is here.");

        Assertions.assertEquals(1, units.size(), "the call ran in two passes");
        Assertions.assertEquals("Her SSN {{{REDACTED-ssn}}} is here.", result.getFilteredText());

    }

    @Test
    void eachCsvRowIsAUnit() throws Exception {

        final StepStrategy strategy = new StepStrategy();
        final Policy policy = new Gson().fromJson(POLICY, Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final String csv = "name,ssn\nA,123-45-6789 and 234-56-7890\nB,345-67-8901\n";

        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final BinaryDocumentFilterResult result = service.filter(policy, new DefaultContextService(),
                new InMemoryVectorService(), "context", csv.getBytes(StandardCharsets.UTF_8), MimeType.TEXT_CSV,
                FilterOptions.defaults());

        // The whole call, then the header row and the two data rows.
        Assertions.assertEquals(List.of(0, 0, 2, 1),
                strategy.step.units.stream().map(unit -> unit.spans().size()).toList());

        // Each replacement saw its own row's unit.
        Assertions.assertEquals(List.of(2, 2, 1), strategy.seen);

        Assertions.assertEquals("name,ssn\nA,{{{REDACTED-ssn}}} and {{{REDACTED-ssn}}}\nB,{{{REDACTED-ssn}}}\n",
                new String(result.getDocument(), StandardCharsets.UTF_8));

    }

    @ParameterizedTest
    @ValueSource(ints = {0, 15})
    void splitTextIsOneUnitAndFilteredAsWithoutAStep(final int overlap) throws Exception {

        final String policyJson = "{\"identifiers\": {\"ssn\": {\"ssnFilterStrategies\": [{\"strategy\": \"REDACT\"}]}}, "
                + "\"config\": {\"splitting\": {\"enabled\": true, \"method\": \"width\", \"threshold\": 30, "
                + "\"overlap\": " + overlap + "}}}";
        final String input = "First 123-45-6789 is here. Then a long stretch of words. Second 234-56-7890 ends it. "
                + "And a third, 345-67-8901, after more words.";

        final TextFilterResult withoutStep = filter(new Gson().fromJson(policyJson, Policy.class), input);

        final StepStrategy strategy = new StepStrategy();
        final Policy policy = new Gson().fromJson(policyJson, Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));
        final TextFilterResult withStep = filter(policy, input);

        Assertions.assertEquals(1, strategy.step.units.size());
        Assertions.assertEquals(withoutStep.getFilteredText(), withStep.getFilteredText());
        Assertions.assertTrue(withStep.getFilteredText().contains("{{{REDACTED-ssn}}}"));

    }

    @Test
    void theStepCanResolveOverlapsProvisionally() throws Exception {

        final String policyJson = "{\"identifiers\": {\"ssn\": {\"ssnFilterStrategies\": [{\"strategy\": \"REDACT\"}]}, "
                + "\"identifiers\": [{\"pattern\": \"ACCT \\\\d{3}-\\\\d{2}-\\\\d{4}\", \"classification\": \"account\"}]}}";

        final List<Integer> sizes = new ArrayList<>();
        final StepStrategy strategy = new StepStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return unit -> {
                    sizes.add(unit.spans().size());
                    sizes.add(unit.resolvedSpans().size());
                };
            }
        };
        final Policy policy = new Gson().fromJson(policyJson, Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        filter(policy, "Account ACCT 123-45-6789 is closed.");

        // The SSN and the account number overlap; resolving them provisionally keeps one.
        Assertions.assertEquals(List.of(2, 1), sizes);

    }

    @Test
    void aReplayedSpanKeepsWhatDetectionSetOnIt() throws Exception {

        final List<Object> stored = new ArrayList<>();
        final DocumentStep step = unit -> {
            unit.put("absent", null);
            stored.add(unit.get("absent"));
        };

        final List<Span> replayed = DocumentPasses.run(new DefaultContextService(), Set.of(step), contextService -> {
            final DocumentContextService document = DocumentContextService.of(contextService);
            final Span span = Span.make(0, 4, FilterType.DATE, "context", 1.0, "2024", "2024", "", false, true,
                    new String[0], 0);
            span.setPattern("yyyy");
            span.setAlwaysValid(true);
            document.record(List.of(), "context", 0, "2024", List.of(span));
            return document.recorded(List.of(), "context", 0, "2024");
        });

        Assertions.assertEquals(1, replayed.size());
        Assertions.assertEquals("yyyy", replayed.get(0).getPattern());
        Assertions.assertTrue(replayed.get(0).isAlwaysValid());
        Assertions.assertEquals(java.util.Collections.singletonList(null), stored);

    }

    /** Answers every PhEye request with no spans, and counts the detection requests, which are posts. */
    static HttpClient countingPhEye(final AtomicInteger detections) throws Exception {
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
    static Policy phEyePolicy(final String config, final List<DocumentUnit> units) {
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
    interface Call {
        void run(HttpClient httpClient, Policy policy) throws Exception;
    }

    /**
     * Requires a call without a document step to make the given number of detection requests, one for each part, as
     * a single pass does, and a call with one to make as many: the second pass reuses the first pass's detections.
     */
    static void assertNoMoreDetections(final String config, final int parts, final Call call) throws Exception {

        final AtomicInteger without = new AtomicInteger();
        call.run(countingPhEye(without), phEyePolicy(config, null));

        final AtomicInteger with = new AtomicInteger();
        final List<DocumentUnit> units = new ArrayList<>();
        call.run(countingPhEye(with), phEyePolicy(config, units));

        Assertions.assertFalse(units.isEmpty(), "the call ran in two passes");
        Assertions.assertEquals(parts, without.get(), "without a step, each part is detected once");
        Assertions.assertEquals(without.get(), with.get(), "the second pass reused the first pass's detections");

    }

    private static final String SPLIT_INPUT = "Ada lives here.\nThe ssn is 123-45-6789. Ada lives here. The ssn is 123-45-6789.";

    // Unsplit, one part; split by width with an overlap, four located pieces; split by characters, two pieces that
    // cannot be located.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "|1",
            "{\"splitting\": {\"enabled\": true, \"method\": \"width\", \"threshold\": 30, \"overlap\": 10}}|4",
            "{\"splitting\": {\"enabled\": true, \"method\": \"characters\", \"threshold\": 45}}|2"
    })
    void plainTextDetectsNoMoreWithAStep(final String config, final int parts) throws Exception {
        assertNoMoreDetections(config, parts, (httpClient, policy) ->
                new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, "context", SPLIT_INPUT));
    }

    @Test
    void theUnlocatedSplitPathIsTheOneTested() {
        // The characters splitter joins the first two sentences across the newline, so its pieces cannot be
        // located, and the plain text service filters each piece on its own.
        Assertions.assertTrue(new CharacterCountSplitService(45).splitWithOverlap(SPLIT_INPUT, 0).isEmpty());
    }

    @Test
    void csvDetectsNoMoreWithAStep() throws Exception {
        // Six fields with text.
        assertNoMoreDetections(null, 6, (httpClient, policy) ->
                new CsvFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                        new InMemoryVectorService(), "context",
                        "name,ssn\nAda,123-45-6789\nBo,234-56-7890\n".getBytes(StandardCharsets.UTF_8),
                        MimeType.TEXT_CSV, FilterOptions.defaults()));
    }

    @Test
    void stepsRunInTheOrderTheirStrategiesAreListedAndASharedStepRunsOnce() throws Exception {

        final List<String> ran = new ArrayList<>();
        final DocumentStep first = unit -> ran.add("first");
        final DocumentStep second = unit -> ran.add("second");

        final List<SsnFilterStrategy> strategies = new ArrayList<>();
        for (final DocumentStep step : List.of(first, second, first)) {
            final SsnFilterStrategy strategy = new SsnFilterStrategy() {
                @Override
                public DocumentStep getDocumentStep() {
                    return step;
                }
            };
            strategy.setStrategy(SsnFilterStrategy.REDACT);
            strategies.add(strategy);
        }

        final Policy policy = new Gson().fromJson(POLICY, Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(strategies);

        filter(policy, INPUT);

        Assertions.assertEquals(List.of("first", "second"), ran);

    }

    /** Captures the warnings logged while it is attached. */
    private static final class CapturingAppender extends AbstractAppender {

        private final List<String> messages = new CopyOnWriteArrayList<>();

        private CapturingAppender() {
            super("capture-document-step", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            if (event.getLevel() == Level.WARN) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    /** The warnings logged while the action runs. The appender is on the root logger, and removed afterward. */
    private static List<String> warnings(final Action action) throws Exception {
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        final CapturingAppender appender = new CapturingAppender();
        appender.start();
        configuration.addAppender(appender);
        configuration.getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();
        try {
            action.run();
            return appender.messages;
        } finally {
            configuration.getRootLogger().removeAppender(appender.getName());
            context.updateLoggers();
            appender.stop();
        }
    }

    @Test
    void aCallNotRunningInPassesWarnsOnceAndRunsNoStep() throws Exception {

        final List<String> ran = new ArrayList<>();
        final List<DocumentStep> steps = List.of(unit -> ran.add("step"));

        // A context made for a call that is not running in passes, as when an email's spans are applied.
        final ContextService outer = DocumentContextService.forDocument(new DefaultContextService());

        final List<String> logged = warnings(() -> {
            DocumentPasses.run(outer, steps, contextService -> "first attachment");
            DocumentPasses.run(outer, steps, contextService -> "second attachment");
        });

        Assertions.assertTrue(ran.isEmpty());
        Assertions.assertEquals(1, logged.stream().filter(message -> message.contains("document step")).count());

    }

}
