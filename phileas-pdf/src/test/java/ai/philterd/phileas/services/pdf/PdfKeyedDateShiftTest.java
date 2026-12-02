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
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import com.google.gson.Gson;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Properties;

/**
 * A PDF is one unit, so a date is shifted by the offset of an identifier on another page. Under "test-key" with 1 to
 * 365 days, SSN 123456789 moves a date 332 days.
 */
class PdfKeyedDateShiftTest {

    private static final String POLICY = "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]},"
            + "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftKey\":{\"filter\":\"ssn\","
            + "\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365}}]}}}";

    private static List<String> dates(final byte[] pdf) throws Exception {
        final PdfFilterService service = new PdfFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(new Gson().fromJson(POLICY, Policy.class), new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", pdf, MimeType.APPLICATION_PDF, FilterOptions.defaults())
                .getExplanation().appliedSpans().stream().filter(span -> span.getFilterType() == FilterType.DATE)
                .map(Span::getReplacement).toList();
    }

    @Test
    void aDateIsShiftedByAnIdentifierOnAnotherPage() throws Exception {
        Assertions.assertEquals(List.of("02/10/2021"), dates(document("Patient 123-45-6789.", "Seen 03/15/2020.")));
    }

    @Test
    void withoutTheIdentifierADateIsRedacted() throws Exception {
        Assertions.assertEquals(List.of("{{{REDACTED-date}}}"), dates(document("Patient none.", "Seen 03/15/2020.")));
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

}
