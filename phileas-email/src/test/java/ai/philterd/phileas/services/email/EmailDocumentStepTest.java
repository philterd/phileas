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
package ai.philterd.phileas.services.email;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.EmailFilterService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import com.google.gson.Gson;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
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
import org.mockito.ArgumentMatchers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static ai.philterd.phileas.services.email.EmailFixtures.attachment;
import static ai.philterd.phileas.services.email.EmailFixtures.bytes;
import static ai.philterd.phileas.services.email.EmailFixtures.multipart;
import static ai.philterd.phileas.services.email.EmailFixtures.text;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A message's attachments are nested filter calls, so with a document step they are detected in the first pass
 * with the message, and the step runs once, for the message and its attachments together.
 */
class EmailDocumentStepTest {

    /** Records the spans of each unit it runs for. */
    static final class RecordingStep implements DocumentStep {

        final List<List<String>> units = new ArrayList<>();

        @Override
        public void run(final DocumentUnit unit) {
            units.add(unit.spans().stream().map(Span::getText).toList());
        }

    }

    @Test
    void theStepRunsOnceForTheMessageAndItsAttachments() throws Exception {

        final RecordingStep step = new RecordingStep();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);

        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{}},"
                + "\"config\":{\"email\":{\"attachments\":\"redact\"}}}", Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final MimeMessage message = new MimeMessage(EmailFixtures.SESSION);
        message.setSubject("Files");
        message.setFrom("sender@example.net");
        message.setRecipients(Message.RecipientType.TO, "recipient@example.net");
        message.setContent((Multipart) multipart("mixed", new MimeBodyPart[]{
                text("Body 123-45-6789.", "plain"),
                attachment("notes.txt", "text/plain", "Note 234-56-7890.".getBytes(StandardCharsets.UTF_8)),
                attachment("people.csv", "text/csv", "name,ssn\nA,345-67-8901\n".getBytes(StandardCharsets.UTF_8))
        }).getContent());
        message.saveChanges();

        final EmailFilterService service = new EmailFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final BinaryDocumentFilterResult result = service.filter(policy, new DefaultContextService(),
                new InMemoryVectorService(), "ctx", bytes(message), MimeType.MESSAGE_RFC822, FilterOptions.defaults());

        // The message with its text attachment, then the CSV attachment's header row and data row.
        Assertions.assertEquals(List.of(List.of("123-45-6789", "234-56-7890"), List.of(), List.of("345-67-8901")),
                step.units);

        // Each part, decoded, has its value redacted.
        final Multipart parts = (Multipart) EmailFixtures.parse(result.getDocument()).getContent();
        Assertions.assertEquals(3, parts.getCount());
        for (int i = 0; i < parts.getCount(); i++) {
            final String content = new String(parts.getBodyPart(i).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            Assertions.assertTrue(content.contains("{{{REDACTED-ssn}}}"), content);
            Assertions.assertFalse(content.matches("(?s).*\\d{3}-\\d{2}-\\d{4}.*"), content);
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
    void aMessageAndItsAttachmentsDetectNoMoreWithAStep() throws Exception {

        final MimeMessage message = new MimeMessage(EmailFixtures.SESSION);
        message.setSubject("Files");
        message.setFrom("sender@example.net");
        message.setRecipients(Message.RecipientType.TO, "recipient@example.net");
        message.setContent((Multipart) multipart("mixed", new MimeBodyPart[]{
                text("Body 123-45-6789.", "plain"),
                attachment("notes.txt", "text/plain", "Note 234-56-7890.".getBytes(StandardCharsets.UTF_8)),
                attachment("people.csv", "text/csv", "name,ssn\nA,345-67-8901\n".getBytes(StandardCharsets.UTF_8))
        }).getContent());
        message.saveChanges();
        final byte[] input = bytes(message);

        // Eleven parts, as before document steps existed: the headers and body, the text attachment, and the CSV
        // attachment's fields.
        assertNoMoreDetections("{\"email\": {\"attachments\": \"redact\"}}", 11, (httpClient, policy) ->
                new EmailFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                        new InMemoryVectorService(), httpClient).filter(policy, new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", input, MimeType.MESSAGE_RFC822, FilterOptions.defaults()));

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
    void applyingSpansWarnsThatTheStepDoesNotRun() throws Exception {

        final RecordingStep step = new RecordingStep();
        final SsnFilterStrategy strategy = new SsnFilterStrategy() {
            @Override
            public DocumentStep getDocumentStep() {
                return step;
            }
        };
        strategy.setStrategy(SsnFilterStrategy.REDACT);
        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{}},"
                + "\"config\":{\"email\":{\"attachments\":\"redact\"}}}", Policy.class);
        policy.getIdentifiers().getSsn().setSsnFilterStrategies(List.of(strategy));

        final MimeMessage message = new MimeMessage(EmailFixtures.SESSION);
        message.setSubject("Files");
        message.setFrom("sender@example.net");
        message.setRecipients(Message.RecipientType.TO, "recipient@example.net");
        message.setContent((Multipart) multipart("mixed", new MimeBodyPart[]{
                text("Body.", "plain"),
                attachment("a.txt", "text/plain", "Note 234-56-7890.".getBytes(StandardCharsets.UTF_8)),
                attachment("b.txt", "text/plain", "Note 345-67-8901.".getBytes(StandardCharsets.UTF_8))
        }).getContent());
        message.saveChanges();

        final EmailFilterService service = new EmailFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);

        final List<String> logged = warnings(() ->
                service.apply(policy, bytes(message), List.of(), MimeType.MESSAGE_RFC822));

        Assertions.assertTrue(step.units.isEmpty());
        Assertions.assertEquals(1, logged.stream().filter(m -> m.contains("document step")).count());

    }

}
