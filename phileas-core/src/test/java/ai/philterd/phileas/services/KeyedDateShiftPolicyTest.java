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
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.CsvFilterService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * A date filter's SHIFT with a shiftKey moves every date in a unit by the offset of the identifier found in it. The
 * expected dates use offsets computed with Python's hmac module: under "test-key" with 1 to 365 days, SSN 123456789
 * moves a date 332 days and SSN 234567890 moves it -6 days.
 */
class KeyedDateShiftPolicyTest {

    private static final String SSN = "\"ssn\":{\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]}";

    private static String shiftKey(final String settings) {
        return "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftKey\":{" + settings + "}}]}";
    }

    private static final String SSN_KEY = shiftKey("\"filter\":\"ssn\",\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365");

    private static Policy policy(final String... identifiers) {
        return new Gson().fromJson("{\"identifiers\":{" + String.join(",", identifiers) + "}}", Policy.class);
    }

    private static String filter(final Policy policy, final String input) throws Exception {
        return filter(policy, input, FilterOptions.defaults());
    }

    private static String filter(final Policy policy, final String input, final FilterOptions options) throws Exception {
        final PlainTextFilterService service = new PlainTextFilterService(
                new PhileasConfiguration(new Properties()), new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(policy, "context", input, options).getFilteredText();
    }

    private static void assertRefused(final String message, final String... identifiers) {
        final Exception e = Assertions.assertThrows(Exception.class,
                () -> filter(policy(identifiers), "Seen 03/15/2020."));
        Throwable cause = e;
        while (cause != null && (cause.getMessage() == null || !cause.getMessage().contains("shiftKey"))) {
            cause = cause.getCause();
        }
        Assertions.assertNotNull(cause, "not refused for its shiftKey: " + e);
        Assertions.assertTrue(cause.getMessage().contains(message), cause.getMessage());
    }

    @Test
    void everyDateMovesByTheIdentifiersOffset() throws Exception {
        Assertions.assertEquals("Patient {{{REDACTED-ssn}}} was seen 02/10/2021 and again on 2021-02-27.",
                filter(policy(SSN, SSN_KEY), "Patient 123-45-6789 was seen 03/15/2020 and again on 2020-04-01."));
    }

    @Test
    void aDateBeforeTheIdentifierMovesToo() throws Exception {
        Assertions.assertEquals("Seen 03/09/2020 by {{{REDACTED-ssn}}}.",
                filter(policy(SSN, SSN_KEY), "Seen 03/15/2020 by 234-56-7890."));
    }

    @Test
    void theSameIdentifierWrittenDifferentlyGivesTheSameOffset() throws Exception {
        Assertions.assertEquals("Patient {{{REDACTED-ssn}}} ({{{REDACTED-ssn}}}) was seen 02/10/2021.",
                filter(policy(SSN, SSN_KEY), "Patient 123-45-6789 (123 45 6789) was seen 03/15/2020."));
    }

    @Test
    void withoutTheIdentifierDatesAreRedacted() throws Exception {
        Assertions.assertEquals("Seen {{{REDACTED-date}}}.", filter(policy(SSN, SSN_KEY), "Seen 03/15/2020."));
    }

    @Test
    void anIgnoredIdentifierDoesNotCount() throws Exception {
        final String ssn = "\"ssn\":{\"ignored\":[\"123456789\"],\"ssnFilterStrategies\":[{\"strategy\":\"REDACT\"}]}";
        Assertions.assertEquals("Patient {{{REDACTED-ssn}}} was seen 02/10/2021.",
                filter(policy(SSN, SSN_KEY), "Patient 123456789 was seen 03/15/2020."));
        Assertions.assertEquals("Patient 123456789 was seen {{{REDACTED-date}}}.",
                filter(policy(ssn, SSN_KEY), "Patient 123456789 was seen 03/15/2020."));
    }

    @Test
    void twoDifferentIdentifiersRedactDatesByDefault() throws Exception {
        Assertions.assertEquals("{{{REDACTED-ssn}}} and {{{REDACTED-ssn}}} were seen {{{REDACTED-date}}}.",
                filter(policy(SSN, SSN_KEY), "123-45-6789 and 234-56-7890 were seen 03/15/2020."));
    }

    @Test
    void twoDifferentIdentifiersUseTheFirstWhenAsked() throws Exception {
        final String first = shiftKey("\"filter\":\"ssn\",\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365,"
                + "\"whenAmbiguous\":\"FIRST\"");
        Assertions.assertEquals("{{{REDACTED-ssn}}} and {{{REDACTED-ssn}}} were seen 02/10/2021.",
                filter(policy(SSN, first), "123-45-6789 and 234-56-7890 were seen 03/15/2020."));
        Assertions.assertEquals("{{{REDACTED-ssn}}} and {{{REDACTED-ssn}}} were seen 03/09/2020.",
                filter(policy(SSN, first), "234-56-7890 and 123-45-6789 were seen 03/15/2020."));
    }

    @Test
    void aCallersValueIsUsedInPlaceOfOneInTheText() throws Exception {
        final FilterOptions options = FilterOptions.defaults().withShiftKeyValue(" 234567890 ");
        Assertions.assertEquals("Seen 03/09/2020.", filter(policy(SSN, SSN_KEY), "Seen 03/15/2020.", options));
        Assertions.assertEquals("{{{REDACTED-ssn}}} was seen 03/09/2020.",
                filter(policy(SSN, SSN_KEY), "123-45-6789 was seen 03/15/2020.", options));
    }

    @Test
    void aBlankCallersValueIsIgnored() throws Exception {
        Assertions.assertEquals("Seen {{{REDACTED-date}}}.",
                filter(policy(SSN, SSN_KEY), "Seen 03/15/2020.", FilterOptions.defaults().withShiftKeyValue("  ")));
    }

    @Test
    void theKeyCanComeFromTheEnvironment() throws Exception {
        final String home = System.getenv("HOME");
        Assumptions.assumeTrue(home != null && !home.isEmpty());
        final String fromEnv = shiftKey("\"filter\":\"ssn\",\"key\":\"env:HOME\",\"minDays\":1,\"maxDays\":365");
        final String literal = shiftKey("\"filter\":\"ssn\",\"key\":" + new Gson().toJson(home) + ",\"minDays\":1,\"maxDays\":365");
        final String input = "Patient 123-45-6789 was seen 03/15/2020.";
        Assertions.assertEquals(filter(policy(SSN, literal), input), filter(policy(SSN, fromEnv), input));
    }

    @Test
    void aCustomIdentifierCanBeTheKeyAndIsLowercasedWhenCaseInsensitive() throws Exception {
        final String identifier = "\"identifiers\":[{\"classification\":\"subject\",\"pattern\":\"\\\\bS-[A-Za-z0-9]+\\\\b\","
                + "\"caseSensitive\":false,\"identifierFilterStrategies\":[{\"strategy\":\"REDACT\"}]}]";
        final String key = shiftKey("\"classification\":\"subject\",\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365");
        final String upper = filter(policy(identifier, key), "Subject S-ABC seen 03/15/2020.");
        final String lower = filter(policy(identifier, key), "Subject s-abc seen 03/15/2020.");
        Assertions.assertFalse(upper.contains("03/15/2020"), upper);
        Assertions.assertFalse(upper.contains("REDACTED-date"), upper);
        Assertions.assertEquals(upper.substring(upper.indexOf("seen")), lower.substring(lower.indexOf("seen")));
    }

    @Test
    void aClassificationWithACaseSensitiveIdentifierIsNotLowercased() throws Exception {
        final String identifiers = "\"identifiers\":["
                + "{\"classification\":\"subject\",\"pattern\":\"\\\\bS-[A-Za-z0-9]+\\\\b\",\"caseSensitive\":false,"
                + "\"identifierFilterStrategies\":[{\"strategy\":\"REDACT\"}]},"
                + "{\"classification\":\"subject\",\"pattern\":\"\\\\bT-[0-9]+\\\\b\",\"caseSensitive\":true,"
                + "\"identifierFilterStrategies\":[{\"strategy\":\"REDACT\"}]}]";
        final String key = shiftKey("\"classification\":\"subject\",\"key\":\"test-key\",\"minDays\":1,\"maxDays\":365");
        final String upper = filter(policy(identifiers, key), "Subject S-ABC seen 03/15/2020.");
        final String lower = filter(policy(identifiers, key), "Subject s-abc seen 03/15/2020.");
        Assertions.assertFalse(upper.contains("REDACTED-date"), upper);
        Assertions.assertFalse(lower.contains("REDACTED-date"), lower);
        Assertions.assertNotEquals(upper.substring(upper.indexOf("seen")), lower.substring(lower.indexOf("seen")));
    }

    @Test
    void eachCsvRowMovesByItsOwnIdentifier() throws Exception {
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] csv = "ssn,visit\n123-45-6789,03/15/2020\n234-56-7890,03/15/2020\nnone,03/15/2020\n"
                .getBytes(StandardCharsets.UTF_8);
        final String out = new String(service.filter(policy(SSN, SSN_KEY), "context", csv, MimeType.TEXT_CSV)
                .getDocument(), StandardCharsets.UTF_8);
        final String[] rows = out.split("\\R");
        Assertions.assertTrue(rows[1].endsWith("02/10/2021"), out);
        Assertions.assertTrue(rows[2].endsWith("03/09/2020"), out);
        Assertions.assertTrue(rows[3].contains("REDACTED-date"), out);
    }

    @Test
    void aCallersValueAppliesToEveryRowOfACsvDocument() throws Exception {
        final CsvFilterService service = new CsvFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final byte[] csv = "ssn,visit\n123-45-6789,03/15/2020\nnone,03/16/2020\n".getBytes(StandardCharsets.UTF_8);
        final String out = new String(service.filter(policy(SSN, SSN_KEY), new DefaultContextService(),
                new InMemoryVectorService(), "context", csv, MimeType.TEXT_CSV,
                FilterOptions.defaults().withShiftKeyValue("234567890")).getDocument(), StandardCharsets.UTF_8);
        final String[] rows = out.split("\\R");
        Assertions.assertTrue(rows[1].endsWith("03/09/2020"), out);
        Assertions.assertTrue(rows[2].endsWith("03/10/2020"), out);
    }

    @Test
    void aPolicyMustNameAConfiguredFilter() {
        assertRefused("which is not configured", SSN_KEY);
        assertRefused("does not identify one subject",
                SSN, shiftKey("\"filter\":\"date\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2"));
        assertRefused("which no custom identifier",
                SSN, shiftKey("\"classification\":\"subject\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2"));
        assertRefused("exactly one of filter",
                SSN, shiftKey("\"key\":\"k\",\"minDays\":1,\"maxDays\":2"));
        assertRefused("exactly one of filter",
                SSN, shiftKey("\"filter\":\"ssn\",\"classification\":\"x\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2"));
    }

    @Test
    void aPolicyMustHaveAKeyAndAValidWindow() {
        assertRefused("needs a key", SSN, shiftKey("\"filter\":\"ssn\",\"minDays\":1,\"maxDays\":2"));
        assertRefused("which is not set or is empty", SSN,
                shiftKey("\"filter\":\"ssn\",\"key\":\"env:PHILEAS_UNSET_SHIFT_KEY_FOR_TEST\",\"minDays\":1,\"maxDays\":2"));
        assertRefused("needs minDays and maxDays", SSN, shiftKey("\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":1"));
        assertRefused("1 <= minDays <= maxDays", SSN, shiftKey("\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":0,\"maxDays\":2"));
        assertRefused("1 <= minDays <= maxDays", SSN, shiftKey("\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":3,\"maxDays\":2"));
    }

    @Test
    void aPolicyCannotCombineAShiftKeyWithAnotherShiftOrStrategy() {
        final String settings = "\"shiftKey\":{\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2}";
        assertRefused("cannot be combined", SSN,
                "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftDays\":3," + settings + "}]}");
        assertRefused("cannot be combined", SSN,
                "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"SHIFT\",\"shiftRandom\":true," + settings + "}]}");
        assertRefused("applies only to the SHIFT strategy", SSN,
                "\"date\":{\"dateFilterStrategies\":[{\"strategy\":\"REDACT\"," + settings + "}]}");
        assertRefused("whenAmbiguous is LAST", SSN,
                shiftKey("\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2,\"whenAmbiguous\":\"LAST\""));
        assertRefused("whenMissing is KEEP", SSN,
                shiftKey("\"filter\":\"ssn\",\"key\":\"k\",\"minDays\":1,\"maxDays\":2,\"whenMissing\":\"KEEP\""));
    }

}
