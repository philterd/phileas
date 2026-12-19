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
import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.policy.Identifiers;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.FilterPolicyLoader;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Checks that every pattern of every regex filter in {@link FilterCases} matches at least one of that filter's
 * values. Each pattern is one form the filter accepts, so this proves every form has an example in
 * {@link FilterCaseTest}, and a pattern cannot be added without one.
 *
 * <p>{@link #REGEX_FILTERS} is checked against the policy, so a new regex filter fails this test until it is
 * listed there and has a {@link FilterCases.FilterSpec}. Filters not covered yet are listed in
 * {@link #NOT_YET_COVERED}. A filter on it that also has a {@link FilterCases.FilterSpec} fails this test.
 * See issue #646.
 */
public class PatternCoverageTest {

    /**
     * The policy keys of the regex filters, with their default options. The filters that read a dictionary or
     * a model, and the custom identifier and section filters, which have no fixed patterns, are not here.
     */
    static final List<String> REGEX_FILTERS = List.of(
            "age", "bankRoutingNumber", "bitcoinAddress", "canadaSin", "creditCard", "currency", "date",
            "deaNumber", "deviceIdentifier", "driversLicense", "ein", "emailAddress", "healthPlanMemberId",
            "ibanCode", "ipAddress", "itin", "macAddress", "mbi", "medicalRecordNumber", "npi", "passportNumber",
            "phoneNumberExtension", "ssn", "streetAddress", "trackingNumber", "url", "vin", "zipCode");

    /**
     * Filters with a {@link FilterCases.FilterSpec} that are not regex filters, so they have no patterns to check.
     * The phone number filter finds numbers with libphonenumber.
     */
    static final Set<String> NOT_REGEX = Set.of("phoneNumber");

    /** The regex filters with no {@link FilterCases.FilterSpec} yet. Remove a filter when you add its spec. */
    static final Set<String> NOT_YET_COVERED = Set.of();

    /**
     * {@link #REGEX_FILTERS} is every policy key in {@link Identifiers} that loads a {@link RegexFilter}, so a new
     * regex filter cannot be added without a place in it, and from there in {@link FilterCases}.
     */
    @Test
    public void regexFiltersAreEveryRegexFilterInThePolicy() throws Exception {

        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);
        final Set<String> found = new TreeSet<>();

        for (final Field field : Identifiers.class.getDeclaredFields()) {

            final SerializedName name = field.getAnnotation(SerializedName.class);
            // Lists (dictionaries, identifiers, sections, PhEye models) and unparsed elements have no fixed patterns.
            if (name == null || List.class.isAssignableFrom(field.getType())
                    || JsonElement.class.isAssignableFrom(field.getType())) {
                continue;
            }

            final List<Filter> filters = loader.getFiltersForPolicy(FilterCaseTest.policyFor(name.value()), new HashMap<>());
            if (filters.stream().anyMatch(RegexFilter.class::isInstance)) {
                found.add(name.value());
            }

        }

        Assertions.assertEquals(found, new TreeSet<>(REGEX_FILTERS),
                "REGEX_FILTERS must list every regex filter in the policy");

    }

    @Test
    public void everyRegexFilterIsCoveredOrListed() {

        final Set<String> problems = new TreeSet<>();

        for (final String key : REGEX_FILTERS) {
            final boolean hasSpec = spec(key) != null;
            if (hasSpec && NOT_YET_COVERED.contains(key)) {
                problems.add(key + " has cases: remove it from NOT_YET_COVERED");
            }
            if (!hasSpec && !NOT_YET_COVERED.contains(key)) {
                problems.add(key + " has no cases in FilterCases and is not in NOT_YET_COVERED");
            }
        }

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            if (!REGEX_FILTERS.contains(spec.policyKey()) && !NOT_REGEX.contains(spec.policyKey())) {
                problems.add(spec.policyKey() + " has cases but is in neither REGEX_FILTERS nor NOT_REGEX");
            }
        }

        for (final String key : NOT_YET_COVERED) {
            if (!REGEX_FILTERS.contains(key)) {
                problems.add(key + " is in NOT_YET_COVERED but is not a regex filter");
            }
        }

        Assertions.assertTrue(problems.isEmpty(), String.join("\n", problems));

    }

    @Test
    public void everyPatternOfACoveredFilterMatchesAValue() throws Exception {

        final List<String> uncovered = new ArrayList<>();
        final FilterPolicyLoader loader = new FilterPolicyLoader(new PhileasConfiguration(new Properties()),
                new SecureRandom(), null);

        // A filter's patterns with every option set its specs use, so a pattern only an option loads is checked,
        // and the values of all its specs: a variant only needs values for the patterns its options add.
        final Map<String, Map<String, FilterPattern>> patternsByFilter = new TreeMap<>();
        final Map<String, List<String>> valuesByFilter = new HashMap<>();

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {

            if (NOT_REGEX.contains(spec.policyKey())) {
                continue;
            }

            final Map<String, FilterPattern> patterns = patternsByFilter.computeIfAbsent(spec.policyKey(),
                    k -> new LinkedHashMap<>());
            boolean loaded = false;
            for (final Filter filter : loader.getFiltersForPolicy(FilterCaseTest.policyFor(spec), new HashMap<>())) {
                if (filter instanceof RegexFilter regexFilter) {
                    for (final FilterPattern pattern : analyzer(regexFilter).getFilterPatterns()) {
                        patterns.putIfAbsent(pattern.getClassification() + " " + pattern.getPattern().pattern(), pattern);
                        loaded = true;
                    }
                }
            }
            Assertions.assertTrue(loaded, spec.name() + " has no patterns to check");

            spec.forms().stream().filter(FilterCases.Form::redacted)
                    .forEach(form -> valuesByFilter.computeIfAbsent(spec.policyKey(), k -> new ArrayList<>())
                            .add(form.value()));

        }

        for (final Map.Entry<String, Map<String, FilterPattern>> entry : patternsByFilter.entrySet()) {
            final List<String> values = valuesByFilter.getOrDefault(entry.getKey(), List.of());
            for (final FilterPattern pattern : entry.getValue().values()) {
                if (values.stream().noneMatch(value -> pattern.getPattern().matcher(value).find())) {
                    uncovered.add(entry.getKey()
                            + (pattern.getClassification() == null ? "" : " (" + pattern.getClassification() + ")")
                            + ": " + pattern.getPattern().pattern());
                }
            }
        }

        Assertions.assertTrue(uncovered.isEmpty(),
                "Patterns no value in FilterCases matches. Add a value in the form each one accepts:\n"
                        + String.join("\n", uncovered));

    }

    /**
     * Every boolean option of a covered filter is set to the value that is not its default in at least one spec,
     * so a new option fails this test until a variant shows what it changes. The options common to every filter,
     * such as {@code enabled}, are left out.
     */
    @Test
    public void everyBooleanOptionIsExercised() throws Exception {

        final Set<String> missing = new TreeSet<>();
        final Gson gson = new Gson();

        for (final String policyKey : FilterCases.SPECS.stream().map(FilterCases.FilterSpec::policyKey)
                .collect(Collectors.toCollection(TreeSet::new))) {

            final Class<?> optionsClass = identifiersField(policyKey).getType();
            final Object defaults = gson.fromJson("{}", optionsClass);

            for (final Field field : optionsClass.getDeclaredFields()) {

                if (field.getType() != boolean.class || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                final boolean defaultValue = field.getBoolean(defaults);
                final SerializedName serializedName = field.getAnnotation(SerializedName.class);
                final String option = serializedName == null ? field.getName() : serializedName.value();

                final boolean exercised = FilterCases.SPECS.stream()
                        .filter(spec -> spec.policyKey().equals(policyKey))
                        .map(spec -> JsonParser.parseString(spec.options()).getAsJsonObject())
                        .anyMatch(options -> options.has(option) && options.get(option).getAsBoolean() != defaultValue);
                if (!exercised) {
                    missing.add(policyKey + "." + option + " (default " + defaultValue + ")");
                }

            }

        }

        Assertions.assertTrue(missing.isEmpty(), "Options no spec sets to their other value. Add a variant to "
                + "FilterCases with the values the option changes:\n" + String.join("\n", missing));

    }

    private static Field identifiersField(final String policyKey) {
        for (final Field field : Identifiers.class.getDeclaredFields()) {
            final SerializedName name = field.getAnnotation(SerializedName.class);
            if (name != null && name.value().equals(policyKey)) {
                return field;
            }
        }
        throw new IllegalArgumentException(policyKey + " is not a key in Identifiers");
    }

    private static FilterCases.FilterSpec spec(final String policyKey) {
        return FilterCases.SPECS.stream().filter(s -> s.policyKey().equals(policyKey)).findFirst().orElse(null);
    }

    /** Reads a regex filter's analyzer, which the filter does not expose. */
    private static Analyzer analyzer(final RegexFilter filter) throws ReflectiveOperationException {
        final Field field = RegexFilter.class.getDeclaredField("analyzer");
        field.setAccessible(true);
        return (Analyzer) field.get(filter);
    }

}
