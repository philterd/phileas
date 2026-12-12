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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Reads a filter's {@code classCues}, and refuses settings that could not work. */
final class ClassCueSettings {

    private final String filter;
    private final Map<String, ClassCueWords> classCues;

    /**
     * @param filter The filter's key in the policy, for messages.
     * @param classCues The filter's {@code classCues}, or {@code null}.
     * @param classes The classes that can be set on the filter.
     */
    ClassCueSettings(final String filter, final Map<String, ClassCueWords> classCues, final Set<String> classes) {

        this.filter = filter;
        this.classCues = classCues == null ? Map.of() : classCues;

        for (final String name : this.classCues.keySet()) {
            if (!classes.contains(name)) {
                throw new IllegalArgumentException("classCues of " + filter + " sets \"" + name + "\", which is not one of "
                        + "its classes: " + String.join(", ", new TreeSet<>(classes)) + ".");
            }
        }

    }

    /** Whether the class's default cue words are used. */
    boolean usesDefaults(final String name) {
        final ClassCueWords settings = classCues.get(name);
        return settings == null || settings.isDefaultCueWords();
    }

    /** The cue words the policy adds to the class. */
    List<ClassCue> added(final String name) {

        final ClassCueWords settings = classCues.get(name);
        final List<String> cueWords = settings == null || settings.getCueWords() == null ? List.of() : settings.getCueWords();

        if (settings != null && !settings.isDefaultCueWords() && cueWords.isEmpty()) {
            throw new IllegalArgumentException("classCues of " + filter + " sets defaultCueWords to false with no "
                    + "cueWords for \"" + name + "\", so no value could be in that class.");
        }

        final List<ClassCue> cues = new ArrayList<>();
        for (final String cueWord : cueWords) {
            final ClassCue cue = cueWord == null ? null : ClassCue.of(cueWord);
            if (cue == null || cue.words().isEmpty()) {
                throw new IllegalArgumentException("classCues of " + filter + " has a cue word for \"" + name
                        + "\" with no letter or digit, so it could not match a word.");
            }
            cues.add(cue);
        }
        return cues;

    }

    /** The class's default cue words, unless the policy turns them off, and the ones the policy adds. */
    List<ClassCue> with(final String name, final List<ClassCue> defaults) {
        final List<ClassCue> cues = new ArrayList<>(added(name));
        if (usesDefaults(name)) {
            cues.addAll(defaults);
        }
        return List.copyOf(cues);
    }

}
