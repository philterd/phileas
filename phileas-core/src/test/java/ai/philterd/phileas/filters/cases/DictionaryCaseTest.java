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
import ai.philterd.phileas.filters.cases.FilterCases.FilterSpec;
import ai.philterd.phileas.filters.cases.FilterCases.Form;
import ai.philterd.phileas.filters.cases.FilterCases.LookAlike;
import ai.philterd.phileas.filters.rules.dictionary.DictionaryFilter;
import ai.philterd.phileas.policy.Identifiers;
import ai.philterd.phileas.services.FilterPolicyLoader;
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Runs the dictionary filters, and custom dictionaries, over {@link DictionaryCases}: every value in every context,
 * every sentence, and {@link FilterCases#LOOK_ALIKES}. Each case must redact exactly what it lists, with the filter's
 * type.
 *
 * <p>The filters read the lists that ship, through {@link ShippedLists}. Cases Phileas gets wrong today are in
 * {@code filter-cases-known-failures.json}, as for {@link FilterCaseTest}. See issue #662.
 */
class DictionaryCaseTest {

    /** A policy, a text, and what the policy redacts in it, as {@link ShippedLists#describe} writes it. */
    private record Case(String policy, String text, List<String> expected) {
    }

    private static Map<String, Case> allCases() {

        final Map<String, Case> cases = new LinkedHashMap<>();

        for (final FilterSpec spec : DictionaryCases.SPECS) {
            for (final Form form : spec.forms()) {
                for (final Contexts.Context context : Contexts.forForm(form)) {
                    final Contexts.Placed placed = Contexts.place(context, spec.cue(), form.value());
                    add(cases, FilterCaseTest.caseId(spec, form, context), new Case(DictionaryCases.policy(spec), placed.text(),
                            context.redacted() ? List.of(ShippedLists.describe(spec.type(), placed.start(), placed.end())) : List.of()));
                }
            }
            for (final LookAlike lookAlike : FilterCases.LOOK_ALIKES) {
                add(cases, FilterCaseTest.lookAlikeId(spec, lookAlike),
                        new Case(DictionaryCases.policy(spec), lookAlike.text(), List.of()));
            }
        }

        for (final DictionaryCases.Sentence sentence : DictionaryCases.SENTENCES) {
            final List<String> expected = new ArrayList<>();
            int from = 0;
            for (final String part : sentence.redacted()) {
                final int start = sentence.text().indexOf(part, from);
                Assertions.assertTrue(start >= 0, part + " is not in \"" + sentence.text() + "\"");
                from = start + part.length();
                expected.add(ShippedLists.describe(sentence.type(), start, from));
            }
            add(cases, "sentence/" + sentence.policyKey() + "/" + sentence.name(),
                    new Case(DictionaryCases.policy(sentence.policyKey(), "{}"), sentence.text(), expected));
        }

        return cases;

    }

    private static void add(final Map<String, Case> cases, final String id, final Case added) {
        Assertions.assertNull(cases.put(id, added), "Two cases are named " + id);
    }

    /** The IDs of every case, for {@link FilterCaseTest#everyKnownFailureIsACase}. */
    static Set<String> caseIds() {
        return allCases().keySet();
    }

    @TestFactory
    List<DynamicTest> cases() throws Exception {

        final Map<String, String> known = FilterCaseTest.knownFailures();

        return allCases().entrySet().stream().map(entry -> DynamicTest.dynamicTest(entry.getKey(), () -> {

            final Case tested = entry.getValue();
            final List<String> redacted = ShippedLists.redacted(tested.policy(), tested.text());

            if (known.containsKey(entry.getKey())) {
                Assertions.assertNotEquals(tested.expected(), redacted, entry.getKey() + " passes now: remove it from "
                        + "filter-cases-known-failures.json (listed because: " + known.get(entry.getKey()) + ")");
            } else {
                Assertions.assertEquals(tested.expected(), redacted,
                        entry.getKey() + " in \"" + tested.text().replace("\n", "\\n") + "\"");
            }

        })).toList();

    }

    /**
     * Prose with no PII, through the state and hospital filters. The lists of the other filters
     * have names that are in the book, such as Alice, Paris, and White, and redacting those is correct.
     */
    @ParameterizedTest
    @ValueSource(strings = {"state", "hospital"})
    void proseIsNotRedacted(final String policyKey) throws Exception {

        try (InputStream in = DictionaryCaseTest.class.getResourceAsStream("/alice29.txt")) {
            Assertions.assertNotNull(in, "alice29.txt is missing");
            final String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Assertions.assertEquals(List.of(), ShippedLists.redacted(DictionaryCases.policy(policyKey, "{}"), text));
        }

    }

    /** A new dictionary filter needs values here, with and without fuzzy matching, and sentences. */
    @Test
    void everyDictionaryFilterHasCases() throws Exception {

        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);
        final Set<String> filters = new TreeSet<>();

        for (final Field field : Identifiers.class.getDeclaredFields()) {
            final SerializedName name = field.getAnnotation(SerializedName.class);
            if (name != null && !List.class.isAssignableFrom(field.getType())
                    && !JsonElement.class.isAssignableFrom(field.getType())
                    && loader.getFiltersForPolicy(FilterCaseTest.policyFor(name.value()), new HashMap<>()).stream()
                            .anyMatch(DictionaryFilter.class::isInstance)) {
                filters.add(name.value());
            }
        }

        Assertions.assertEquals(filters, DictionaryCases.SENTENCES.stream().map(DictionaryCases.Sentence::policyKey)
                .collect(Collectors.toCollection(TreeSet::new)), "Filters with sentences");

        filters.add("dictionaries");
        Assertions.assertEquals(filters, keysWithFuzzy(false), "Filters with exact values");
        Assertions.assertEquals(filters, keysWithFuzzy(true), "Filters with fuzzy values");

    }

    private static Set<String> keysWithFuzzy(final boolean fuzzy) {
        return DictionaryCases.SPECS.stream()
                .filter(spec -> spec.options().contains("\"fuzzy\": true") == fuzzy)
                .map(FilterSpec::policyKey)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cities.txt", "city-common-words.txt", "counties.txt", "states.txt", "hospitals.txt",
            "first-names.txt", "surnames.txt"})
    void theListsAreTheOnesThatShip(final String name) {
        final String lists = DictionaryFilter.class.getProtectionDomain().getCodeSource().getLocation().toString();
        Assertions.assertTrue(ShippedLists.resource(name).toString().startsWith(lists), name + " is not from " + lists);
    }

}
