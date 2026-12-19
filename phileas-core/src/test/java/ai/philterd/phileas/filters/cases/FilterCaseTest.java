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
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs every value in {@link FilterCases} through every context in {@link Contexts}, with a policy that turns
 * on only that value's filter, and checks that exactly the value's characters are redacted, with the filter's
 * type. Nothing more and nothing less: a span that stops short of the value, or grows into the words around
 * it, fails the case. For a form that needs a contextual term, the case without one expects nothing redacted.
 * Every filter is also run alone against each of {@link FilterCases#LOOK_ALIKES}, expecting nothing redacted.
 *
 * <p>Each case runs through {@link PlainTextFilterService} with a policy loaded from JSON, as Philter and the
 * conformance corpus do, so it tests what users run rather than one filter class alone.
 *
 * <p>Cases Phileas gets wrong today are listed in {@code filter-cases-known-failures.json}, each with a reason
 * and an issue. A listed case is still run: it passes while it fails, and fails once it passes, so the list
 * cannot outlive the fix. A failing case that is not listed fails the build.
 *
 * <p>See issue #646.
 */
public class FilterCaseTest {

    private static final String KNOWN_FAILURES = "/filter-cases-known-failures.json";

    /** Builds a policy that turns on a spec's filter, with the spec's options, and redacts what it finds. */
    static Policy policyFor(final FilterCases.FilterSpec spec) {

        final JsonObject identifiers = new JsonObject();
        identifiers.add(spec.policyKey(), JsonParser.parseString(spec.options()).getAsJsonObject());
        final JsonObject policy = new JsonObject();
        policy.addProperty("name", "filter-cases");
        policy.add("identifiers", identifiers);
        return new Gson().fromJson(policy, Policy.class);

    }

    /** Builds a policy that turns on filters, with their defaults, and redacts what they find. */
    static Policy policyFor(final String... policyKeys) {

        final JsonObject identifiers = new JsonObject();
        for (final String key : policyKeys) {
            identifiers.add(key, new JsonObject());
        }
        final JsonObject policy = new JsonObject();
        policy.addProperty("name", "filter-cases");
        policy.add("identifiers", identifiers);
        return new Gson().fromJson(policy, Policy.class);

    }

    /** Runs text through a new service, so nothing one case stores reaches another. */
    static List<Span> appliedSpans(final Policy policy, final String text) throws Exception {

        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        final TextFilterResult result = service.filter(policy, "context", text);
        return result.getExplanation().appliedSpans();

    }

    /**
     * Returns what is wrong with one case, or nothing if it is right.
     */
    static List<String> check(final FilterCases.FilterSpec spec, final FilterCases.Form form,
                              final Contexts.Context context) throws Exception {

        final Contexts.Placed placed = Contexts.place(context, spec.cue(), form.value());
        final List<Span> spans = appliedSpans(policyFor(spec), placed.text());

        final BitSet redacted = new BitSet();
        final List<String> problems = new ArrayList<>();
        for (final Span span : spans) {
            redacted.set(span.getCharacterStart(), span.getCharacterEnd());
            if (span.getFilterType() != spec.type()) {
                problems.add("span \"" + span.getText() + "\" has type " + span.getFilterType()
                        + ", expected " + spec.type());
            }
        }

        final BitSet expected = new BitSet();
        final boolean expectRedacted = context.redacted() && form.redacted();
        if (expectRedacted) {
            final int start = placed.start() + form.value().indexOf(form.expected());
            expected.set(start, start + form.expected().length());
        }

        if (!redacted.equals(expected)) {
            problems.add("expected " + (expectRedacted ? "exactly \"" + form.expected() + "\"" : "nothing")
                    + " redacted, got " + describe(placed.text(), redacted));
        }

        return problems;

    }

    private static String describe(final String text, final BitSet redacted) {

        if (redacted.isEmpty()) {
            return "nothing";
        }
        final List<String> parts = new ArrayList<>();
        for (int start = redacted.nextSetBit(0); start >= 0; ) {
            final int end = redacted.nextClearBit(start);
            parts.add("\"" + text.substring(start, end) + "\"");
            start = redacted.nextSetBit(end);
        }
        return String.join(", ", parts);

    }

    /** The case IDs in the known-failures file, with their reasons. */
    static Map<String, String> knownFailures() throws Exception {

        final Map<String, String> known = new HashMap<>();
        try (InputStream in = FilterCaseTest.class.getResourceAsStream(KNOWN_FAILURES)) {
            Assertions.assertNotNull(in, KNOWN_FAILURES + " is missing");
            final JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (final JsonElement element : root.getAsJsonArray("known_failures")) {
                final JsonObject entry = element.getAsJsonObject();
                final String id = entry.get("id").getAsString();
                Assertions.assertTrue(entry.has("reason") && !entry.get("reason").getAsString().isBlank(),
                        id + " in " + KNOWN_FAILURES + " needs a reason");
                Assertions.assertTrue(entry.has("issue") && entry.get("issue").getAsInt() > 0,
                        id + " in " + KNOWN_FAILURES + " needs the number of its issue");
                Assertions.assertNull(known.put(id, entry.get("reason").getAsString()),
                        id + " is listed twice in " + KNOWN_FAILURES);
            }
        }
        return known;

    }

    static String caseId(final FilterCases.FilterSpec spec, final FilterCases.Form form, final Contexts.Context context) {
        return spec.name() + "/" + form.name() + "/" + context.name();
    }

    @TestFactory
    public List<DynamicTest> cases() throws Exception {

        final Map<String, String> known = knownFailures();
        final List<DynamicTest> tests = new ArrayList<>();

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            for (final FilterCases.Form form : spec.forms()) {
                for (final Contexts.Context context : Contexts.forForm(form)) {

                    final String id = caseId(spec, form, context);
                    tests.add(DynamicTest.dynamicTest(id, () -> {

                        final List<String> problems = check(spec, form, context);
                        final String text = Contexts.place(context, spec.cue(), form.value()).text();

                        if (known.containsKey(id)) {
                            Assertions.assertFalse(problems.isEmpty(), id + " passes now: remove it from "
                                    + KNOWN_FAILURES + " (listed because: " + known.get(id) + ")");
                        } else {
                            Assertions.assertTrue(problems.isEmpty(), id + " in \"" + text.replace("\n", "\\n")
                                    + "\": " + String.join("; ", problems));
                        }

                    }));

                }
            }
        }

        return tests;

    }

    static String lookAlikeId(final FilterCases.FilterSpec spec, final FilterCases.LookAlike lookAlike) {
        return "look-alike/" + spec.name() + "/" + lookAlike.name();
    }

    /** Runs every look-alike through each filter alone and checks that nothing is redacted. */
    @TestFactory
    public List<DynamicTest> lookAlikes() throws Exception {

        final Map<String, String> known = knownFailures();
        final List<DynamicTest> tests = new ArrayList<>();

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            for (final FilterCases.LookAlike lookAlike : FilterCases.LOOK_ALIKES) {

                final String id = lookAlikeId(spec, lookAlike);
                tests.add(DynamicTest.dynamicTest(id, () -> {

                    final List<String> redacted = appliedSpans(policyFor(spec), lookAlike.text()).stream()
                            .map(span -> "\"" + span.getText() + "\"").toList();

                    if (known.containsKey(id)) {
                        Assertions.assertFalse(redacted.isEmpty(), id + " passes now: remove it from "
                                + KNOWN_FAILURES + " (listed because: " + known.get(id) + ")");
                    } else {
                        Assertions.assertTrue(redacted.isEmpty(), id + " in \"" + lookAlike.text()
                                + "\": expected nothing redacted, got " + String.join(", ", redacted));
                    }

                }));

            }
        }

        return tests;

    }

    @Test
    public void everyKnownFailureIsACase() throws Exception {

        final Set<String> ids = new HashSet<>();
        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            for (final FilterCases.LookAlike lookAlike : FilterCases.LOOK_ALIKES) {
                ids.add(lookAlikeId(spec, lookAlike));
            }
        }
        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            for (final FilterCases.Form form : spec.forms()) {
                for (final Contexts.Context context : Contexts.forForm(form)) {
                    ids.add(caseId(spec, form, context));
                }
            }
        }

        final Set<String> stale = knownFailures().keySet().stream()
                .filter(id -> !ids.contains(id))
                .collect(Collectors.toCollection(java.util.TreeSet::new));
        Assertions.assertTrue(stale.isEmpty(), "Listed in " + KNOWN_FAILURES + " but not a case: " + stale);

    }

    @Test
    public void everySpecNameIsUnique() {

        final Set<String> names = new HashSet<>();
        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            Assertions.assertTrue(names.add(spec.name()), "Two specs are named " + spec.name());
        }

    }

    @Test
    public void everyFormNameIsUnique() {

        for (final FilterCases.FilterSpec spec : FilterCases.SPECS) {
            final Set<String> names = new HashSet<>();
            for (final FilterCases.Form form : spec.forms()) {
                Assertions.assertTrue(names.add(form.name()), spec.name() + " lists form " + form.name() + " twice");
            }
        }

    }

}
