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

import ai.philterd.phileas.model.filtering.Span;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A unit of a document for a {@link DocumentStep}: the whole filter call, including nested calls such as an email's
 * attachments, or one row of a CSV document or an Excel worksheet. A workbook's content outside its cells belongs to
 * no unit. It holds each part of the unit that was detected in the first pass, with the part's text and spans, and
 * the state steps keep for the unit.
 */
public final class DocumentUnit {

    /**
     * A part of the unit that was detected on its own, such as a line of a PDF or a cell of a row, and the spans
     * found in it, which are pending (no strategy chosen, no replacement made) and have offsets into its text.
     * @param text The part's text.
     * @param spans The spans found in it.
     * @param cut Whether the part was cut from longer text, such as a line of a PDF or a piece of split text, so a
     *            value at its start or end may continue outside it.
     */
    public record Part(String text, List<Span> spans, boolean cut) {
    }

    private final List<Part> parts = new ArrayList<>();
    private final Map<Object, Object> state = new ConcurrentHashMap<>();

    synchronized void add(final String text, final List<Span> spans, final boolean cut) {
        parts.add(new Part(text, Collections.unmodifiableList(spans), cut));
    }

    /**
     * @return The unit's parts in the order they were detected.
     */
    public synchronized List<Part> parts() {
        return List.copyOf(parts);
    }

    /**
     * Every span found in the unit, before overlapping spans are resolved. The same value can be found more than
     * once, as where a PDF's lines are also detected in pairs or split pieces overlap, and a value cut at the edge of
     * a part is found as a fragment; see {@link #distinctSpans()}. Each span's offsets are into its own part's text.
     * @return The spans, in the order their parts were detected.
     */
    public synchronized List<Span> spans() {
        final List<Span> spans = new ArrayList<>();
        for (final Part part : parts) {
            spans.addAll(part.spans());
        }
        return spans;
    }

    /**
     * The unit's values, each once: the spans of {@link #spans()} without repeats of a value already listed (the
     * same filter type, classification, and text) and without fragments. A fragment is a span at the start or end of
     * a part cut from longer text (see {@link Part#cut()}), with nothing but spaces and punctuation between it and
     * the edge, whose text is the end or start of a longer span of the same
     * type and classification in the unit, as when a value that wraps onto the next line of a PDF is also found in
     * part on either line. A short value at the edge of such a part that is also the start or end of a longer one is
     * therefore left out too. Parts that are not cut, such as CSV fields and worksheet cells, have no fragments.
     * @return The spans, in the order their values were first found. Each span's offsets are into the text of the
     *         part it was first found in.
     */
    public synchronized List<Span> distinctSpans() {

        final List<Span> all = new ArrayList<>();
        final List<Boolean> atStart = new ArrayList<>();
        final List<Boolean> atEnd = new ArrayList<>();
        for (final Part part : parts) {
            for (final Span span : part.spans()) {
                all.add(span);
                atStart.add(part.cut() && noLetterOrDigit(part.text(), 0, span.getCharacterStart()));
                atEnd.add(part.cut() && noLetterOrDigit(part.text(), span.getCharacterEnd(), part.text().length()));
            }
        }

        final List<Span> distinct = new ArrayList<>();
        final Set<List<Object>> seen = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            final Span span = all.get(i);
            if (isFragment(span, atStart.get(i), atEnd.get(i), all)) {
                continue;
            }
            if (seen.add(Arrays.asList(span.getFilterType(), span.getClassification(), span.getText()))) {
                distinct.add(span);
            }
        }
        return distinct;

    }

    // Whether only spaces and punctuation, if anything, are between the offsets, so a span there is at the edge.
    private static boolean noLetterOrDigit(final String text, final int from, final int to) {
        for (int i = Math.max(0, from); i < Math.min(text.length(), to); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    // A value cut at its part's end is the start of the whole value; one cut at the start is its end.
    private static boolean isFragment(final Span span, final boolean atStart, final boolean atEnd, final List<Span> all) {
        if (!atStart && !atEnd) {
            return false;
        }
        final String text = span.getText();
        for (final Span other : all) {
            final String longer = other.getText();
            if (other.getFilterType() != span.getFilterType()
                    || !Objects.equals(other.getClassification(), span.getClassification())
                    || longer == null || text == null || longer.length() <= text.length()) {
                continue;
            }
            if ((atEnd && longer.startsWith(text)) || (atStart && longer.endsWith(text))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The spans that remain once overlapping spans are resolved in each part, provisionally: no strategy has been
     * chosen yet, so every span that is not ignored, and that its filter did not mark as not applied, counts as
     * changing the text, and spans that yield to another are dropped, but spans of different types at the same
     * place are not disambiguated first. A span this drops can still remain when the document is filtered, and one
     * it keeps can be dropped.
     * @return The spans, in the order their parts were detected, as copies.
     */
    public synchronized List<Span> resolvedSpans() {
        final List<Span> spans = new ArrayList<>();
        for (final Part part : parts) {
            final List<Span> copies = part.spans().stream().map(Span::copy).toList();
            spans.addAll(Span.resolveOverlappingSpans(copies, part.text()));
        }
        return spans;
    }

    /**
     * Stores a value for the unit, for a strategy to read in the second pass.
     * @param key The key, which should be specific to the step that stores it, and equal for every copy of the
     *            strategy that reads it: a CSV or Excel column rule filters with a copy of the policy, whose
     *            strategies are other objects than the ones whose steps run.
     * @param value The value, or {@code null} to store none.
     */
    public void put(final Object key, final Object value) {
        if (value == null) {
            state.remove(key);
        } else {
            state.put(key, value);
        }
    }

    /**
     * @param key The key.
     * @return The value stored for the key, or {@code null}.
     */
    public Object get(final Object key) {
        return state.get(key);
    }

}
