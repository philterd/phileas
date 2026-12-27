/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Properties;

/** Common words close to a bundled name, with fuzzy on. https://github.com/philterd/phileas/issues/699 */
class FuzzyCommonWordsTest {

    private static final String FUZZY = "{\"fuzzy\": true}";

    private static String filter(final String identifiers, final String input) throws Exception {
        final Policy policy = new Gson().fromJson("{\"identifiers\": {" + identifiers + "}}", Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", input).getFilteredText();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "city | Please call.",
            "city | PLEASE CALL.",
            "firstName | Please call.",
            "county | State law applies.",
            "county | The State's law applies.",
            "county | The State\u2019s law applies.",
            "state | Texts were sent."
    })
    void aCommonWordIsNotAMisspelling(final String filter, final String input) throws Exception {
        Assertions.assertEquals(input, filter("\"" + filter + "\": " + FUZZY, input));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "city | He lives in Austinn. | He lives in {{{REDACTED-city}}}.",
            "city | He lives in Austin. | He lives in {{{REDACTED-city}}}.",
            "firstName | We met Robbert. | We met {{{REDACTED-first-name}}}.",
            "county | He is from Cochize. | He is from {{{REDACTED-county}}}."
    })
    void aNameIsStillReported(final String filter, final String input, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter("\"" + filter + "\": " + FUZZY, input));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'\"city\": {\"fuzzy\": true, \"terms\": [\"Pease\"]}' | {{{REDACTED-city}}} call.",
            "'\"dictionaries\": [{\"fuzzy\": true, \"sensitivity\": \"auto\", \"terms\": [\"Pease\"]}]' | {{{REDACTED-custom-dictionary}}} call.",
            "'\"city\": {\"fuzzy\": true, \"sensitivity\": \"medium\"}' | {{{REDACTED-city}}} call."
    })
    void termsAndOtherSensitivitiesAreNotAffected(final String identifiers, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(identifiers, "Please call."));
    }

}
