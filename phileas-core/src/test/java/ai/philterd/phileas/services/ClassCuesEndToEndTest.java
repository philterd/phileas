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
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Properties;

/** Conditions on the class of a date, a street address, or a ZIP code, and the {@code classCues} that decide it. */
public class ClassCuesEndToEndTest {

    private static final String HOME = "residential";
    private static final String OFFICE = "organizational";
    private static final String UNKNOWN = "role-unknown";

    private static String strategies(final String... classes) {
        final StringBuilder json = new StringBuilder("[");
        for (final String name : classes) {
            json.append("{\"condition\":\"token is \\\"").append(name).append("\\\"\",\"strategy\":\"STATIC_REPLACE\",")
                    .append("\"staticReplacement\":\"<").append(name).append(">\"},");
        }
        return json.append("{\"strategy\":\"STATIC_REPLACE\",\"staticReplacement\":\"<none>\"}]").toString();
    }

    private static String street(final String options) {
        return "\"streetAddress\":{" + options + "\"streetAddressFilterStrategies\":" + strategies(HOME, OFFICE, UNKNOWN) + "}";
    }

    private static String zip(final String options) {
        return "\"zipCode\":{" + options + "\"zipCodeFilterStrategies\":" + strategies(HOME, OFFICE, UNKNOWN) + "}";
    }

    private static String date(final String options) {
        return "\"date\":{" + options + "\"dateFilterStrategies\":"
                + strategies("birthdate", "deathdate") + "}";
    }

    private static String filter(final String identifiers, final String text) {
        final Policy policy = new Gson().fromJson("{\"identifiers\":{" + identifiers + "}}", Policy.class);
        try {
            return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                    new InMemoryVectorService(), null).filter(policy, "context", text).getFilteredText();
        } catch (final RuntimeException ex) {
            throw ex;
        } catch (final Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void assertStreet(final String expected, final String text) {
        Assertions.assertTrue(filter(street(""), text).contains("<" + expected + ">"), text + " -> " + filter(street(""), text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pat Avery resides at 12 Elm Street.",
            "Pat Avery, RESIDING AT: 12 Elm Street",
            "Pat Avery resides\nat 12 Elm Street",
            "12 Elm Street is the home address on file",
            "Cole LLP\n200 Oak Avenue, his home address"})
    public void anAddressNearAResidentialCueIsResidential(final String text) {
        assertStreet(HOME, text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Cole LLP, 200 Oak Avenue",
            "Cole L.L.P. | 200 Oak Avenue",
            "Cole PLLC\n\n200 Oak Avenue",
            "Law Office of Dana Cole, 200 Oak Avenue",
            "LAW OFFICES OF DANA COLE\n200 Oak Avenue",
            "Law Offices of J. O'Neil & Sons, 200 Oak Avenue",
            "Law Offices of Avery and Cole-Smith\n200 Oak Avenue",
            "Bar No. 12345\n200 Oak Avenue"})
    public void anAddressRightAfterAnOrganizationalCueIsOrganizational(final String text) {
        assertStreet(OFFICE, text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pat Avery, 12 Elm Street",
            "12 Elm Street",
            "Cole LLP represents Pat Avery, 12 Elm Street",
            "Pat Avery, 12 Elm Street, client of Cole LLP",
            "Law Offices of Dana Cole for Pat Avery, 12 Elm Street",
            "LAW OFFICES OF DANA COLE FOR PAT AVERY, 12 Elm Street",
            "Law Offices of Dana Cole, Pat Avery, 12 Elm Street",
            "Law Offices of Dana Cole, attorney for Pat Avery, 12 Elm Street",
            "Law Offices of Dana Cole\nPat Avery\n12 Elm Street",
            "Law Offices of Dana Cole represent Pat Avery, 12 Elm Street",
            "Bar No. pending, 12 Elm Street",
            "Scallpel 12 Elm Street"})
    public void anyOtherAddressIsRoleUnknown(final String text) {
        assertStreet(UNKNOWN, text);
    }

    @Test
    public void isNotIsSatisfiedByEveryOtherClass() {
        final String identifiers = "\"streetAddress\":{\"streetAddressFilterStrategies\":[{\"condition\":"
                + "\"token is not \\\"organizational\\\"\",\"strategy\":\"STATIC_REPLACE\",\"staticReplacement\":\"<x>\"}]}";
        Assertions.assertEquals("Cole LLP, 200 Oak Avenue. Pat Avery, <x>",
                filter(identifiers, "Cole LLP, 200 Oak Avenue. Pat Avery, 12 Elm Street"));
    }

    @Test
    public void aZipCodeTakesTheClassOfTheStreetAddressBeforeIt() {
        Assertions.assertEquals("Cole LLP, <organizational>, Salem, OR <organizational>",
                filter(street("") + "," + zip(""), "Cole LLP, 200 Oak Avenue, Salem, OR 97301"));
        // The policy does not have to redact street addresses.
        Assertions.assertEquals("Pat Avery resides at 12 Elm Street\nSalem, OR <residential>",
                filter(zip(""), "Pat Avery resides at 12 Elm Street\nSalem, OR 97301"));
    }

    @Test
    public void aZipCodeWithNoOrSeveralStreetAddressesIsRoleUnknown() {
        Assertions.assertEquals("ZIP <role-unknown>", filter(zip(""), "ZIP 97301"));
        // Cue words around the ZIP code itself do not count.
        Assertions.assertEquals("Cole LLP, Salem, OR <role-unknown>", filter(zip(""), "Cole LLP, Salem, OR 97301"));
        Assertions.assertEquals("Cole LLP, 200 Oak Avenue, 12 Elm Street, OR <role-unknown>",
                filter(zip(""), "Cole LLP, 200 Oak Avenue, 12 Elm Street, OR 97301"));
        // Five words before a ZIP code are in its window, and six are not.
        Assertions.assertEquals("Cole LLP, 200 Oak Avenue, one two three four <organizational>",
                filter(zip(""), "Cole LLP, 200 Oak Avenue, one two three four 97301"));
        Assertions.assertEquals("Cole LLP, 200 Oak Avenue, one two three four five <role-unknown>",
                filter(zip(""), "Cole LLP, 200 Oak Avenue, one two three four five 97301"));
    }

    @Test
    public void aZipCodeUsesTheStreetAddressFiltersCuesEvenWhenItIsDisabled() {
        final String cues = "\"classCues\":{\"organizational\":{\"cueWords\":[\"Community Clinic\"]}},";
        final String text = "Salem Community Clinic, 200 Oak Avenue, Salem, OR 97301";
        Assertions.assertEquals("Salem Community Clinic, 200 Oak Avenue, Salem, OR <organizational>",
                filter(street(cues + "\"enabled\":false,") + "," + zip(""), text));
        Assertions.assertEquals("Salem Community Clinic, 200 Oak Avenue, Salem, OR <role-unknown>", filter(zip(""), text));
    }

    @Test
    public void classCuesAddToTheDefaults() {
        final String cues = "\"classCues\":{\"residential\":{\"cueWords\":[\"care of\"]},"
                + "\"organizational\":{\"cueWords\":[\"Community Health Clinic\"]}},";
        Assertions.assertEquals("Pat Avery, care of <residential>", filter(street(cues), "Pat Avery, care of 12 Elm Street"));
        Assertions.assertEquals("COMMUNITY HEALTH CLINIC: <organizational>", filter(street(cues), "COMMUNITY HEALTH CLINIC: 200 Oak Avenue"));
        // An organizational cue a policy adds also counts only right before the address.
        Assertions.assertEquals("Community Health Clinic patient, <role-unknown>",
                filter(street(cues), "Community Health Clinic patient, 12 Elm Street"));
        Assertions.assertEquals("Cole LLP, <organizational>", filter(street(cues), "Cole LLP, 200 Oak Avenue"));
    }

    @Test
    public void classCuesReplaceTheDefaults() {
        final String cues = "\"classCues\":{\"organizational\":{\"defaultCueWords\":false,\"cueWords\":[\"Clinic\"]}},";
        Assertions.assertEquals("Cole LLP, <role-unknown>", filter(street(cues), "Cole LLP, 200 Oak Avenue"));
        Assertions.assertEquals("Salem Clinic, <organizational>", filter(street(cues), "Salem Clinic, 200 Oak Avenue"));
        // The other class keeps its defaults.
        Assertions.assertEquals("Pat Avery resides at <residential>", filter(street(cues), "Pat Avery resides at 12 Elm Street"));
    }

    @Test
    public void dateClassCuesMatchAsWholeWords() {
        final String cues = "\"classCues\":{\"birthdate\":{\"cueWords\":[\"nac\"]},"
                + "\"deathdate\":{\"defaultCueWords\":false,\"cueWords\":[\"expired on\"]}},";
        Assertions.assertEquals("NAC. <birthdate>", filter(date(cues), "NAC. 05/22/1990"));
        Assertions.assertEquals("Monaco visit <none>", filter(date(cues), "Monaco visit 05/22/2010"));
        Assertions.assertEquals("born <birthdate>", filter(date(cues), "born 05/22/1990"));
        Assertions.assertEquals("expired on <deathdate>", filter(date(cues), "expired on 05/22/2010"));
        Assertions.assertEquals("died <none>", filter(date(cues), "died 05/22/2010"));
    }

    @Test
    public void defaultDateCuesStillMatchInsideLongerWords() {
        Assertions.assertEquals("newborn visit <birthdate>", filter(date(""), "newborn visit 05/22/1990"));
        Assertions.assertEquals("D.O.B. <birthdate>", filter(date(""), "D.O.B. 05/22/1990"));
        Assertions.assertEquals("visit <none>", filter(date(""), "visit 05/22/1990"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"#", "", " - "})
    public void aCueWordWithNoLetterOrDigitRefusesThePolicy(final String cueWord) {
        final IllegalArgumentException ex = Assertions.assertThrows(IllegalArgumentException.class, () ->
                filter(street("\"classCues\":{\"residential\":{\"cueWords\":[\"" + cueWord + "\"]}},"), "12 Elm Street"));
        Assertions.assertEquals("classCues of streetAddress has a cue word for \"residential\" with no letter or digit, "
                + "so it could not match a word.", ex.getMessage());
    }

    @Test
    public void turningOffTheDefaultsWithNoCueWordsRefusesThePolicy() {
        final IllegalArgumentException ex = Assertions.assertThrows(IllegalArgumentException.class, () ->
                filter(date("\"classCues\":{\"deathdate\":{\"defaultCueWords\":false}},"), "05/22/2010"));
        Assertions.assertEquals("classCues of date sets defaultCueWords to false with no cueWords for \"deathdate\", "
                + "so no value could be in that class.", ex.getMessage());
    }

    @Test
    public void cuesForAnUnknownClassRefuseThePolicy() {
        for (final String name : List.of("birthdate", "role-unknown", "Residential")) {
            final IllegalArgumentException ex = Assertions.assertThrows(IllegalArgumentException.class, () ->
                    filter(street("\"classCues\":{\"" + name + "\":{\"cueWords\":[\"a\"]}},"), "12 Elm Street"), name);
            Assertions.assertEquals("classCues of streetAddress sets \"" + name + "\", which is not one of its classes: "
                    + "organizational, residential.", ex.getMessage());
        }
    }

    @Test
    public void classesDoNotChangeWhatIsFound() throws Exception {
        final String text = "Cole LLP, 200 Oak Avenue, Salem, OR 97301. Pat Avery, born 05/22/1990, resides at 12 Elm Street, Apt 4B, "
                + "PO Box 56, Salem 97302. 1 Main St 2 Oak Rd 97303";
        Assertions.assertEquals(positions("\"date\":{},\"streetAddress\":{},\"zipCode\":{}", text),
                positions(date("") + "," + street("") + "," + zip(""), text));
    }

    private static List<String> positions(final String identifiers, final String text) throws Exception {
        final Policy policy = new Gson().fromJson("{\"identifiers\":{" + identifiers + "}}", Policy.class);
        final List<Span> spans = new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text).getExplanation().appliedSpans();
        Assertions.assertFalse(spans.isEmpty());
        return spans.stream().map(span -> span.getCharacterStart() + "-" + span.getCharacterEnd() + " " + span.getFilterType())
                .sorted().toList();
    }

}
