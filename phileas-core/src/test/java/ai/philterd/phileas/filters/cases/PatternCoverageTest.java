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
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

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

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {

            if (NOT_REGEX.contains(spec.policyKey())) {
                continue;
            }

            final List<FilterPattern> patterns = new ArrayList<>();
            for (final Filter filter : loader.getFiltersForPolicy(FilterCaseTest.policyFor(spec.policyKey()), new HashMap<>())) {
                if (filter instanceof RegexFilter regexFilter) {
                    patterns.addAll(analyzer(regexFilter).getFilterPatterns());
                }
            }

            Assertions.assertFalse(patterns.isEmpty(), spec.policyKey() + " has no patterns to check");

            for (int i = 0; i < patterns.size(); i++) {
                final FilterPattern pattern = patterns.get(i);
                final boolean matched = spec.forms().stream().filter(FilterCases.Form::redacted)
                        .anyMatch(form -> pattern.getPattern().matcher(form.value()).find());
                if (!matched) {
                    uncovered.add(spec.name() + " pattern " + i
                            + (pattern.getClassification() == null ? "" : " (" + pattern.getClassification() + ")")
                            + ": " + pattern.getPattern().pattern());
                }
            }

        }

        Assertions.assertTrue(uncovered.isEmpty(),
                "Patterns no value in FilterCases matches. Add a value in the form each one accepts:\n"
                        + String.join("\n", uncovered));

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
