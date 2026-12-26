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
package ai.philterd.phileas.filters.cases;

import java.util.ArrayList;
import java.util.List;

/**
 * The sentences each value is placed in. Most missed redactions come from the text around a value rather than
 * the value itself: issue #625 lost a tracking number that was redacted after "the tracking number is" and
 * not after "reference". So every value is tested with and without a contextual term, at the start, middle,
 * and end of a sentence, beside punctuation, on its own line, and next to another identifier.
 *
 * <p>The words around the value are chosen not to be contextual terms of any filter, so that only {@code cue}
 * contexts have one.
 *
 * <p>A value split across a line break is a form, not a context, because only some filters accept one: the
 * SSN, EIN, ITIN, and Canadian SIN filters accept a line break after a hyphen, and the IBAN filter accepts one
 * between groups. Each of the first four also has a form split without the hyphen, which must not be redacted.
 * No other filter accepts a line break inside a value.
 */
public final class Contexts {

    private Contexts() {
    }

    /**
     * A sentence with a place for the value.
     * @param name The context's name, used in case IDs.
     * @param template The sentence, with {@code {v}} for the value and {@code {cue}} for a contextual term.
     * @param redacted Whether the value is expected to be redacted in this sentence.
     */
    public record Context(String name, String template, boolean redacted) {

        Context(final String name, final String template) {
            this(name, template, true);
        }

        boolean hasCue() {
            return template.contains("{cue}");
        }

    }

    /** A placed value: the text, and where the value starts and ends in it. */
    public record Placed(String text, int start, int end) {
    }

    /** The contexts a value is placed in. Only {@code cue} has a contextual term. */
    public static final List<Context> CONTEXTS = List.of(
            new Context("cue", "The {cue} is {v} for this record."),
            new Context("no-cue", "Reference {v} is on file."),
            new Context("start", "{v} is on file."),
            new Context("end", "Please use {v}"),
            new Context("end-period", "Please use {v}."),
            new Context("comma", "Use {v}, then continue."),
            new Context("parentheses", "See the file ({v}) for details."),
            new Context("quotes", "The value \"{v}\" is on file."),
            new Context("own-line", "First line\n{v}\nLast line"),
            new Context("next-to-identifier", "Values {v} and AB-1234 are on file.")
    );

    /**
     * Returns the contexts for a form. A form that needs a contextual term gets one just before the value in
     * every context, so the punctuation and line breaks around the value are still tested with the term well
     * inside the filter's window, and keeps the plain {@code no-cue} sentence as a case where nothing is
     * expected to be redacted. It also gets the term a few words before the value, inside the window, and
     * nine words before it, outside the window, where nothing is expected to be redacted.
     */
    public static List<Context> forForm(final FilterCases.Form form) {

        if (!form.redacted()) {
            return CONTEXTS.stream().map(c -> new Context(c.name(), c.template(), false)).toList();
        }

        if (!form.cueRequired()) {
            return CONTEXTS;
        }

        final List<Context> contexts = new ArrayList<>();
        for (final Context context : CONTEXTS) {
            if (context.hasCue()) {
                contexts.add(context);
            } else {
                contexts.add(new Context("cue-" + context.name(), context.template().replace("{v}", "{cue} {v}")));
            }
        }
        contexts.add(new Context("without-cue", "Reference {v} is on file.", false));
        // The term a few words back, still inside the default window of five words: three words between it and
        // the value, and a term of up to two words. Then the term too far back to count.
        contexts.add(new Context("cue-few-words-back", "The {cue} we have is {v}."));
        contexts.add(new Context("cue-out-of-window", "The {cue} that we have on file for this person is {v}.", false));
        return contexts;

    }

    /** Places a value and a contextual term in a context. */
    public static Placed place(final Context context, final String cue, final String value) {

        final String withCue = context.template().replace("{cue}", cue);
        final int start = withCue.indexOf("{v}");
        final String text = withCue.substring(0, start) + value + withCue.substring(start + "{v}".length());
        return new Placed(text, start, start + value.length());

    }

}
