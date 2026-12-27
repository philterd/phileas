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
package ai.philterd.phileas.filters.rules.dictionary;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Text the first name filter reads as one word unless {@code fuzzy} is on, so {@code DictionaryCases}, which runs
 * sentences without it, does not reach these. The other rules are tested there. See issue #587.
 */
class NameCommonWordsTest {

    @ParameterizedTest
    @ValueSource(strings = {"Grant-Zzyzx called.", "Dr.\u00a0Grant called."})
    void isAName(final String text) {
        Assertions.assertTrue(isName(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Grant-funded work ended.", "Work ended.\u00a0Grant the request."})
    void isNotAName(final String text) {
        Assertions.assertFalse(isName(text));
    }

    private static boolean isName(final String text) {
        final int start = text.indexOf("Grant");
        return NameCommonWords.isName(text, start, start + "Grant".length());
    }

}
