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

/**
 * The longer text a part was cut from, when the part is filtered on its own, such as a PDF's line in its column. Values
 * are found in the part alone, but their classes are decided from the words around them in the longer text, so a cue
 * word on the line above counts as it does in plain text.
 *
 * <p>A value found only after a cue word, such as a medical record number, looks for it in the page instead: the lines
 * before the part, in the order they are read.
 */
public final class SurroundingText {

    // Set only while a part is filtered, on the thread that filters it, as the filters run.
    private static final ThreadLocal<SurroundingText> CURRENT = new ThreadLocal<>();

    private final String part;
    private final String text;
    private final int offset;
    private final String page;
    private final int pageOffset;

    private SurroundingText(final String part, final String text, final int offset, final String page,
                            final int pageOffset) {
        this.part = part;
        this.text = text;
        this.offset = offset;
        this.page = page;
        this.pageOffset = pageOffset;
    }

    /**
     * Runs a call that filters a part, with the classes of its values decided from the longer text.
     * @param part The part, the same string the filters are given.
     * @param text The longer text, which holds the part at {@code offset}.
     * @param offset Where the part starts in the longer text.
     * @param call The call that filters the part.
     * @param <T> What the call returns.
     * @return What the call returns.
     * @throws Exception Thrown by the call.
     */
    public static <T> T around(final String part, final String text, final int offset, final Callable<T> call)
            throws Exception {
        return around(part, text, offset, part, 0, call);
    }

    /**
     * Runs a call that filters a part, as {@link #around(String, String, int, Callable)} does, with the cue words its
     * values must follow also looked for in the text before it on its page.
     * @param part The part, the same string the filters are given.
     * @param text The longer text, which holds the part at {@code offset}.
     * @param offset Where the part starts in the longer text.
     * @param page The page's text. Only what is before {@code pageOffset} is read.
     * @param pageOffset Where the part starts in the page's text.
     * @param call The call that filters the part.
     * @param <T> What the call returns.
     * @return What the call returns.
     * @throws Exception Thrown by the call.
     */
    public static <T> T around(final String part, final String text, final int offset, final String page,
                               final int pageOffset, final Callable<T> call) throws Exception {

        if (offset < 0 || !text.startsWith(part, offset)) {
            throw new IllegalArgumentException("The text does not hold the part at offset " + offset + ".");
        }

        final SurroundingText previous = CURRENT.get();
        CURRENT.set(new SurroundingText(part, text, offset, page, pageOffset));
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
     * The text to decide classes from for a filter's input: the longer text when the input is the part being
     * filtered, or else the input itself.
     * @param input The text a filter was given.
     * @return The text around it.
     */
    @SuppressWarnings("java:S4973") // The same string on purpose.
    public static SurroundingText of(final String input) {
        final SurroundingText current = CURRENT.get();
        // The same string, not an equal one, so text filtered for another reason during the call is its own.
        return current != null && current.part == input ? current : new SurroundingText(input, input, 0, input, 0);
    }

    /** @return The text to decide classes from. */
    public String text() {
        return text;
    }

    /** @return Where the filter's input starts in {@link #text()}. */
    public int offset() {
        return offset;
    }

    /** @return The page's text, to look for cue words in before {@link #pageOffset()}. */
    public String page() {
        return page;
    }

    /** @return Where the filter's input starts in {@link #page()}, or 0 when nothing is before it. */
    public int pageOffset() {
        return pageOffset;
    }

}
