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
package ai.philterd.phileas.conformance;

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
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runs the phileas-conformance corpus (https://github.com/philterd/phileas-conformance) against the plain-text
 * filter service, as that repository's CONSUMING.md describes.
 *
 * <p>It runs only in the {@code conformance} profile, which sets the corpus location:</p>
 * <ul>
 *     <li>{@code conformance.dir}: a local checkout of the corpus root. A relative path is relative to the root of
 *     the Phileas checkout, wherever Maven is run from. It wins when set.</li>
 *     <li>{@code conformance.ref}: otherwise, the tag or commit pinned in the root pom. That ref is downloaded
 *     from GitHub once and cached under {@code target/conformance}.</li>
 * </ul>
 * <p>With neither set, as in the normal build, the test is skipped.</p>
 *
 * <p>Each case's applied spans are sorted by start and compared with the expected spans, exhaustively and in
 * order, on start, end, type, and text, and on confidence when the case states it. The filtered text is compared
 * when the case declares it, and the replacement properties when it declares them. A case with {@code refused}
 * passes when loading the policy or filtering the text throws. Cases with a {@code document} need the PDF filter
 * service, which is not in this module, so they are counted and skipped. The baseline,
 * {@code conformance-baseline.json}, lists the cases Phileas does not pass yet. A case that fails and is not
 * listed fails the build; a listed case that passes also fails the build, so the baseline cannot go stale.</p>
 */
class ConformanceTest {

    private static final String BASELINE = "/conformance-baseline.json";
    private static final String DOWNLOAD = "https://codeload.github.com/philterd/phileas-conformance/zip/";
    private static final double CONFIDENCE_TOLERANCE = 0.005;
    private static final Set<String> REASONS = Set.of("not-implemented", "divergent-behavior", "wontfix");

    @Test
    void corpus() throws Exception {

        final Path root = corpusRoot();
        Assumptions.assumeTrue(root != null,
                "No corpus: run with -Pconformance, or set conformance.dir to a local checkout.");

        final JsonObject baseline = readBaseline();
        final String corpusVersion = Files.readString(root.resolve("VERSION"), StandardCharsets.UTF_8).trim();
        Assertions.assertEquals(baseline.get("corpus_version").getAsString(), corpusVersion,
                "The corpus is version " + corpusVersion + " but conformance-baseline.json records "
                        + baseline.get("corpus_version").getAsString() + ". Update corpus_version with the pin.");

        final Map<String, JsonObject> knownFailures = new LinkedHashMap<>();
        for (final JsonElement element : baseline.getAsJsonArray("known_failures")) {
            final JsonObject entry = element.getAsJsonObject();
            final String id = entry.get("id").getAsString();
            final String reason = entry.get("reason").getAsString();
            Assertions.assertTrue(REASONS.contains(reason), id + ": unknown baseline reason " + reason);
            Assertions.assertTrue(reason.equals("wontfix") || entry.has("issue"),
                    id + ": a " + reason + " baseline entry needs an issue");
            Assertions.assertNull(knownFailures.put(id, entry), id + " is listed twice in the baseline");
        }

        final Map<String, List<String>> failures = new TreeMap<>();
        final Set<String> seen = new HashSet<>();
        int cases = 0;
        int skipped = 0;

        for (final Path file : caseFiles(root)) {

            final JsonObject document = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();

            for (final JsonElement element : document.getAsJsonArray("cases")) {

                final JsonObject testCase = element.getAsJsonObject();
                final String id = testCase.get("id").getAsString();
                Assertions.assertTrue(seen.add(id), id + " appears twice in the corpus");

                if (testCase.has("document")) {
                    skipped++;
                    continue;
                }
                cases++;

                final String policyPath = (testCase.has("policy") ? testCase : document).get("policy").getAsString();
                final List<String> problems = new ArrayList<>();

                try {
                    problems.addAll(run(root.resolve(policyPath), testCase));
                } catch (final Exception ex) {
                    problems.add("threw " + ex);
                }

                if (!problems.isEmpty()) {
                    failures.put(id, problems);
                }

            }

        }

        Assertions.assertTrue(cases > 0, "The corpus at " + root + " has no cases.");

        final List<String> errors = new ArrayList<>();
        final List<String> known = new ArrayList<>();

        for (final Map.Entry<String, List<String>> failure : failures.entrySet()) {
            final String detail = failure.getKey() + "\n      " + String.join("\n      ", failure.getValue());
            if (knownFailures.containsKey(failure.getKey())) {
                known.add(detail + "\n      baseline: " + knownFailures.get(failure.getKey()).get("issue"));
            } else {
                errors.add("FAILS, not in the baseline: " + detail);
            }
        }

        for (final String id : knownFailures.keySet()) {
            if (!seen.contains(id)) {
                errors.add("In the baseline but not in the corpus (remove it): " + id);
            } else if (!failures.containsKey(id)) {
                errors.add("PASSES but is in the baseline (remove it, and close or update its issue): " + id);
            }
        }

        System.out.println("Conformance: corpus " + corpusVersion + " at " + root + ", " + cases + " cases, "
                + (cases - failures.size()) + " pass, " + known.size() + " known failures in the baseline, "
                + skipped + " PDF cases skipped.");
        known.forEach(k -> System.out.println("  known failure: " + k));

        if (!errors.isEmpty()) {
            Assertions.fail(errors.size() + " conformance problem(s):\n  " + String.join("\n  ", errors));
        }

    }

    /**
     * Runs one case and returns what does not match, or nothing if it passes.
     */
    private List<String> run(final Path policyFile, final JsonObject testCase) throws Exception {

        final JsonObject expect = testCase.getAsJsonObject("expect");

        if (expect.has("refused")) {
            try {
                return List.of("refused: expected an error, got \"" + filter(policyFile, testCase).getFilteredText() + "\"");
            } catch (final Exception ex) {
                return List.of();
            }
        }

        final TextFilterResult result = filter(policyFile, testCase);

        // Implementations need not return spans in document order; the corpus lists them by start.
        final List<Span> spans = new ArrayList<>(result.getExplanation().appliedSpans());
        spans.sort(Comparator.comparingInt(Span::getCharacterStart).thenComparingInt(Span::getCharacterEnd));

        final List<String> problems = new ArrayList<>();

        final List<String> expected = new ArrayList<>();
        for (final JsonElement element : expect.getAsJsonArray("spans")) {
            final JsonObject span = element.getAsJsonObject();
            expected.add(describe(span.get("start").getAsInt(), span.get("end").getAsInt(),
                    span.get("type").getAsString(), span.get("text").getAsString()));
        }
        final List<String> actual = spans.stream()
                .map(s -> describe(s.getCharacterStart(), s.getCharacterEnd(), s.getFilterType().getType(), s.getText()))
                .collect(Collectors.toList());
        if (!expected.equals(actual)) {
            problems.add("spans: expected " + expected + ", got " + actual);
        } else {
            for (int i = 0; i < spans.size(); i++) {
                final JsonObject span = expect.getAsJsonArray("spans").get(i).getAsJsonObject();
                final double confidence = spans.get(i).getConfidence();
                if (span.has("confidence")
                        && Math.abs(span.get("confidence").getAsDouble() - confidence) >= CONFIDENCE_TOLERANCE) {
                    problems.add("confidence of " + actual.get(i) + ": expected " + span.get("confidence")
                            + ", got " + confidence);
                }
            }
        }

        if (expect.has("filtered_text")) {
            final String filteredText = expect.get("filtered_text").getAsString();
            if (!filteredText.equals(result.getFilteredText())) {
                problems.add("filtered_text: expected \"" + filteredText + "\", got \"" + result.getFilteredText() + "\"");
            }
        }

        if (expect.has("properties")) {
            for (final JsonElement property : expect.getAsJsonArray("properties")) {
                problems.addAll(checkProperty(property.getAsString(), spans, result.getFilteredText()));
            }
        }

        return problems;

    }

    private static TextFilterResult filter(final Path policyFile, final JsonObject testCase) throws Exception {

        final Policy policy = new Gson().fromJson(Files.readString(policyFile, StandardCharsets.UTF_8), Policy.class);
        final String text = testCase.get("text").getAsString();

        // A new service per case, so that nothing a case stores, such as consistent replacements, reaches another.
        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);
        return service.filter(policy, "context", text);

    }

    /**
     * Checks one replacement property, as SCHEMA.md in the corpus defines it.
     */
    private static List<String> checkProperty(final String property, final List<Span> spans, final String filteredText) {

        final List<String> problems = new ArrayList<>();

        switch (property) {
            case "original-absent" -> spans.stream()
                    .filter(s -> filteredText.contains(s.getText()))
                    .forEach(s -> problems.add(property + ": \"" + s.getText() + "\" is still in the output"));
            case "replacement-differs" -> spans.stream()
                    .filter(s -> s.getText().equals(s.getReplacement()))
                    .forEach(s -> problems.add(property + ": \"" + s.getText() + "\" was replaced with itself"));
            case "format-preserved" -> spans.stream()
                    .filter(s -> !sameShape(s.getText(), s.getReplacement()))
                    .forEach(s -> problems.add(property + ": \"" + s.getText() + "\" became \"" + s.getReplacement() + "\""));
            case "consistent-within-document" -> {
                final Map<String, String> replacements = new HashMap<>();
                for (final Span span : spans) {
                    final String previous = replacements.putIfAbsent(span.getText(), span.getReplacement());
                    if (previous != null && !previous.equals(span.getReplacement())) {
                        problems.add(property + ": \"" + span.getText() + "\" was replaced with both \"" + previous
                                + "\" and \"" + span.getReplacement() + "\"");
                    }
                }
            }
            case "distinct-values-differ" -> {
                final Map<String, String> values = new HashMap<>();
                for (final Span span : spans) {
                    final String previous = values.putIfAbsent(span.getReplacement(), span.getText());
                    if (previous != null && !previous.equals(span.getText())) {
                        problems.add(property + ": \"" + previous + "\" and \"" + span.getText()
                                + "\" were both replaced with \"" + span.getReplacement() + "\"");
                    }
                }
            }
            default -> problems.add("unknown property " + property + ": this loader needs to learn it");
        }

        return problems;

    }

    /**
     * Same length, digit for digit and letter for letter, with every other character unchanged in place.
     */
    private static boolean sameShape(final String original, final String replacement) {

        if (replacement == null || original.length() != replacement.length()) {
            return false;
        }

        for (int i = 0; i < original.length(); i++) {
            final char o = original.charAt(i);
            final char r = replacement.charAt(i);
            final boolean same = Character.isDigit(o) ? Character.isDigit(r)
                    : Character.isLetter(o) ? Character.isLetter(r)
                    : o == r;
            if (!same) {
                return false;
            }
        }

        return true;

    }

    private static String describe(final int start, final int end, final String type, final String text) {
        return "[" + start + "," + end + ") " + type + " \"" + text + "\"";
    }

    private static List<Path> caseFiles(final Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root.resolve("cases"))) {
            return files.filter(p -> p.toString().endsWith(".json")).sorted().collect(Collectors.toList());
        }
    }

    private static JsonObject readBaseline() throws IOException {
        try (InputStream in = ConformanceTest.class.getResourceAsStream(BASELINE)) {
            Assertions.assertNotNull(in, BASELINE + " is missing from the test resources.");
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /**
     * Resolves the corpus root: a local checkout if conformance.dir is set, otherwise the pinned ref, downloaded
     * once. Returns null when neither is set. A location that does not hold a corpus is an error.
     */
    private static Path corpusRoot() throws Exception {

        final String dir = System.getProperty("conformance.dir", "").trim();
        if (!dir.isEmpty()) {
            // A relative path is relative to the Phileas root (conformance.base), as in -Dconformance.dir=../phileas-conformance.
            final String base = System.getProperty("conformance.base", "").trim();
            final Path path = base.isEmpty() ? Path.of(dir) : Path.of(base).resolve(dir);
            return checkCorpus(path.toAbsolutePath().normalize(), "conformance.dir");
        }

        final String ref = System.getProperty("conformance.ref", "").trim();
        if (ref.isEmpty()) {
            return null;
        }
        if (!ref.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("conformance.ref is not a tag or commit: " + ref);
        }

        final Path cache = Path.of(System.getProperty("conformance.cache", "target/conformance"))
                .toAbsolutePath().normalize().resolve(ref);
        if (!Files.isRegularFile(cache.resolve("VERSION"))) {
            download(ref, cache);
        }
        return checkCorpus(cache, "conformance.ref " + ref);

    }

    private static Path checkCorpus(final Path root, final String source) {
        if (!Files.isRegularFile(root.resolve("VERSION")) || !Files.isDirectory(root.resolve("cases"))) {
            throw new IllegalStateException(source + " (" + root + ") does not hold a corpus: it needs VERSION and cases/.");
        }
        return root;
    }

    /**
     * Downloads the corpus at a ref from GitHub and unpacks it into the cache directory, dropping the archive's
     * top-level folder.
     */
    private static void download(final String ref, final Path cache) throws Exception {

        final HttpResponse<InputStream> response = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL).build()
                .send(HttpRequest.newBuilder(URI.create(DOWNLOAD + ref)).GET().build(),
                        HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IOException("Downloading the corpus at " + ref + " returned HTTP " + response.statusCode());
        }

        final Path partial = Files.createDirectories(cache.getParent()).resolve(cache.getFileName() + ".partial");
        deleteRecursively(partial);
        Files.createDirectories(partial);

        try (ZipInputStream zip = new ZipInputStream(response.body())) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                final String name = entry.getName();
                final int slash = name.indexOf('/');
                if (slash < 0 || slash == name.length() - 1) {
                    continue;
                }
                final Path target = partial.resolve(name.substring(slash + 1)).normalize();
                if (!target.startsWith(partial)) {
                    throw new IOException("The corpus archive has an entry outside its folder: " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }

        deleteRecursively(cache);
        Files.move(partial, cache, StandardCopyOption.ATOMIC_MOVE);

    }

    private static void deleteRecursively(final Path path) throws IOException {
        if (Files.exists(path)) {
            try (Stream<Path> paths = Files.walk(path)) {
                for (final Path p : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                    Files.delete(p);
                }
            }
        }
    }

}
