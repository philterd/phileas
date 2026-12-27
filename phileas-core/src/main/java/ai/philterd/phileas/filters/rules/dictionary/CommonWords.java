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

import java.util.Set;

/**
 * Common English words, which a fuzzy filter does not take as misspellings of the names in a bundled list, as
 * {@code Please} is of the city {@code Pease}. See issue #699.
 */
final class CommonWords {

    private static final Set<String> WORDS = CityCommonWords.load("common-words.txt");

    private CommonWords() {
    }

    /** Whether a word, in any case and with or without {@code 's}, is a common English word. */
    static boolean contains(final String word) {
        final String key = DictionaryFilter.matchKey(word).replace('\u2019', '\'');
        return WORDS.contains(key.endsWith("'s") ? key.substring(0, key.length() - 2) : key);
    }

}
