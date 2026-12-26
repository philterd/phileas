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
package ai.philterd.phileas.services.ooxml;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.OoxmlFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * A Word document is one unit; each worksheet row is its own, and a workbook's content outside cells is in none. Under
 * "test-key" with 1 to 365 days, SSN 123456789 moves a date 332 days and SSN 234567890 moves it -6 days.
 */
class OfficeKeyedDateShiftTest {

    private static final String POLICY = "{\"identifiers\":{\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]},"
            + "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftKey\":{\"filter\":\"ssn\","
            + "\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365}}]}}}";

    // Each date's text, mapped to its replacement.
    private static Map<String, String> dates(final byte[] document, final MimeType mimeType) throws Exception {
        return new OoxmlFilterService(new PhileasConfiguration(new Properties()), null)
                .filter(new Gson().fromJson(POLICY, Policy.class), new DefaultContextService(),
                        new InMemoryVectorService(), "ctx", document, mimeType, FilterOptions.defaults())
                .getExplanation().appliedSpans().stream().filter(span -> span.getFilterType() == FilterType.DATE)
                .collect(Collectors.toMap(Span::getText, Span::getReplacement));
    }

    @Test
    void aWordDocumentIsOneUnit() throws Exception {
        Assertions.assertEquals(Map.of("03/15/2020", "02/10/2021"),
                dates(OoxmlTestFixtures.docx("Patient 123-45-6789.", "Seen 03/15/2020."), MimeType.APPLICATION_DOCX));
    }

    @Test
    void eachRowMovesByItsOwnIdentifier() throws Exception {
        final byte[] workbook = OoxmlTestFixtures.xlsx(List.of(
                new String[]{"ssn", "visit"},
                new String[]{"123-45-6789", "03/15/2020"},
                new String[]{"234-56-7890", "03/16/2020"},
                new String[]{"none", "03/17/2020"}));
        Assertions.assertEquals(Map.of("03/15/2020", "02/10/2021", "03/16/2020", "03/10/2020",
                "03/17/2020", "{{{REDACTED-date}}}"), dates(workbook, MimeType.APPLICATION_XLSX));
    }

    @Test
    void aDateOutsideCellsIsRedacted() throws Exception {
        final byte[] workbook = SpreadsheetDocs.createXlsxWithLegacyComment(List.of(
                new String[]{"ssn", "visit"},
                new String[]{"123-45-6789", "03/15/2020"}), "A1", "Seen 03/16/2020.");
        Assertions.assertEquals(Map.of("03/15/2020", "02/10/2021", "03/16/2020", "{{{REDACTED-date}}}"),
                dates(workbook, MimeType.APPLICATION_XLSX));
    }

}
