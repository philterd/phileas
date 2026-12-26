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
import java.util.Set;

/**
 * The default cue words of each class. They are PhiSQL's, in {@code spec/v1.0/catalog/classifier-cues.yaml}, and
 * {@code DefaultClassCuesTest} fails when the two differ. Changing one changes what existing policies redact.
 */
public final class DefaultClassCues {

    /** Found anywhere in a date's window, even inside a longer word. */
    static final List<String> BIRTHDATE = List.of(
            "dob", "birthday", "birth day", "birthdate", "date of birth", "birth", "born", "born on");

    /** Found anywhere in a date's window, even inside a longer word. */
    static final List<String> DEATHDATE = List.of(
            "deathdate", "death date", "death anniversary", "passed away", "died on", "died", "death");

    static final List<ClassCue> RESIDENTIAL = List.of(
            ClassCue.of("resides at"),
            ClassCue.of("residing at"),
            ClassCue.of("lives at"),
            ClassCue.of("home address"));

    /** Count only right before the address. */
    static final List<ClassCue> ORGANIZATIONAL = List.of(
            ClassCue.of("LLP"),
            ClassCue.of("PLLC"),
            ClassCue.of("Law Office of", ClassCue.Then.NAME),
            ClassCue.of("Law Offices of", ClassCue.Then.NAME),
            ClassCue.of("Bar No.", ClassCue.Then.NUMBER));

    /** The most words in a name after a cue. */
    static final int NAME_MAX_WORDS = 7;

    /** Words that may be part of a name without a capital letter. */
    static final Set<String> NAME_JOINERS = Set.of("and", "&");

    /** Words that are never part of a name, in any case. */
    static final Set<String> NAME_EXCLUDED = Set.of(
            "for", "on", "representing", "counsel", "attorney", "attorneys", "client");

    private DefaultClassCues() {
    }

    /** Whether a date's window, as lowercase letters and spaces, has a default cue for a birth date. */
    public static boolean isBirthdate(final String window) {
        return BIRTHDATE.stream().anyMatch(window::contains);
    }

    /** Whether a date's window, as lowercase letters and spaces, has a default cue for a death date. */
    public static boolean isDeathdate(final String window) {
        return DEATHDATE.stream().anyMatch(window::contains);
    }

}
