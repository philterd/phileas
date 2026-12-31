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

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.filtering.TextFilterResult;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.IntStream;

/** A term is found when punctuation joins it to other text with no space between. See issue #715. */
class DictionaryJoinedTermTest {

    private static final List<Map<String, String>> REDACT =
            List.of(Map.of("strategy", "STATIC_REPLACE", "staticReplacement", "*"));

    private static TextFilterResult run(final Map<String, Object> identifiers, final String text) throws Exception {
        final Gson gson = new Gson();
        final Policy policy = gson.fromJson(gson.toJson(Map.of("identifiers", identifiers)), Policy.class);
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text);
    }

    private static String custom(final String text, final String... terms) throws Exception {
        return run(Map.of("dictionaries", List.of(Map.of("terms", terms, "customFilterStrategies", REDACT))), text)
                .getFilteredText();
    }

    /** The text with each part that the bundled lists redact as "*", with the lists that ship (see {@link ShippedLists}). */
    private static String bundled(final String text) throws Exception {
        final StringBuilder filtered = new StringBuilder();
        int from = 0;
        for (final String span : ShippedLists.redacted("{\"identifiers\": {\"firstName\": {}, \"surname\": {}, \"city\": {}, "
                + "\"county\": {}, \"state\": {}, \"hospital\": {}}}", text)) {
            final String[] range = span.substring(span.lastIndexOf(' ') + 1).split("-");
            filtered.append(text, from, Integer.parseInt(range[0])).append('*');
            from = Integer.parseInt(range[1]);
        }
        return filtered.append(text.substring(from)).toString();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "codename:Redwood | codename:*",
            "Redwood:x | *:x",
            "Redwood/Lee | */Lee",
            "Redwood-Lee | *-Lee",
            "Redwood,Lee | *,Lee",
            "memo.Redwood | memo.*",
            "dell'Redwood | dell'*",
            "Redwood's and redwood\u2019s | *'s and *\u2019s",
            "codename:Redwood's | codename:*'s",
            "codename:(\"Redwood\"). | codename:(\"*\").",
            "a/Redwood/Redwood/b | a/*/*/b",
            "https://example.com/redwood | https://example.com/*"
    })
    void aCustomTermIsFoundBesideAnyPunctuation(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, custom(text, "Redwood"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstName", "surname", "city", "county", "state", "hospital"})
    void aPolicysOwnTermOnABundledFilterIsFoundBesideAnyPunctuation(final String filter) throws Exception {
        final Map<String, Object> identifiers = Map.of(filter,
                Map.of("fuzzy", false, "terms", List.of("Redwood"), filter + "FilterStrategies", REDACT));
        Assertions.assertEquals("codename:* */Lee *-Lee *,Lee memo.*",
                run(identifiers, "codename:Redwood Redwood/Lee Redwood-Lee Redwood,Lee memo.Redwood").getFilteredText());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "codename:Blue Harrier | codename:*",
            "Blue Harrier/Ann | */Ann",
            "codename:Blue Harrier,Ann | codename:*,Ann",
            "codename:xBlue Harrier | codename:xBlue Harrier",
            "codename:Blue Harriers | codename:Blue Harriers"
    })
    void aTermOfSeveralWordsIsFound(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, custom(text, "Blue Harrier"));
    }

    @Test
    void theWordsOfATermCanBeSeparatedByALineBreak() throws Exception {
        Assertions.assertEquals("codename:*,Ann", custom("codename:Blue \r\n Harrier,Ann", "Blue Harrier"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "O'Brien called | * called",
            "Name:O'Brien | Name:*",
            "Smith-Jones called | * called",
            "Name:Smith-Jones | Name:*",
            "lang:C++/Java | lang:*/Java"
    })
    void aTermWithPunctuationMatchesWhole(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, custom(text, "O'Brien", "Brien", "Smith-Jones", "Smith", "Jones", "C++"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Tomlinson", "Tom_2", "Name:Tomlinson", "a/xTom", "a/Tom_x", "a/x_Tom", "a/Tom'd", "a/Tom\u2019ll", "a/Tom'sx", "a/Tom1", "a/Tom\u0301",
            "a/Tom\uD835\uDC00", "a/\uD835\uDC00Tom"})
    void aTermInsideALongerWordIsNotFound(final String text) throws Exception {
        Assertions.assertEquals(text, custom(text, "Tom"));
    }

    @Test
    void turkishLettersAndCombiningDotsKeepTheSpanOnTheTerm() throws Exception {
        Assertions.assertEquals("Ad:*/x", custom("Ad:\u0130brahim/x", "ibrahim"));
        Assertions.assertEquals("Ad:*/x", custom("Ad:i\u0307brahim/x", "ibrahim"));
        Assertions.assertEquals("i\u0307:*/x", custom("i\u0307:Ali\u0307/x", "ali"));
    }

    @Test
    void theSpanCoversOnlyTheTerm() throws Exception {
        final List<Span> spans = run(Map.of("dictionaries", List.of(Map.of("terms", List.of("redwood")))),
                "codename:Redwood/x").getExplanation().identifiedSpans();
        Assertions.assertEquals(1, spans.size());
        Assertions.assertEquals("Redwood", spans.get(0).getText());
        Assertions.assertEquals(9, spans.get(0).getCharacterStart());
        Assertions.assertEquals(16, spans.get(0).getCharacterEnd());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Name:John | Name:*",
            "John/Robert | */*",
            "Surname:Jones | Surname:*",
            "City:Boston | City:*",
            "County:Cochise | County:*",
            "County:Cook | County:*",
            "State:Texas | State:*",
            "Site:Cedars-Sinai Medical Center,x | Site:*,x",
            "Jones,Boston;x | *,*;x",
            "Name:\"John\" | Name:\"*\"",
            "John,Smith,01/02/1980,john@example.com | *,*,01/02/1980,john@example.com",
            "{\"name\":\"John\",\"city\":\"Boston\",\"url\":\"a/b.c\"} | {\"name\":\"*\",\"city\":\"*\",\"url\":\"a/b.c\"}",
            "Name:John/M.Smith | Name:*/M.Smith",
            "Dr.Smith/John | Dr.Smith/*",
            "(John)/Jones | (*)/*",
            "\"John\"/Jones | \"*\"/*",
            "John/01/02/1980 | */01/02/1980",
            "Grant,John | *,*",
            "LONG,SMITH | *,*",
            "SMITH,LONG | *,*",
            "Name:May | Name:*",
            "Name:John's | Name:*'s",
            "Name: John's | Name: *'s",
            "Name:John\u2019s car | Name:*\u2019s car",
            "Name:JOHN'S. | Name:*'S.",
            "John's/Mary's | *'s/*'s",
            "City:Boston's,x | City:*'s,x",
            "Site:Cedars-Sinai Medical Center's | Site:*'s"
    })
    void aBundledEntryIsFoundBesideASeparator(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, bundled(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mary-John", "Mary-John's", "John's-Mary", "Name:John'd", "Name:John'sx", "example.com/john's",
            "/home/john's", "a will's/may's clause", "12/May's", "Smith-Jones", "and/or", "he/she", "a will/may clause", "Boston.pdf", "docs/john.pdf",
            "example.com/john", "https://example.com/boston", "site:https://example.com:80/john", "/home/john",
            "path:/home/john", "a,/home/john", "{\"path\":\"/home/john\"}", "C:\\Users\\John", "D:\\Boston",
            "boston@example.com", "Name:Johnx", "12/May/2026", "[12/Jan/2026:13:55", "June/July", "due June/July"})
    void theBundledListsLeaveOtherJoinedTextAlone(final String text) throws Exception {
        Assertions.assertEquals(text, bundled(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"ignored\": [\"redwood\"]", "\"ignoredPatterns\": [{\"name\": \"red\", \"pattern\": \"Red.*\"}]"})
    void ignoredTermsAndPatternsAreComparedWithTheTermAlone(final String ignored) throws Exception {
        final Policy policy = new Gson().fromJson(
                "{\"identifiers\": {\"dictionaries\": [{\"terms\": [\"Redwood\"], " + ignored + "}]}}", Policy.class);
        final String text = "codename:Redwood/x";
        Assertions.assertEquals(text, new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null).filter(policy, "context", text).getFilteredText());
    }

    // With fuzzy on, a common word before a comma still needs a space after the comma.
    @ParameterizedTest
    @CsvSource({"'Grant,John','Grant,*'", "'Grant, John','*, *'", "'Name:John','Name:*'"})
    void fuzzyMatchingIsUnchanged(final String text, final String expected) throws Exception {
        Assertions.assertEquals(expected, run(Map.of("firstName",
                Map.of("fuzzy", true, "firstNameFilterStrategies", REDACT)), text).getFilteredText());
    }

    @ParameterizedTest
    @ValueSource(strings = {".", "a/", "/", "a,"})
    void longRunsOfPunctuationAreFast(final String unit) {
        final String text = unit.repeat(200_000 / unit.length());
        final String[] terms = IntStream.rangeClosed(1, 40).mapToObj("z"::repeat).toArray(String[]::new);
        Assertions.assertTimeout(Duration.ofSeconds(10), () -> Assertions.assertEquals(text, custom(text, terms)));
        Assertions.assertTimeout(Duration.ofSeconds(10), () -> Assertions.assertEquals(text, bundled(text)));
    }

}
