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
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.EmailFilterService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import com.google.gson.Gson;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static ai.philterd.phileas.services.email.EmailFixtures.attachment;
import static ai.philterd.phileas.services.email.EmailFixtures.bytes;
import static ai.philterd.phileas.services.email.EmailFixtures.multipart;
import static ai.philterd.phileas.services.email.EmailFixtures.text;

/**
 * A message and its text attachments are one unit, so a date in an attachment is shifted by the offset of an
 * identifier in the body. Under "test-key" with 1 to 365 days, SSN 123456789 moves a date 332 days.
 */
class EmailKeyedDateShiftTest {

    @Test
    void aDateInAnAttachmentIsShiftedByAnIdentifierInTheBody() throws Exception {

        final Policy policy = new Gson().fromJson("{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]},"
                + "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftKey\":{\"filter\":\"ssn\","
                + "\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365}}]}},"
                + "\"config\":{\"email\":{\"attachments\":\"redact\"}}}", Policy.class);

        final MimeMessage message = new MimeMessage(EmailFixtures.SESSION);
        message.setSubject("Visit");
        message.setFrom("sender@example.net");
        message.setRecipients(Message.RecipientType.TO, "recipient@example.net");
        message.setContent((Multipart) multipart("mixed", new MimeBodyPart[]{
                text("Patient 123-45-6789.", "plain"),
                attachment("notes.txt", "text/plain", "Seen 03/15/2020.".getBytes(StandardCharsets.UTF_8))
        }).getContent());
        message.saveChanges();

        final EmailFilterService service = new EmailFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] out = service.filter(policy, new DefaultContextService(), new InMemoryVectorService(), "ctx",
                bytes(message), MimeType.MESSAGE_RFC822, FilterOptions.defaults()).getDocument();

        final Multipart parts = (Multipart) EmailFixtures.parse(out).getContent();
        final String note = new String(parts.getBodyPart(1).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assertions.assertEquals("Seen 02/10/2021.", note.strip());

    }

}
