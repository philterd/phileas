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

import ai.philterd.phileas.policy.filters.ClassCueWords;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Decides whether a date is a birth date, a death date, both, or neither, from the words around it. */
public final class DateClassifier {

    private final boolean defaultBirthdate;
    private final boolean defaultDeathdate;
    private final List<ClassCue> birthdate;
    private final List<ClassCue> deathdate;
    private final int windowSize;

    /**
     * @param classCues The date filter's {@code classCues}, or {@code null} for the default cue words.
     * @param windowSize The date filter's window size.
     */
    public DateClassifier(final Map<String, ClassCueWords> classCues, final int windowSize) {
        final ClassCueSettings settings = new ClassCueSettings("date", classCues,
                Set.of(AbstractFilterStrategy.BIRTHDATE, AbstractFilterStrategy.DEATHDATE));
        this.birthdate = settings.added(AbstractFilterStrategy.BIRTHDATE);
        this.deathdate = settings.added(AbstractFilterStrategy.DEATHDATE);
        this.defaultBirthdate = settings.usesDefaults(AbstractFilterStrategy.BIRTHDATE);
        this.defaultDeathdate = settings.usesDefaults(AbstractFilterStrategy.DEATHDATE);
        this.windowSize = windowSize;
    }

    /**
     * The classes of a date.
     * @param input The text the date is in.
     * @param start Where the date starts.
     * @param end Where the date ends.
     * @param window The date's window, which the default cue words are looked for in.
     * @return The classes, which may be empty.
     */
    public Set<String> classify(final String input, final int start, final int end, final String[] window) {

        final Set<String> classes = new HashSet<>();
        final String letters = AbstractFilterStrategy.cleanWindow(window);

        if (defaultBirthdate && DefaultClassCues.isBirthdate(letters) || isNear(birthdate, input, start, end)) {
            classes.add(AbstractFilterStrategy.BIRTHDATE);
        }
        if (defaultDeathdate && DefaultClassCues.isDeathdate(letters) || isNear(deathdate, input, start, end)) {
            classes.add(AbstractFilterStrategy.DEATHDATE);
        }

        return classes;

    }

    private boolean isNear(final List<ClassCue> cues, final String input, final int start, final int end) {
        return !cues.isEmpty()
                && (CueText.contains(CueText.wordsOf(CueText.before(input, start, windowSize)), cues)
                || CueText.contains(CueText.after(input, end, windowSize), cues));
    }

}
