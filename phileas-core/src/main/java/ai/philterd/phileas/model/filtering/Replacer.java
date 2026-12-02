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
package ai.philterd.phileas.model.filtering;

/**
 * Makes a span's replacement as the filter that found the span would, in two steps: {@link #select(String)}
 * chooses the strategy, and {@link #replace(Selection, String)} makes the replacement with it. The steps
 * are separate so a strategy can be chosen before overlapping spans are resolved, and the replacement made
 * only for the spans that remain, from the text they cover by then.
 */
public interface Replacer {

    /**
     * Chooses the strategy for a token: the first whose condition the token meets.
     * @param token The span's text.
     * @return The {@link Selection}, which is {@link Selection#NONE} if no strategy applies.
     * @throws Exception Thrown if a condition cannot be evaluated.
     */
    Selection select(String token) throws Exception;

    /**
     * Makes the replacement for a token with a strategy chosen by {@link #select(String)}.
     * @param selection The selection, which must apply.
     * @param token The text to replace, which may be shorter than the text the selection was made for.
     * @return The replacement.
     * @throws Exception Thrown if the replacement cannot be made.
     */
    Replacement replace(Selection selection, String token) throws Exception;

    /**
     * Chooses the strategy for a token and makes its replacement, as a filter used on its own does.
     * @param token The text to replace.
     * @return The replacement, or the token itself, not applied, if no strategy applies.
     * @throws Exception Thrown if the replacement cannot be made.
     */
    default Replacement replace(final String token) throws Exception {
        final Selection selection = select(token);
        return selection.isApplied() ? replace(selection, token) : new Replacement(token, false);
    }

}
