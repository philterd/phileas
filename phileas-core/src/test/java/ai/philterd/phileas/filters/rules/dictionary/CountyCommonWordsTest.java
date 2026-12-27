/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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
package ai.philterd.phileas.filters.rules.dictionary;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** County names that are also common words. https://github.com/philterd/phileas/issues/586 */
class CountyCommonWordsTest {

    private static List<String> lines(final String resource) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                CountyCommonWordsTest.class.getClassLoader().getResourceAsStream(resource), StandardCharsets.UTF_8))) {
            return reader.lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        }
    }

    private static boolean inContext(final String text) {
        final int start = text.toLowerCase().indexOf("cook");
        return CountyCommonWords.inLocationContext(text, start, start + 4);
    }

    @Test
    void theWordsAreBundledCounties() throws IOException {
        final List<String> counties = lines("counties.txt").stream().map(String::toLowerCase).toList();
        final List<String> words = lines("county-common-words.txt");
        Assertions.assertFalse(words.isEmpty());
        for (final String word : words) {
            Assertions.assertTrue(counties.contains(word), word);
            Assertions.assertTrue(CountyCommonWords.isCommonWord(word), word);
        }
        Assertions.assertFalse(CountyCommonWords.isCommonWord("Cochise"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Cook County", "the Cook county jail", "COOK COUNTY", "Cook\nCounty", "Cook & Lake Counties",
            "Cook, Bell, and San Diego counties", "Cook Parish", "Cook Co., IL", "Cook Co, Illinois", "County of Cook",
            "COUNTY OF COOK", "Counties of Lake, Bell, and Cook", "County: Cook", "County Name: Cook", "county = \"Cook\"",
            "in Cook", "Cook, Illinois", "Cook", "- Cook", "Chicago | Cook | 60601", "Chicago\tCook\t60601", "Cook\u00a0County", "County\u00a0of\u00a0Cook", "a\nCook\nb"})
    void inALocationContext(final String text) {
        Assertions.assertTrue(inContext(text), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cook county", "in cook", "cook", "The Cook left.", "Cook the rice.", "Cook Co. sent a bill.",
            "Cook, then serve.", "Cook and clean the county jail.", "Cook, Lake, and Will left the county.",
            "the county Cook left", "Cook Countywide"})
    void notInALocationContext(final String text) {
        Assertions.assertFalse(inContext(text), text);
    }

    @Test
    void longTextTakesLittleTime() {
        final String text = "Counties of " + "Cook, ".repeat(20_000) + " ".repeat(20_000) + "Cook and ".repeat(20_000);
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            for (int i = text.indexOf("Cook"); i >= 0; i = text.indexOf("Cook", i + 1)) {
                CountyCommonWords.inLocationContext(text, i, i + 4);
            }
        });
    }

}
