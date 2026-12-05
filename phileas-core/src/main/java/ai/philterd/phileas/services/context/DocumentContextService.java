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

import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.ColumnFilterStrategy;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.model.filtering.Span;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The context service for one filter call: the caller's {@link ContextService}, which {@code CONTEXT}-scoped
 * replacements use, and a map kept for the call only, which {@code DOCUMENT}-scoped replacements use. The map is
 * never written to the caller's service, so document replacements never reach a shared or stored context, and two
 * documents filtered in the same context get independent replacements.
 */
public final class DocumentContextService implements ContextService {

    private static final Gson GSON = new Gson();

    private final ContextService delegate;
    private final Map<ReplacementKey, String> document = new ConcurrentHashMap<>();
    // Each strategy's settings, worked out once per strategy object for this call.
    private final Map<AbstractFilterStrategy, String> settings = new ConcurrentHashMap<>();
    private Long dateShiftDays;
    // A value the caller passed for a keyed date shift, used in place of one found in the document.
    private volatile String shiftKeyValue;

    private record ReplacementKey(String settings, String filterType, String token) {
    }

    // Which pass of a call with a DocumentStep is running (see DocumentPasses), or SINGLE for a call without one.
    private enum Pass { SINGLE, RECORDING, REPLAYING }

    // A part of a document as it was detected: the filters that ran on it, and where and what it was.
    private record PartKey(List<Filter> filters, String context, int piece, String text) {
    }

    private Pass pass = Pass.SINGLE;
    // The spans the first pass found in each part, which the second pass reuses rather than detecting again.
    private final Map<PartKey, List<Span>> recorded = new HashMap<>();
    // The units in the order the first pass began them; the first is the whole call.
    private final List<DocumentUnit> units = new ArrayList<>();
    // The units the walk is in, innermost first, as indexes into units, or NO_UNIT where the parts belong to none.
    private final Deque<Integer> openUnits = new ArrayDeque<>();
    // In openUnits, a stretch of the walk whose parts belong to no unit, such as a workbook's content outside cells.
    private static final int NO_UNIT = -1;
    // How many stretches of the walk are open whose parts are cut from longer text, such as a PDF's lines.
    private int cutParts;
    // The index the next unit the walk begins will have; the walk begins them in the same order in each pass.
    private int nextUnit;
    // Work the first pass did that the second reuses, such as a PDF's extracted text.
    private final Map<Object, Object> reused = new HashMap<>();

    private DocumentContextService(final ContextService delegate) {
        this.delegate = delegate;
    }

    /**
     * The context service for a filter call. A service already made for the call is returned as it is, so the
     * parts of one document filtered by nested calls, such as an email's attachments, share one map.
     * @param contextService The caller's context service.
     * @return The context service for the call.
     */
    public static ContextService forDocument(final ContextService contextService) {
        return contextService instanceof DocumentContextService ? contextService : new DocumentContextService(contextService);
    }

    /**
     * The document map of a filter call's context service.
     * @param contextService A context service.
     * @return The {@link DocumentContextService}, or {@code null} when the context service was not made for a
     *         filter call, as when a filter is used on its own.
     */
    public static DocumentContextService of(final ContextService contextService) {
        return contextService instanceof DocumentContextService document ? document : null;
    }

    /**
     * Whether a context service has a caller's context behind it: {@code false} for {@code null}, and for a filter
     * call's context service made from {@code null}.
     * @param contextService A context service.
     * @return {@code true} if {@code CONTEXT}-scoped replacements can be kept in it.
     */
    public static boolean hasContext(final ContextService contextService) {
        return contextService instanceof DocumentContextService document ? document.delegate != null : contextService != null;
    }

    /**
     * The replacement for a token in this document, made by the supplier the first time the token is seen by a rule
     * with those settings and that filter type. A value found by two filters, such as a name that is also a city, gets
     * a replacement for each, as in {@code CONTEXT} scope. Rules with the same settings share a replacement wherever
     * they are in the policy, so a value keeps one replacement across columns; rules with different settings never
     * do, so a stricter rule never receives a weaker rule's replacement. A supplier that returns {@code null} stores
     * nothing.
     * @param rule The policy strategy that produces the replacement.
     * @param token The detected value.
     * @param filterType The type of the filter that found it.
     * @param replacementSupplier Makes the replacement.
     * @return The replacement.
     */
    public String computeDocumentReplacementIfAbsent(final AbstractFilterStrategy rule, final String token,
                                                     final String filterType,
                                                     final Supplier<String> replacementSupplier) {
        return document.computeIfAbsent(new ReplacementKey(settingsOf(rule), filterType, token), key -> replacementSupplier.get());
    }

    /**
     * Stores the replacement for a token in this document.
     * @param rule The policy strategy that produces the replacement.
     * @param token The detected value.
     * @param filterType The type of the filter that found it.
     * @param replacement The replacement.
     */
    public void putDocumentReplacement(final AbstractFilterStrategy rule, final String token, final String filterType,
                                       final String replacement) {
        document.put(new ReplacementKey(settingsOf(rule), filterType, token), replacement);
    }

    /*
     * A rule's class and settings, without the ones that do not change a replacement: its id, a label for logs, and
     * its color, which only colors a PDF's boxes. Strategies do not override equals, so two rules with the same
     * settings are still two objects; this is what makes them the same rule here.
     */
    private String settingsOf(final AbstractFilterStrategy rule) {
        return settings.computeIfAbsent(rule, r -> {
            final JsonObject json = GSON.toJsonTree(r).getAsJsonObject();
            json.remove("id");
            json.remove("color");
            // A column rule's filterType does not change a random replacement, so it does not make another rule.
            if (AbstractFilterStrategy.RANDOM_REPLACE.equalsIgnoreCase(r.getStrategy())) {
                json.remove(ColumnFilterStrategy.COLUMN_FILTER_TYPE);
            }
            return r.getClass().getName() + json;
        });
    }

    /** Starts the first pass of a call with a document step: parts are detected and recorded, not filtered. */
    synchronized void startRecording() {
        pass = Pass.RECORDING;
        recorded.clear();
        reused.clear();
        units.clear();
        units.add(new DocumentUnit());
        openUnits.clear();
        openUnits.push(0);
        nextUnit = 1;
        cutParts = 0;
    }

    /** Starts the second pass of a call with a document step: parts are filtered with the spans the first found. */
    synchronized void startReplaying() {
        pass = Pass.REPLAYING;
        openUnits.clear();
        openUnits.push(0);
        nextUnit = 1;
        cutParts = 0;
    }

    /** The units the first pass began, the whole call first. */
    synchronized List<DocumentUnit> units() {
        return List.copyOf(units);
    }

    /**
     * Whether a call's context service is in the first pass of a call with a document step, which detects parts
     * without filtering them.
     * @param contextService A context service.
     * @return {@code true} in the first pass.
     */
    public static boolean isRecording(final ContextService contextService) {
        return contextService instanceof DocumentContextService document && document.recording();
    }

    private synchronized boolean recording() {
        return pass == Pass.RECORDING;
    }

    // Whether a warning was logged that this call cannot run its policy's document steps.
    private boolean warnedStepsNotRun;

    /** Whether this call is running in passes, so its document steps run. */
    synchronized boolean inPasses() {
        return pass != Pass.SINGLE;
    }

    /** Returns true the first time it is called for this call, so a warning is logged once. */
    synchronized boolean firstStepsNotRunWarning() {
        final boolean first = !warnedStepsNotRun;
        warnedStepsNotRun = true;
        return first;
    }

    /**
     * Whether this is the second pass of a call with a document step.
     * @return {@code true} in the second pass.
     */
    public synchronized boolean isReplaying() {
        return pass == Pass.REPLAYING;
    }

    /**
     * Begins a unit of the document smaller than the call, such as a row of a CSV document, for the parts detected
     * until {@link #endUnit(ContextService)}. Does nothing unless the context service is a call's.
     * @param contextService The call's context service.
     */
    public static void beginUnit(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.begin();
        }
    }

    /**
     * Ends the unit {@link #beginUnit(ContextService)} began.
     * @param contextService The call's context service.
     */
    public static void endUnit(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.end();
        }
    }

    /**
     * Begins a stretch of the walk whose parts belong to no unit, such as a workbook's content outside its rows,
     * until {@link #endNoUnit(ContextService)}. The parts are still detected once and reused, but no document step
     * sees them, and {@link #currentUnit(ContextService)} is {@code null} for them. A unit begun inside the stretch,
     * such as a row, is a unit as usual. Does nothing unless the context service is a call's.
     * @param contextService The call's context service.
     */
    public static void beginNoUnit(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.beginNone();
        }
    }

    /**
     * Ends the stretch {@link #beginNoUnit(ContextService)} began.
     * @param contextService The call's context service.
     */
    public static void endNoUnit(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.end();
        }
    }

    /**
     * Begins a stretch of the walk whose parts are cut from longer text, such as a PDF's lines or the pieces of
     * split text, so a value can be cut at a part's edge, until {@link #endCutParts(ContextService)}. See
     * {@link DocumentUnit#distinctSpans()}. Does nothing unless the context service is a call's.
     * @param contextService The call's context service.
     */
    public static void beginCutParts(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.cut(1);
        }
    }

    /**
     * Ends the stretch {@link #beginCutParts(ContextService)} began.
     * @param contextService The call's context service.
     */
    public static void endCutParts(final ContextService contextService) {
        if (contextService instanceof DocumentContextService document) {
            document.cut(-1);
        }
    }

    private synchronized void cut(final int change) {
        if (pass != Pass.SINGLE) {
            cutParts = Math.max(0, cutParts + change);
        }
    }

    private synchronized void beginNone() {
        if (pass != Pass.SINGLE) {
            openUnits.push(NO_UNIT);
        }
    }

    private synchronized void begin() {
        if (pass == Pass.SINGLE) {
            return;
        }
        final int index = nextUnit++;
        if (pass == Pass.RECORDING) {
            units.add(new DocumentUnit());
        }
        openUnits.push(index);
    }

    private synchronized void end() {
        if (pass != Pass.SINGLE && openUnits.size() > 1) {
            openUnits.pop();
        }
    }

    /**
     * The unit the walk is in, whose state the document steps set after the first pass, for a strategy to read
     * when it makes a replacement in the second pass.
     * @param contextService A context service.
     * @return The unit, or {@code null} outside the second pass of a call with a document step.
     */
    public static DocumentUnit currentUnit(final ContextService contextService) {
        return contextService instanceof DocumentContextService document ? document.current() : null;
    }

    private synchronized DocumentUnit current() {
        if (pass != Pass.REPLAYING || openUnits.isEmpty() || openUnits.peek() == NO_UNIT
                || openUnits.peek() >= units.size()) {
            return null;
        }
        return units.get(openUnits.peek());
    }

    /**
     * Computes a value once for both passes of a call with a document step, such as the text extracted from a
     * document: the first pass computes it and the second reuses it. Outside a call with a document step it is
     * computed each time.
     * @param contextService The call's context service.
     * @param key The value's key, compared with {@code equals}, such as the input document's bytes wrapped in a
     *            {@link java.nio.ByteBuffer}, which an email's attachment has again in the second pass.
     * @param compute Computes the value.
     * @param <T> The value's type.
     * @return The value.
     * @throws Exception Thrown if the value cannot be computed.
     */
    @SuppressWarnings("unchecked")
    public static <T> T reuseAcrossPasses(final ContextService contextService, final Object key,
                                          final Callable<T> compute) throws Exception {
        if (!(contextService instanceof DocumentContextService document)) {
            return compute.call();
        }
        synchronized (document) {
            if (document.pass == Pass.REPLAYING && document.reused.containsKey(key)) {
                return (T) document.reused.remove(key);
            }
        }
        final T value = compute.call();
        synchronized (document) {
            if (document.pass == Pass.RECORDING) {
                document.reused.put(key, value);
            }
        }
        return value;
    }

    /**
     * In the first pass, records the spans detected in a part, for the document steps and for the second pass.
     * @param filters The filters that ran on the part.
     * @param context The context.
     * @param piece The piece number.
     * @param text The part's text.
     * @param spans The spans found, which are pending.
     */
    public synchronized void record(final List<Filter> filters, final String context, final int piece,
                                    final String text, final List<Span> spans) {
        if (pass != Pass.RECORDING) {
            return;
        }
        recorded.put(new PartKey(filters, context, piece, text), spans.stream().map(DocumentContextService::copy).toList());
        final int unit = openUnits.peek();
        if (unit != NO_UNIT) {
            units.get(unit).add(text, spans.stream().map(DocumentContextService::copy).toList(), cutParts > 0);
        }
    }

    /**
     * In the second pass, the spans the first pass detected in a part, as copies.
     * @param filters The filters that run on the part.
     * @param context The context.
     * @param piece The piece number.
     * @param text The part's text.
     * @return The spans, or {@code null} outside the second pass or if the first pass did not detect the part.
     */
    public synchronized List<Span> recorded(final List<Filter> filters, final String context, final int piece,
                                            final String text) {
        if (pass != Pass.REPLAYING) {
            return null;
        }
        final List<Span> spans = recorded.get(new PartKey(filters, context, piece, text));
        return spans == null ? null : new ArrayList<>(spans.stream().map(DocumentContextService::copy).toList());
    }

    // A copy of a detected span with what detection set on it that Span.copy() leaves out.
    private static Span copy(final Span span) {
        final Span copy = span.copy();
        copy.setPattern(span.getPattern());
        copy.setAlwaysValid(span.isAlwaysValid());
        return copy;
    }

    /**
     * Gets the random date shift shared by all document-scoped SHIFT rules in this call.
     * @param shiftSupplier Computes the shift in days from the first date.
     * @return The shift in days.
     */
    /**
     * The value the caller passed for a keyed date shift (see
     * {@link ai.philterd.phileas.services.filters.filtering.FilterOptions#withShiftKeyValue(String)}), or {@code null}.
     * @return The value.
     */
    public String getShiftKeyValue() {
        return shiftKeyValue;
    }

    void setShiftKeyValue(final String shiftKeyValue) {
        this.shiftKeyValue = shiftKeyValue;
    }

    public synchronized long documentDateShiftDays(final LongSupplier shiftSupplier) {
        if (dateShiftDays == null) {
            dateShiftDays = shiftSupplier.getAsLong();
        }
        return dateShiftDays;
    }

    @Override
    public boolean containsToken(final String token) {
        return delegate.containsToken(token);
    }

    @Override
    public boolean containsReplacement(final String replacement) {
        return delegate.containsReplacement(replacement);
    }

    @Override
    public String getReplacement(final String token) {
        return delegate.getReplacement(token);
    }

    @Override
    public void putReplacement(final String token, final String replacement, final String filterType) {
        delegate.putReplacement(token, replacement, filterType);
    }

    @Override
    public String computeReplacementIfAbsent(final String token, final String filterType,
                                             final Supplier<String> replacementSupplier) {
        return delegate.computeReplacementIfAbsent(token, filterType, replacementSupplier);
    }

    @Override
    public String computeValueIfAbsent(final String key, final String filterType, final Supplier<String> valueSupplier) {
        return delegate.computeValueIfAbsent(key, filterType, valueSupplier);
    }

}
