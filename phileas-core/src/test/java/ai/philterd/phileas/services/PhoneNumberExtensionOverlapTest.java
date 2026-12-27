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
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Properties;

/** An extension with other filters, and its random replacement. https://github.com/philterd/phileas/issues/621 */
public class PhoneNumberExtensionOverlapTest {

    private static final String EXTENSION = "\"phoneNumberExtension\": {}";

    private static String filter(final String identifiers, final String input) throws Exception {
        final Policy policy = new Gson().fromJson("{\"identifiers\": {" + identifiers + "}}", Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null)
                .filter(policy, "context", input).getFilteredText();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "lease extension 5 January 2026 signed | lease extension 10 January 2026 signed",
            "lease extension 12/31/2026 signed | lease extension 01/05/2027 signed",
            "call 555-0100 ext. 1234 today | call 555-0100 {{{REDACTED-phone-number-extension}}} today"
    })
    void aDateKeepsItsStrategy(final String input, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(EXTENSION + ", \"date\": {\"dateFilterStrategies\": "
                + "[{\"strategy\": \"SHIFT\", \"shiftDays\": 5}]}", input));
    }

    @Test
    void aZipCodeKeepsItsStrategy() throws Exception {
        Assertions.assertEquals("100 River Road Ext 121**", filter(EXTENSION + ", \"zipCode\": {\"zipCodeFilterStrategies\": "
                + "[{\"strategy\": \"TRUNCATE\", \"truncateLeaveCharacters\": 3}]}", "100 River Road Ext 12180"));
    }

    @Test
    void theOtherFiltersValueIsWhole() throws Exception {
        Assertions.assertEquals("extension {{{REDACTED-ssn}}}", filter(EXTENSION + ", \"ssn\": {}", "extension 123 45 6789"));
        Assertions.assertEquals("extension {{{REDACTED-phone-number}}}",
                filter(EXTENSION + ", \"phoneNumber\": {}", "extension 212 555 0123"));
    }

    @Test
    void aRandomReplacementKeepsTheKeyword() throws Exception {
        final String filtered = filter("\"phoneNumberExtension\": {\"phoneNumberExtensionFilterStrategies\": "
                + "[{\"strategy\": \"RANDOM_REPLACE\"}]}", "call ext. 1234 or Extension 1234");
        Assertions.assertTrue(filtered.matches("call ext\\. (\\d{4}) or Extension \\1"), filtered);
        Assertions.assertFalse(filtered.contains("1234"), filtered);
    }

}
