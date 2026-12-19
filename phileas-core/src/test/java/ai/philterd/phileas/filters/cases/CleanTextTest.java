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

import ai.philterd.phileas.model.filtering.Span;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Runs text with no PII through every regex filter and the phone number filter at once and checks that nothing
 * is redacted, so a change that makes a filter match ordinary words or numbers fails here. See issue #646.
 */
public class CleanTextTest {

    @Test
    public void proseIsNotRedacted() throws Exception {

        final String text;
        try (InputStream in = CleanTextTest.class.getResourceAsStream("/alice29.txt")) {
            Assertions.assertNotNull(in, "alice29.txt is missing");
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        final List<String> keys = new ArrayList<>(PatternCoverageTest.REGEX_FILTERS);
        keys.addAll(PatternCoverageTest.NOT_REGEX);
        final List<Span> spans = FilterCaseTest.appliedSpans(FilterCaseTest.policyFor(keys.toArray(new String[0])), text);

        Assertions.assertTrue(spans.isEmpty(), "Redacted in prose with no PII:\n" + spans.stream()
                .map(s -> s.getFilterType() + " \"" + s.getText() + "\" at " + s.getCharacterStart())
                .collect(Collectors.joining("\n")));

    }

}
