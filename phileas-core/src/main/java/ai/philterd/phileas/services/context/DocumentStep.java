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
package ai.philterd.phileas.services.context;

/**
 * Work done once per unit of a document after every part of it has been detected and before any strategy is
 * chosen or replacement made, such as finding the identifier a keyed date shift uses. A strategy provides one with
 * {@link ai.philterd.phileas.services.strategies.AbstractFilterStrategy#getDocumentStep()}; a filter call whose
 * policy has one detects the document in a first pass, runs the step for each {@link DocumentUnit}, and filters the
 * document in a second pass, in which strategies read what the step stored with
 * {@link DocumentContextService#currentUnit(ContextService)}.
 * <p>
 * A strategy returns the same step to every call that uses its policy, so filter calls running at the same time run
 * the same step object. A step must therefore keep what it finds in the unit it is given, not in its own fields.
 */
@FunctionalInterface
public interface DocumentStep {

    /**
     * Runs the step for one unit of the document.
     * @param unit The unit: its parts, their spans, and the state the step keeps for it.
     * @throws Exception Thrown if the step fails, which fails the filter call.
     */
    void run(DocumentUnit unit) throws Exception;

}
