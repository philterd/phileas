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
package ai.philterd.phileas.pheye.onnx;

import ai.philterd.phileas.services.filters.ai.pheye.PhEyeSpan;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The tokens in each model call are bounded, and dividing text by tokens loses and repeats nothing. */
class LocalPhEyeDetectorTokenLimitTest {

    private static final List<String> LABELS = List.of("name");

    /** More than the prompt's tokens for one label. */
    private static final int PROMPT = 16;

    private static final Pattern NAME = Pattern.compile("Maria Gonzalez");

    /** Uses the fixture's tokenizer, and in place of its model finds each "Maria" and the word after it. */
    private static final class NameDetector extends LocalPhEyeDetector {

        private final List<Integer> calls = new ArrayList<>();
        private long maria = -1;

        private NameDetector(final Path dir) throws Exception {
            super(dir);
            detect("Maria", LABELS, "ctx", 0);
            calls.clear();
        }

        @Override
        float[][][] runModel(final long[] inputIds, final long[] attentionMask, final long[] wordsMask,
                             final int textLength, final long[][] spanIdx, final boolean[] spanMask,
                             final int numWords) {

            assertEquals(inputIds.length, attentionMask.length);
            calls.add(inputIds.length);

            final float[][][] logits = new float[numWords][maxWidth()][1];
            int word = 0;
            for (int t = 0; t < inputIds.length; t++) {
                if (wordsMask[t] != 0) {
                    assertEquals(++word, wordsMask[t]);
                    if (maria == -1) {
                        maria = inputIds[t];
                    }
                    for (int k = 0; k < maxWidth(); k++) {
                        logits[word - 1][k][0] = inputIds[t] == maria && k == 1 ? 10 : -10;
                    }
                }
            }
            assertEquals(numWords, word);
            return logits;

        }

    }

    private static NameDetector detector() throws Exception {
        final Path dir = FixtureModel.dir();
        assumeTrue(dir != null, "GLiNER fixture not on the classpath; skipping.");
        return new NameDetector(dir);
    }

    private static String base64(final int characters) {
        final byte[] bytes = new byte[characters * 3 / 4];
        new Random(633).nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String lines(final String base64) {
        return base64.replaceAll(".{76}", "$0\n");
    }

    /** Letters and digits only, so it is one word. */
    private static String unbroken(final int characters) {
        return base64(characters * 2).replaceAll("[^A-Za-z0-9]", "").substring(0, characters);
    }

    /** Checks that the names in the text are found once each, in order, and that every call is within the limit. */
    private static void assertNamesFound(final NameDetector detector, final String text) throws Exception {

        final List<String> expected = new ArrayList<>();
        final Matcher matcher = NAME.matcher(text);
        while (matcher.find()) {
            expected.add(matcher.start() + "-" + matcher.end());
        }

        final List<String> found = new ArrayList<>();
        for (final PhEyeSpan span : detector.detect(text, LABELS, "ctx", 0)) {
            assertEquals("Maria Gonzalez", span.getText());
            found.add(span.getStart() + "-" + span.getEnd());
        }

        assertEquals(expected, found);
        for (final int tokens : detector.calls) {
            assertTrue(tokens <= detector.maxTokens() + PROMPT, "a call had " + tokens + " tokens");
        }

    }

    @Test
    void ordinaryTextIsOneCall() throws Exception {
        try (final NameDetector detector = detector()) {
            assertNamesFound(detector, "Maria Gonzalez sent the invoice. " + "The clerk filed the report. ".repeat(50));
            assertEquals(1, detector.calls.size());
        }
    }

    /** The tokenizer splits these words into several tokens each, so they have many more tokens than English. */
    @Test
    void ordinaryTextInAnotherScriptIsOneCall() throws Exception {
        try (final NameDetector detector = detector()) {
            final String text = "Maria Gonzalez. " + "Компания подписала договор о поставке оборудования. ".repeat(50);
            assertNamesFound(detector, text);
            assertEquals(1, detector.calls.size());
            assertTrue(detector.calls.get(0) > 800);
        }
    }

    @Test
    void namesBesideBase64LinesAreFound() throws Exception {
        try (final NameDetector detector = detector()) {
            // Few enough words for one window of max_len words, but several times the token limit.
            final String text = "Maria Gonzalez\n" + lines(base64(4096)) + "\nMaria Gonzalez";
            assertTrue(WordsSplitter.split(text).size() < detector.maxWords());
            assertNamesFound(detector, text);
            assertTrue(detector.calls.size() > 1);
        }
    }

    @Test
    void namesBesideOneVeryLongWordAreFound() throws Exception {
        try (final NameDetector detector = detector()) {
            assertNamesFound(detector, "From Maria Gonzalez " + unbroken(100_000) + " Maria Gonzalez replied.");
            assertEquals(1, detector.calls.size());
        }
    }

    @Test
    void namesAreFoundOnceWhereverTheWindowsMeet() throws Exception {
        try (final NameDetector detector = detector()) {
            // Moving the names by a word at a time puts one across each place the windows meet.
            for (int shift = 0; shift < 12; shift++) {
                final StringBuilder text = new StringBuilder("word ".repeat(shift));
                for (int i = 0; i < 20; i++) {
                    text.append("Maria Gonzalez ").append((unbroken(40) + " ").repeat(8));
                }
                detector.calls.clear();
                assertNamesFound(detector, text.toString());
                assertTrue(detector.calls.size() > 3);
            }
        }
    }

    /** The same on real weights, when a model is available as in {@link LocalPhEyeDetectorRealModelParityTest}. */
    @Test
    void realModelFindsNamesBesideBase64() throws Exception {

        final String dir = System.getenv("PHILEAS_GLINER_MODEL_DIR");
        assumeTrue(dir != null && !dir.isBlank(), "Set PHILEAS_GLINER_MODEL_DIR to run on real weights.");

        final String before = "Please contact Maria Gonzalez about the attachment.\n";
        final String after = "\nPlease reply to Toni Levine about the invoice.";

        try (final LocalPhEyeDetector detector = new LocalPhEyeDetector(Path.of(dir))) {
            for (final String run : List.of(lines(base64(4096)), unbroken(4096), unbroken(100_000))) {
                final String text = before + run + after;
                final List<PhEyeSpan> spans = detector.detect(text, LABELS, "ctx", 0);
                for (final String name : List.of("Maria Gonzalez", "Toni Levine")) {
                    final int start = text.indexOf(name);
                    assertEquals(1, spans.stream().filter(s -> s.getStart() == start
                            && s.getEnd() == start + name.length() && s.getText().equals(name)).count(), name);
                }
            }
        }

    }

}
