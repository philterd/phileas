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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Properties;

/** An exact dictionary match finds a term before a possessive 's, and leaves the 's in the text. See issue #92. */
class DictionaryPossessiveTest {

    private static String filter(final String identifiers, final String text) throws Exception {
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(new Gson().fromJson("{\"identifiers\": {" + identifiers + "}}", Policy.class), "context", text)
                .getFilteredText();
    }

    private static String dictionary(final String settings) {
        return "\"dictionaries\": [{\"terms\": [\"Smith\", \"New York\", \"St. Mary's\", \"Mary\"]" + settings + "}]";
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            "firstName": {}                      | We met Robert's wife.       | We met {{{REDACTED-first-name}}}'s wife.
            "surname": {"terms": ["Smith"]}      | We saw Smith's car.         | We saw {{{REDACTED-surname}}}'s car.
            "city": {}                           | She likes Boston's suburbs. | She likes {{{REDACTED-city}}}'s suburbs.
            "county": {"terms": ["Fairfax"]}     | It is in Fairfax's courts.  | It is in {{{REDACTED-county}}}'s courts.
            "state": {}                          | It is in Texas's courts.    | It is in {{{REDACTED-state}}}'s courts.
            "hospital": {"terms": ["Mercy"]}     | We saw Mercy's clinic.      | We saw {{{REDACTED-hospital}}}'s clinic.
            "dictionaries": [{"terms": ["Smith"]}] | We saw Smith's car.       | We saw {{{REDACTED-custom-dictionary}}}'s car.
            """, quoteCharacter = '`')
    void aTermBeforeAPossessiveIsFound(final String identifiers, final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(identifiers, text));
        Assertions.assertEquals(expected.replace('\'', '\u2019'), filter(identifiers, text.replace('\'', '\u2019')));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            SMITH'S CAR            | {{{REDACTED-custom-dictionary}}}'S CAR
            the car is Smith's.    | the car is {{{REDACTED-custom-dictionary}}}'s.
            (Smith's, not mine)    | ({{{REDACTED-custom-dictionary}}}'s, not mine)
            New York's streets     | {{{REDACTED-custom-dictionary}}}'s streets
            at St. Mary's today    | at {{{REDACTED-custom-dictionary}}} today
            at St. Mary's.         | at {{{REDACTED-custom-dictionary}}}.
            Mary's car             | {{{REDACTED-custom-dictionary}}}'s car
            """, quoteCharacter = '`')
    void thePossessiveIsNotPartOfTheTerm(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(dictionary(""), text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            The Smiths' house
            The Smiths house
            Smithson's house
            Smith'd house
            a 's alone
            """, quoteCharacter = '`')
    void otherEndingsAreNotFound(final String text) throws Exception {
        Assertions.assertEquals(text, filter(dictionary(""), text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            "firstName": {} | She read the bill's terms.   | She read the bill's terms.
            "firstName": {} | We met Grant's wife.         | We met {{{REDACTED-first-name}}}'s wife.
            "surname": {}   | Mr. Brown's here.            | Mr. {{{REDACTED-surname}}}'s here.
            "county": {}    | The day's work is done.      | The day's work is done.
            "county": {}    | She lives in Cook's suburbs. | She lives in {{{REDACTED-county}}}'s suburbs.
            "city": {}      | The call's over.             | The call's over.
            """, quoteCharacter = '`')
    void aBundledCommonWordStillHasToBeUsedAsANameOrPlace(final String identifiers, final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, filter(identifiers, text));
    }

    @Test
    void anIgnoredTermIsComparedWithoutThePossessive() throws Exception {
        for(final String settings : new String[]{", \"ignored\": [\"Smith\"]", ", \"ignoredPatterns\": [{\"pattern\": \"Smith\"}]"}) {
            Assertions.assertEquals("Smith's car and Smith", filter(dictionary(settings), "Smith's car and Smith"));
            Assertions.assertEquals("Smith\u2019s car", filter(dictionary(settings), "Smith\u2019s car"));
        }
    }

}
