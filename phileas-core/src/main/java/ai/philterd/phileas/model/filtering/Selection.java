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
 * The strategy a filter chose for a span's text: which strategy applies, or that none does. Made by
 * {@link Replacer#select(String)} and given back to {@link Replacer#replace(Selection, String)}, so the
 * strategy can be chosen before overlapping spans are resolved and the replacement made afterward.
 */
public interface Selection {

    /** A span whose text meets no strategy's condition, and so is left as it is. */
    Selection NONE = new Selection() {

        @Override
        public boolean isApplied() {
            return false;
        }

        @Override
        public String getColor() {
            return null;
        }

    };

    /**
     * @return Whether a strategy applies to the span, so that it changes the text.
     */
    boolean isApplied();

    /**
     * @return The applying strategy's redaction color, or null if it set none.
     */
    String getColor();

}
