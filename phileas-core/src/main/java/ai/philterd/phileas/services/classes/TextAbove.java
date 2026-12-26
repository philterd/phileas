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

import java.util.concurrent.Callable;
import java.util.regex.Pattern;

/**
 * What is printed above the text being filtered, when the text has positions, such as a PDF's line. A form prints a
 * box's label above it, and the text of the line does not say which label that is.
 */
public final class TextAbove {

    /** Looks for a label above part of the text, by its position. */
    @FunctionalInterface
    public interface Finder {

        /**
         * @param start The start of the value in the text.
         * @param end The end of the value in the text.
         * @param label What to look for.
         * @return Whether a match of the label is on a line above and directly over the value.
         */
        boolean isDirectlyOver(int start, int end, Pattern label);

    }

    // Set only while a text is filtered, on the thread that filters it, as the filters run.
    private static final ThreadLocal<TextAbove> CURRENT = new ThreadLocal<>();

    private final String text;
    private final Finder finder;

    private TextAbove(final String text, final Finder finder) {
        this.text = text;
        this.finder = finder;
    }

    /**
     * Runs a call that filters a text whose surroundings have positions.
     * @param text The text, the same string the filters are given.
     * @param finder Looks above the text.
     * @param call The call that filters the text.
     * @param <T> What the call returns.
     * @return What the call returns.
     * @throws Exception Thrown by the call.
     */
    public static <T> T of(final String text, final Finder finder, final Callable<T> call) throws Exception {

        final TextAbove previous = CURRENT.get();
        CURRENT.set(new TextAbove(text, finder));
        try {
            return call.call();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }

    }

    /**
     * Whether a label is on a line above a value and directly over it.
     * @param input The text a filter was given.
     * @param start The start of the value in the input.
     * @param end The end of the value in the input.
     * @param label The label.
     * @return {@code false} when the input has no positions, such as plain text.
     */
    @SuppressWarnings("java:S4973") // The same string on purpose.
    public static boolean isDirectlyOver(final String input, final int start, final int end, final Pattern label) {
        final TextAbove current = CURRENT.get();
        // The same string, not an equal one, so text filtered for another reason during the call has no positions.
        return current != null && current.text == input && current.finder.isDirectlyOver(start, end, label);
    }

}
