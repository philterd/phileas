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
package ai.philterd.phileas.services.classes;

import java.util.List;

/**
 * A cue matched as whole words, ignoring case and punctuation.
 * @param words The words of the cue, as {@link CueText#words(String)} gives them.
 * @param then What must follow the words.
 */
record ClassCue(List<String> words, Then then) {

    /** What must follow the words of a cue. */
    enum Then { NOTHING, NUMBER, NAME }

    static ClassCue of(final String phrase) {
        return of(phrase, Then.NOTHING);
    }

    static ClassCue of(final String phrase, final Then then) {
        return new ClassCue(List.copyOf(CueText.words(phrase)), then);
    }

}
