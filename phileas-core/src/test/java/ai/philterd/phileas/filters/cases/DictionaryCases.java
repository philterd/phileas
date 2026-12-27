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
package ai.philterd.phileas.filters.cases;

import ai.philterd.phileas.filters.cases.FilterCases.FilterSpec;
import ai.philterd.phileas.filters.cases.FilterCases.Form;
import ai.philterd.phileas.model.filtering.FilterType;

import java.util.List;

/**
 * The values and sentences the dictionary filters are tested with. {@link DictionaryCaseTest} runs every value
 * through every context in {@link Contexts}, and every sentence through its filter.
 *
 * <p>The values in {@link #SPECS} are not common words, except those a policy gives in {@code terms}. A name that is
 * also a common word, such as {@code Will} or {@code Brown}, depends on the words around it, so it is tested in
 * {@link #SENTENCES}. The rules they follow are in the documentation of each filter:
 *
 * <ul>
 *     <li>City and county: it begins with a capital letter and is in a location context.</li>
 *     <li>First name and surname: it begins with a capital letter, and is not alone at the start of a sentence or
 *     alone in all capitals.</li>
 *     <li>State and hospital: always redacted. No name in either list is a common word.</li>
 *     <li>Terms a policy gives, in {@code terms} or a custom dictionary: always redacted.</li>
 * </ul>
 *
 * <p>See issue #662.
 */
final class DictionaryCases {

    /** Fuzzy matching with the default sensitivity, auto, which reports a misspelling only when it is capitalized. */
    private static final String FUZZY = "{\"fuzzy\": true}";

    /** With {@code capitalized} too, an exact match in lowercase is not reported either. */
    private static final String CAPITALIZED = "{\"fuzzy\": true, \"capitalized\": true}";

    private DictionaryCases() {
    }

    /**
     * A sentence and what a filter redacts in it, with its defaults.
     * @param name The name used in case IDs.
     * @param policyKey The filter's key under {@code identifiers} in a policy.
     * @param type The type every span must have.
     * @param text The sentence.
     * @param redacted The parts redacted, in order. None for a sentence that must be left alone.
     */
    record Sentence(String name, String policyKey, FilterType type, String text, List<String> redacted) {
    }

    static final List<FilterSpec> SPECS = List.of(

            new FilterSpec("city", "city", FilterType.LOCATION_CITY, "city", List.of(
                    Form.of("one-word", "Austin"),
                    Form.of("lowercase", "austin"),
                    Form.of("uppercase", "AUSTIN"),
                    Form.of("two-words", "San Antonio"),
                    Form.of("wrapped", "San\nAntonio")
            )),
            new FilterSpec("city-fuzzy", "city", FilterType.LOCATION_CITY, "city", List.of(
                    Form.of("exact", "Austin"),
                    Form.of("misspelled", "Austinn"),
                    Form.of("two-words-misspelled", "San Antonnio")
            ), FUZZY),
            new FilterSpec("city-fuzzy-capitalized", "city", FilterType.LOCATION_CITY, "city", List.of(
                    Form.of("misspelled", "Austinn"),
                    Form.notRedacted("lowercase", "austin")
            ), CAPITALIZED),
            new FilterSpec("city-terms", "city", FilterType.LOCATION_CITY, "city", List.of(
                    Form.of("common-word", "mobile")
            ), "{\"terms\": [\"Mobile\"]}"),

            new FilterSpec("county", "county", FilterType.LOCATION_COUNTY, "county", List.of(
                    Form.of("one-word", "Cochise"),
                    Form.of("lowercase", "cochise"),
                    Form.of("uppercase", "COCHISE"),
                    Form.of("two-words", "San Bernardino"),
                    Form.of("wrapped", "San\nBernardino")
            )),
            new FilterSpec("county-fuzzy", "county", FilterType.LOCATION_COUNTY, "county", List.of(
                    Form.of("exact", "Cochise"),
                    Form.of("misspelled", "Cochize"),
                    Form.of("two-words-misspelled", "San Bernadino")
            ), FUZZY),
            new FilterSpec("county-fuzzy-capitalized", "county", FilterType.LOCATION_COUNTY, "county", List.of(
                    Form.of("misspelled", "Cochize"),
                    Form.notRedacted("lowercase", "cochise")
            ), CAPITALIZED),
            new FilterSpec("county-terms", "county", FilterType.LOCATION_COUNTY, "county", List.of(
                    Form.of("common-word", "bay")
            ), "{\"terms\": [\"Bay\"]}"),

            new FilterSpec("state", "state", FilterType.LOCATION_STATE, "state", List.of(
                    Form.of("one-word", "Oregon"),
                    Form.of("lowercase", "oregon"),
                    Form.of("uppercase", "OREGON"),
                    Form.of("two-words", "New Mexico"),
                    Form.of("wrapped", "New\nMexico")
            )),
            new FilterSpec("state-fuzzy", "state", FilterType.LOCATION_STATE, "state", List.of(
                    Form.of("exact", "Oregon"),
                    Form.of("misspelled", "Oregn"),
                    Form.of("two-words-misspelled", "New Mexco")
            ), FUZZY),
            new FilterSpec("state-fuzzy-capitalized", "state", FilterType.LOCATION_STATE, "state", List.of(
                    Form.of("misspelled", "Oregn"),
                    Form.notRedacted("lowercase", "oregon")
            ), CAPITALIZED),
            new FilterSpec("state-terms", "state", FilterType.LOCATION_STATE, "state", List.of(
                    Form.of("common-word", "ok")
            ), "{\"terms\": [\"OK\"]}"),

            // Every bundled hospital name has two or more words.
            new FilterSpec("hospital", "hospital", FilterType.HOSPITAL, "hospital", List.of(
                    Form.of("two-words", "Mayo Clinic"),
                    Form.of("lowercase", "mayo clinic"),
                    Form.of("uppercase", "MAYO CLINIC"),
                    Form.of("three-words", "Massachusetts General Hospital"),
                    Form.of("wrapped", "Massachusetts General\nHospital")
            )),
            new FilterSpec("hospital-fuzzy", "hospital", FilterType.HOSPITAL, "hospital", List.of(
                    Form.of("exact", "Mayo Clinic"),
                    Form.of("misspelled", "Mayo Clinc")
            ), FUZZY),
            new FilterSpec("hospital-fuzzy-capitalized", "hospital", FilterType.HOSPITAL, "hospital", List.of(
                    Form.of("misspelled", "Mayo Clinc"),
                    Form.notRedacted("lowercase", "mayo clinic")
            ), CAPITALIZED),
            new FilterSpec("hospital-terms", "hospital", FilterType.HOSPITAL, "hospital", List.of(
                    Form.of("common-word", "mercy")
            ), "{\"terms\": [\"Mercy\"]}"),

            // Every bundled first name and surname is one word.
            new FilterSpec("first-name", "firstName", FilterType.FIRST_NAME, "name", List.of(
                    Form.of("one-word", "Robert"),
                    Form.of("lowercase", "robert"),
                    Form.of("uppercase", "ROBERT")
            )),
            new FilterSpec("first-name-fuzzy", "firstName", FilterType.FIRST_NAME, "name", List.of(
                    Form.of("exact", "Robert"),
                    Form.of("misspelled", "Robbert")
            ), FUZZY),
            new FilterSpec("first-name-fuzzy-capitalized", "firstName", FilterType.FIRST_NAME, "name", List.of(
                    Form.of("misspelled", "Robbert"),
                    Form.notRedacted("lowercase", "robert")
            ), CAPITALIZED),
            new FilterSpec("first-name-terms", "firstName", FilterType.FIRST_NAME, "name", List.of(
                    Form.of("common-word", "will"),
                    Form.of("two-words", "Mary Quill")
            ), "{\"terms\": [\"Will\", \"Mary Quill\"]}"),

            new FilterSpec("surname", "surname", FilterType.SURNAME, "surname", List.of(
                    Form.of("one-word", "Johnson"),
                    Form.of("lowercase", "johnson"),
                    Form.of("uppercase", "JOHNSON")
            )),
            new FilterSpec("surname-fuzzy", "surname", FilterType.SURNAME, "surname", List.of(
                    Form.of("exact", "Johnson"),
                    Form.of("misspelled", "Jonson")
            ), FUZZY),
            new FilterSpec("surname-fuzzy-capitalized", "surname", FilterType.SURNAME, "surname", List.of(
                    Form.of("misspelled", "Jonson"),
                    Form.notRedacted("lowercase", "johnson")
            ), CAPITALIZED),
            new FilterSpec("surname-terms", "surname", FilterType.SURNAME, "surname", List.of(
                    Form.of("common-word", "brown"),
                    Form.of("two-words", "van Quill")
            ), "{\"terms\": [\"Brown\", \"Van Quill\"]}"),

            dictionary("dictionary", "", List.of(
                    Form.of("one-word", "Thornfield"),
                    Form.of("lowercase", "thornfield"),
                    Form.of("two-words", "Blue Heron"),
                    Form.of("wrapped", "Blue\nHeron"),
                    Form.of("common-word", "brown"),
                    Form.notRedacted("misspelled", "Thornfeld")
            )),
            // Unlike the other filters, a custom dictionary's default sensitivity is off, which allows no edits.
            dictionary("dictionary-fuzzy", ", \"fuzzy\": true", List.of(
                    Form.of("one-word", "Thornfield"),
                    Form.of("lowercase", "thornfield"),
                    Form.of("two-words", "Blue Heron"),
                    Form.of("common-word", "brown"),
                    Form.notRedacted("one-edit", "Thornfeld")
            )),
            dictionary("dictionary-fuzzy-medium", ", \"fuzzy\": true, \"sensitivity\": \"medium\"", List.of(
                    Form.of("one-word", "Thornfield"),
                    Form.of("one-edit", "Thornfeld"),
                    Form.of("one-edit-lowercase", "thornfeld"),
                    Form.of("one-edit-two-words", "Blue Herron"),
                    Form.notRedacted("two-edits", "Thrnfeld")
            )),
            dictionary("dictionary-fuzzy-capitalized",
                    ", \"fuzzy\": true, \"sensitivity\": \"medium\", \"capitalized\": true", List.of(
                    Form.of("one-edit", "Thornfeld"),
                    Form.notRedacted("one-edit-lowercase", "thornfeld"),
                    Form.notRedacted("exact-lowercase", "thornfield")
            )),
            dictionary("dictionary-fuzzy-low", ", \"fuzzy\": true, \"sensitivity\": \"low\"", List.of(
                    Form.of("two-edits", "Thrnfeld"),
                    Form.notRedacted("three-edits", "Thrnfel")
            )),
            dictionary("dictionary-fuzzy-high", ", \"fuzzy\": true, \"sensitivity\": \"high\"", List.of(
                    Form.of("one-word", "Thornfield"),
                    Form.notRedacted("one-edit", "Thornfeld")
            )),
            dictionary("dictionary-fuzzy-auto", ", \"fuzzy\": true, \"sensitivity\": \"auto\"", List.of(
                    Form.of("exact-lowercase", "thornfield"),
                    Form.of("two-edits", "Thronfeld"),
                    Form.notRedacted("one-edit-lowercase", "thornfeld")
            ))

    );

    static final List<Sentence> SENTENCES = List.of(

            city("verb", "Call the clinic with questions."),
            city("lowercase", "The driver was reading the mobile screen."),
            city("start-of-sentence", "Reading is fun."),
            city("lowercase-after-in", "She works in mobile sales."),
            // The cost of the rule: a city, but with nothing around it that says so.
            city("no-location-context", "The Phoenix office is closed."),
            city("after-in", "She was born in Phoenix.", "Phoenix"),
            city("before-state", "Mobile, Alabama is on the form.", "Mobile"),
            city("before-abbreviation", "Reading, PA is on the form.", "Reading"),

            county("lowercase", "The judge heard it."),
            county("lowercase-several", "The next day we had coffee by the bay with the cook."),
            county("start-of-sentence", "Lake levels are down."),
            county("before-county", "She lives in Cook County.", "Cook"),
            county("before-county-and-state", "Cook County, Illinois is on the form.", "Cook"),
            county("before-state", "Bay, Florida is on the form.", "Bay"),
            county("after-in", "She lives in Cook.", "Cook"),
            county("capitalized-verb", "He was with Officer Bell on Union Street."),
            county("heard-county", "Heard County, Georgia is on the form.", "Heard", "Georgia"),
            county("before-parish", "The Union Parish clerk called.", "Union Parish"),
            county("before-parish-only", "The Cook Parish clerk called.", "Cook"),
            county("all-capitals", "COOK COUNTY JAIL", "COOK"),
            county("list-before-counties", "Cook, Lake, and Will counties are open.", "Cook", "Lake", "Will"),
            county("before-co-and-state", "Cook Co., Illinois is on the form.", "Cook"),
            county("before-co", "Bell Co. sent a bill."),
            county("county-of", "The County of Orange is on the form.", "Orange"),
            county("counties-of", "The counties of Cook and Lake are open.", "Cook", "Lake"),
            county("after-label", "County: Orange", "Orange"),
            county("alone-on-line", "Counties:\nLake\nBay\n", "Lake", "Bay"),
            county("alone-lowercase", "lake"),
            // The cost of the rule: a county, but with nothing around it that says so.
            county("start-of-sentence-county", "Cook has a new courthouse."),

            // The bundled list has no abbreviations.
            state("abbreviations", "Send it to OK or ME, or IN or OR."),
            state("lowercase-abbreviations", "Call me or come in, ok?"),
            state("also-a-first-name", "Georgia signed it.", "Georgia"),
            state("also-a-surname", "Washington signed it.", "Washington"),

            hospital("words-in-names", "The general hospital has a clinic and a medical center."),
            hospital("start-of-sentence", "Clinic hours are posted."),
            hospital("in-a-sentence", "He was seen at Mayo Clinic today.", "Mayo Clinic"),

            firstName("lowercase", "She may pay the bill."),
            firstName("lowercase-several", "I was able to give an ace any amazing ale given the art."),
            firstName("start-of-sentence", "Will you sign the form?"),
            firstName("start-of-sentence-verb", "Grant the request."),
            firstName("abbreviations", "Hx of CA, MI, PE and DVT."),
            firstName("start-before-abbreviation", "Given ASA 81 mg PO QD."),
            firstName("in-a-sentence", "We met Grant yesterday.", "Grant"),
            firstName("after-title", "Dr. Given called.", "Given"),
            firstName("start-before-name", "Will Zzyzx signed the form.", "Will"),
            firstName("all-capitals-before-name", "WILL ZZYZX signed the form.", "WILL"),
            firstName("all-capitals-verb", "The patient WILL return."),
            firstName("all-capitals-after-comma", "Name: ZZYZX, WILL", "WILL"),
            firstName("all-capitals-abbreviation-beside-abbreviation", "Hx of MI CVA."),
            firstName("all-capitals-abbreviation-before-name", "ASA SMITH signed the form.", "ASA", "SMITH"),
            firstName("abbreviation-as-name", "Asa Zzyzx signed the form.", "Asa"),
            firstName("after-initial", "J. Grant called.", "Grant"),
            firstName("start-before-initial", "Grant T. Zzyzx called.", "Grant"),
            firstName("start-before-i", "May I leave?"),
            firstName("start-of-second-sentence", "He left. Will you?"),
            firstName("after-label", "Name: Grant", "Grant"),
            firstName("alone", "Grant", "Grant"),
            firstName("alone-on-line", "Present:\nGrant\nHope\n", "Grant", "Hope"),
            firstName("start-after-blank-line", "Hello,\n\nWill you sign?"),
            firstName("wrapped-line", "We met with\nGrant about it.", "Grant"),
            firstName("start-before-apostrophe-name", "May O'Brien called.", "May"),
            firstName("start-before-comma-and-name", "Grant, Robert", "Grant", "Robert"),
            firstName("start-before-number", "Grant   34   M", "Grant"),
            firstName("after-abbreviated-title", "Seen today. Pt. Grant called.", "Grant"),
            firstName("after-for-example", "Family members (e.g. Grant) came.", "Grant"),
            firstName("start-after-quotation", "He said \"yes.\" Will you go?"),
            firstName("start-after-bullet", "\u2022 Any pain?"),
            firstName("all-capitals-before-apostrophe-name", "WILL O'BRIEN signed the form.", "WILL"),
            firstName("all-capitals-after-label", "PATIENT: WILL", "WILL"),
            // Words that are usually names when they are capitalized, and that are always names.
            firstName("usually-a-name", "Rose and Mark called. The sun rose above the mark.", "Rose", "Mark"),
            firstName("always-a-name", "John called. He met peter.", "John", "peter"),
            // The cost of the rule: a name, but with nothing around it that says so.
            firstName("start-of-sentence-name", "Grant called."),

            surname("lowercase", "The brown fence is young."),
            surname("lowercase-several", "The price is long."),
            surname("start-of-sentence", "Price is not a factor."),
            surname("after-title", "Mr. Brown is here.", "Brown"),
            surname("after-first-name", "We met Robert Brown.", "Brown"),
            surname("before-first-name", "Brown, Robert is on the form.", "Brown"),
            surname("all-capitals-after-name", "ROBERT BROWN signed the form.", "BROWN"),
            surname("all-capitals-verb", "The benefits are LONG."),
            surname("all-capitals-before-comma-and-name", "BROWN, ROBERT", "BROWN"),
            surname("all-capitals-after-label", "SURNAME: BROWN", "BROWN"),
            surname("start-before-first-name", "Brown Robert is on the form.", "Brown"),
            surname("start-before-colon", "Price: to be decided."),
            surname("start-of-second-sentence", "She left. Long lines formed."),
            surname("alone", "Brown", "Brown"),
            surname("alone-on-line", "Present:\nBrown\nYoung\n", "Brown", "Young"),
            // Words that are usually names when they are capitalized, and that are always names.
            surname("usually-a-name", "Smith called. The smith and the miller left.", "Smith"),
            surname("always-a-name", "Rogers called. He met martin.", "Rogers", "martin"),
            // The cost of the rule: a name, but with nothing around it that says so.
            surname("start-of-sentence-name", "Brown called.")

    );

    /** The policy that turns on a spec's filter, with the spec's options. */
    static String policy(final FilterSpec spec) {
        return policy(spec.policyKey(), spec.options());
    }

    static String policy(final String policyKey, final String options) {
        return "{\"name\": \"dictionary-cases\", \"identifiers\": {\"" + policyKey + "\": " + options + "}}";
    }

    private static FilterSpec dictionary(final String name, final String options, final List<Form> forms) {
        return new FilterSpec(name, "dictionaries", FilterType.CUSTOM_DICTIONARY, "code name", forms,
                "[{\"terms\": [\"Thornfield\", \"Blue Heron\", \"Brown\"]" + options + "}]");
    }

    private static Sentence city(final String name, final String text, final String... redacted) {
        return new Sentence(name, "city", FilterType.LOCATION_CITY, text, List.of(redacted));
    }

    private static Sentence county(final String name, final String text, final String... redacted) {
        return new Sentence(name, "county", FilterType.LOCATION_COUNTY, text, List.of(redacted));
    }

    private static Sentence state(final String name, final String text, final String... redacted) {
        return new Sentence(name, "state", FilterType.LOCATION_STATE, text, List.of(redacted));
    }

    private static Sentence hospital(final String name, final String text, final String... redacted) {
        return new Sentence(name, "hospital", FilterType.HOSPITAL, text, List.of(redacted));
    }

    private static Sentence firstName(final String name, final String text, final String... redacted) {
        return new Sentence(name, "firstName", FilterType.FIRST_NAME, text, List.of(redacted));
    }

    private static Sentence surname(final String name, final String text, final String... redacted) {
        return new Sentence(name, "surname", FilterType.SURNAME, text, List.of(redacted));
    }

}
