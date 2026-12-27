/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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

import ai.philterd.phileas.model.formats.lapps.Annotation;
import ai.philterd.phileas.model.formats.lapps.Lapps;
import ai.philterd.phileas.model.formats.lapps.View;
import com.google.gson.Gson;
import com.google.gson.annotations.Expose;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * Represents a location in text identified as sensitive information.
 */
public final class Span {

    @Expose
    private int characterStart;

    @Expose
    private int characterEnd;

    @Expose
    private FilterType filterType;

    @Expose
    private String context;

    @Expose
    private String classification;

    @Expose
    private double confidence;

    @Expose
    private String text;

    @Expose
    private String replacement;

    @Expose
    private String salt;

    @Expose
    private boolean ignored;

    @Expose
    private boolean applied;

    // The priority of the filter that identified this span.
    @Expose
    private int priority;

    // How the value's class was decided, when its filter asks a decision model; otherwise null.
    @Expose
    private ClassDecision classDecision;

    // Redaction bar color from the applying strategy. Only used when rendering a PDF.
    private transient String color;

    // The strategy that made the replacement (see Replacement#getStrategy()), or null.
    private transient String strategy;

    // The textual (non-compiled) regex expression, if any, used to identify the span.
    // This is used to validate a regex after finding.
    private transient String pattern;

    // The window of tokens around the span.
    private transient String[] window;

    // Whether the span should always pass validation.
    private transient boolean alwaysValid = false;

    // Filter types this span gives way to: it is dropped where a span of one of them that changes the text
    // covers it whole. Used for values found only by a cue word, which a validated filter covering them outranks.
    private transient Set<FilterType> yieldsTo = Collections.emptySet();

    // How far into the span its value starts, when it has a keyword before the value. A span of a type in yieldsTo has
    // to cover only the value for this span to give way.
    @SuppressWarnings("java:S2065") // Gson leaves out transient fields.
    private transient int valueOffset;

    // Filter types that give way to this span where it covers one of theirs whole and changes the text. Used for a
    // plain number after a cue word, which another filter could also match by its length alone.
    private transient Set<FilterType> outranks = Collections.emptySet();

    // The cue word the span's value was found after, or null if it was not found by a cue word.
    private transient Cue cue;

    // What found the cue word, when the filter type does not tell it apart: two custom identifiers share a type.
    @SuppressWarnings("java:S2065") // Gson leaves out transient fields, and this can be a filter.
    private transient Object cueSource;

    // Chooses the span's strategy and makes its replacement as its filter would, or null if the filter set none.
    private transient Replacer replacer;

    // Whether the span was detected without a strategy chosen or a replacement made, which select() and
    // replace() then do.
    private transient boolean pending;

    // The strategy select() chose for a pending span, or null before it runs.
    private transient Selection selection;

    // Whether the span is removed when no strategy applies, or its replacement equals its text ignoring case,
    // as a PhEye span is.
    private transient boolean keptOnlyWhenChanged;

    // What the span's filter matched, when the span was trimmed to less than that; otherwise null.
    private transient String matchedText;

    private int lineNumber = 0;
    private int pageNumber = 0;
    private int paragraphNumber = 0;
    // For a CSV document, the field's row and column, counting from 1; otherwise null, and left out of JSON.
    private Integer row;
    private Integer column;
    private float lowerLeftX;
    private float lowerLeftY;
    private float upperRightX;
    private float upperRightY;

    private transient String lineHash;

    // The label of the per-page policy assignment that found this span in a PDF, or null.
    private String pageAssignment;

    /**
     * Don't use this constructor.
     * Use <code>span.make()</code> instead.
     */
    public Span() {

    }

    /**
     * Creates a new span. Use the static <code>make</code> function to create a new {@link Span}.
     * @param characterStart The character-based index of the start of the span.
     * @param characterEnd The character-based index of the end of the span.
     * @param filterType The {@link FilterType type} of the span.
     * @param context The context.
     * @param confidence The confidence.
     * @param text The text identified by the span.
     * @param replacement The replacement (anonymized) value for the span.
     * @param ignored Whether the span was ignored.
     * @param applied Whether the span was applied.
     * @param window The tokens surrounding the span.
     */
    private Span(int characterStart, int characterEnd, FilterType filterType, String context,
                 double confidence, String text, String replacement, String salt, boolean ignored, boolean applied,
                 String[] window, int priority) {

        this.characterStart = characterStart;
        this.characterEnd = characterEnd;
        this.filterType = filterType;
        this.context = context;
        this.confidence = confidence;
        this.text = text;
        this.replacement = replacement;
        this.salt = salt;
        this.ignored = ignored;
        this.applied = applied;
        this.window = window;
        this.priority = priority;

    }

    /**
     * Creates a new span.
     * @param characterStart The character-based index of the start of the span.
     * @param characterEnd The character-based index of the end of the span.
     * @param filterType The {@link FilterType type} of the span.
     * @param context The context.
     * @param confidence The confidence.
     * @param text The text identified by the span.
     * @param replacement The replacement (anonymized) value for the span.
     * @param ignored Whether the found span is ultimately ignored.
     * @param priority The priority of the filter that identified this span.
     * @return A {@link Span} object with the given properties.
     */
    public static Span make(int characterStart, int characterEnd, FilterType filterType, String context,
                            double confidence, String text, String replacement, String salt,
                            boolean ignored, boolean applied, String[] window, int priority) {

        return new Span(characterStart, characterEnd, filterType, context, confidence, text,
                replacement, salt, ignored, applied, window, priority);

    }

    /**
     * Makes a copy of this span.
     * @return A copy of the span.
     */
    public Span copy() {

        final Span copy = Span.make(characterStart, characterEnd, filterType, context, confidence, text,
                replacement, salt, ignored, applied, window, priority);

        copy.setColor(color);
        copy.setStrategy(strategy);
        copy.setClassification(classification);
        copy.setPageAssignment(pageAssignment);
        copy.setYieldsTo(yieldsTo);
        copy.setValueOffset(valueOffset);
        copy.setOutranks(outranks);
        copy.setCue(cue);
        copy.setCueSource(cueSource);
        copy.setClassDecision(classDecision);
        copy.setReplacer(replacer);
        copy.setMatchedText(matchedText);
        copy.pending = pending;
        copy.selection = selection;
        copy.keptOnlyWhenChanged = keptOnlyWhenChanged;

        return copy;

    }

    /**
     * Shift spans a given distance.
     * @param shift The distance to shift the spans.
     * @param ignoreSpan The {@link Span span} to ignore.
     * @param spans The list of {@link Span spans}.
     * @return A list of {@link Span spans} shifted per the input parameters.
     */
    public static List<Span> shiftSpans(final int shift, final Span ignoreSpan, final List<Span> spans) {

        final List<Span> shiftedSpans = new LinkedList<>();

        for(final Span span : spans) {

            if(span != ignoreSpan) {

                final int start = span.getCharacterStart() + shift;
                final int end = span.getCharacterEnd() + shift;

                final Span shifted = span.copy();
                shifted.setCharacterStart(start);
                shifted.setCharacterEnd(end);
                shifted.setCue(span.getCue() == null ? null : span.getCue().shift(shift));
                shiftedSpans.add(shifted);

            }

        }

        return shiftedSpans;

    }

    /**
     * Shift spans a given distance.
     * @param shift The distance to shift the spans.
     * @param spans The list of {@link Span spans}.
     * @return A list of {@link Span spans} shifted per the input parameters.
     */
    public static List<Span> shiftSpans(int shift, List<Span> spans) {

        final List<Span> shiftedSpans = new LinkedList<>();

        for(final Span span : spans) {

                final int start = span.getCharacterStart() + shift;
                final int end = span.getCharacterEnd() + shift;

                final Span shifted = span.copy();
                shifted.setCharacterStart(start);
                shifted.setCharacterEnd(end);
                shifted.setCue(span.getCue() == null ? null : span.getCue().shift(shift));
                shiftedSpans.add(shifted);

        }

        return shiftedSpans;

    }

    /**
     * Determine if an index is in a span.
     * @param index The index.
     * @param spans A list of {@link Span spans} to check.
     * @return The span encasing the index if found. Otherwise, <code>null</code>.
     */
    public static Span doesIndexStartSpan(final int index, final List<Span> spans) {

        for(final Span span : spans) {

            if(index == span.getCharacterStart()) {
                return span;
            }

        }

        return null;

    }

    public static boolean doesSpanExist(final int startIndex, final int endIndex, final List<Span> spans) {

        for(final Span span : spans) {

            if(startIndex == span.getCharacterStart() && endIndex == span.getCharacterEnd()) {
                return true;
            }

        }

        return false;

    }

    /**
     * Gets the text the span covers.
     * @param text The text.
     * @return The text the span covers.
     */
    public String getText(String text) {

        return text.substring(characterStart, characterEnd);

    }

    /**
     * Gets the identical spans that differ only by their filter type.
     * @param spans A list of {@link Span spans}.
     * @return A list of the identical {@link Span spans} from the input list.
     */
    public static List<Span> getIdenticalSpans(Span span, List<Span> spans) {

        final Set<Span> identicalSpans = new LinkedHashSet<>();

        for(final Span span1 : spans) {

            // Matching the character start and end indexes is sufficient.
            // If the confidence is not equal don't add it.
            // The span with the highest confidence will be used.
            if(span1.getCharacterStart() == span.getCharacterStart()
                    && span1.getCharacterEnd() == span.getCharacterEnd()
                    && span1.getFilterType() != span.getFilterType()
                    && span1.getConfidence() == span.getConfidence()
                    && span1.getLowerLeftX() == span.getLowerLeftX()
                    && span1.getLowerLeftY() == span.getLowerLeftY()
                    && span1.getUpperRightX() == span.getUpperRightX()
                    && span1.getUpperRightY() == span.getUpperRightY()
                    && span1.getLineNumber() == span.getLineNumber()
                    && span1.getPageNumber() == span.getPageNumber()
                    && span1.getParagraphNumber() == span.getParagraphNumber()
                    && !span1.equals(span)) {

                identicalSpans.add(span1);

            }

        }

        return new LinkedList<>(identicalSpans);

    }

    /**
     * Determines if two spans are immediately adjacent.
     * <code>span1</code> must occur in the test prior to <code>span2</code>.
     * @param span1 The first span.
     * @param span2 The second span.
     * @return <code>true</code> if the spans are immediately adjacent.
     */
    public static boolean areSpansAdjacent(final Span span1, final Span span2, final String text) {

        if(span1.getCharacterStart() > span2.getCharacterStart()) {
            return false;
        }

        if(span1.getCharacterEnd() == span1.getCharacterStart() + 1) {

            // The two spans are right next to each other.
            return true;

        }

        final String separators = text.substring(span1.getCharacterEnd(), span2.getCharacterStart() - 1);

        // The two spans are only separated by whitespace.
        return StringUtils.isWhitespace(separators) || StringUtils.equals(",", separators.trim());

    }

    /**
     * Create a list of spans from LAPPS JSON.
     * @param lappsJson LAPPS JSON.
     * @return A list of spans.
     */
    public static List<Span> fromLappsJson(String lappsJson) {

        final List<Span> spans = new LinkedList<>();

        final Gson gson = new Gson();
        final Lapps lapps = gson.fromJson(lappsJson, Lapps.class);

        for(final View view : lapps.getViews()) {

            for(final Annotation annotation : view.getAnnotations()) {

                if(Strings.CI.equals(Lapps.NAMED_ENTITY, annotation.getType())) {

                    if(annotation.getFeatures() != null) {

                        final Span span = new Span();

                        span.setCharacterStart(annotation.getStart());
                        span.setCharacterEnd(annotation.getEnd());
                        span.setText(lapps.getText().getValue().substring(annotation.getStart(), annotation.getEnd()));

                        if(Strings.CI.equals("PER", annotation.getFeatures().getCategory())) {

                            span.setFilterType(FilterType.PERSON);
                            span.setClassification("PER");

                        } else {

                            // The other types are defined in Inception.
                            // DATE EMAIL PER PHONE SSN STATE ...
                            // If I make their names in Inception make the FilterType I can just use those names.
                            span.setFilterType(FilterType.valueOf(annotation.getFeatures().getCategory()));

                        }

                        spans.add(span);

                    }

                }

            }

        }

        return spans;

    }

    /**
     * Resolves a list of spans that may overlap down to a set of non-overlapping spans, keeping a
     * single winner per group of overlapping spans. The winner is the longest span; ties are broken
     * by the highest confidence, then by the highest priority. Exact duplicates collapse to one.
     * The given list is not modified.
     * @param spans A list of {@link Span spans} that may or may not contain overlapping spans.
     * @return A list of {@link Span spans} without overlapping spans.
     */
    public static List<Span> dropOverlappingSpans(final List<Span> spans) {

        // Rank spans best-first: longest, then highest confidence, then highest priority. The final
        // tie-break on start position makes the output deterministic. A defensive copy is sorted so
        // the caller's list is never mutated.
        final List<Span> ranked = new LinkedList<>(spans);
        ranked.sort(Comparator.comparingInt(Span::length).reversed()
                .thenComparing(Comparator.comparingDouble(Span::getConfidence).reversed())
                .thenComparing(Comparator.comparingInt(Span::getPriority).reversed())
                .thenComparingInt(Span::getCharacterStart));

        // Greedily keep a span only if it does not overlap a span already kept. Because spans are
        // processed best-first, any overlap with an already-kept span means this span lost the
        // ranking, so it is dropped. This yields exactly one winner per group of overlapping spans
        // and collapses exact duplicates (a duplicate overlaps the copy already kept). Replaces the
        // previous O(n^3) pairwise-and-recurse approach, which also used an invalid sort comparator.
        final List<Span> nonOverlappingSpans = new LinkedList<>();

        // Kept spans do not overlap, so their ends never decrease in order of start, and only the kept
        // span starting last before a span's end can overlap it.
        final NavigableMap<Integer, Integer> keptEnds = new TreeMap<>();

        for (final Span span : ranked) {

            final Map.Entry<Integer, Integer> before = keptEnds.lowerEntry(span.getCharacterEnd());

            if (before == null || before.getValue() <= span.getCharacterStart()) {
                nonOverlappingSpans.add(span);
                keptEnds.merge(span.getCharacterStart(), span.getCharacterEnd(), Math::max);
            }

        }

        // Return the surviving spans in document order (the greedy pass above produces them in rank
        // order) so the result is deterministic and intuitive for callers.
        nonOverlappingSpans.sort(Comparator.comparingInt(Span::getCharacterStart));

        return nonOverlappingSpans;

    }

    /**
     * Resolves overlapping spans so that a span that changes text is not lost to a span of another
     * filter. A span is first dropped as by {@link #dropYieldingSpans(List)}. Spans are then resolved as
     * by {@link #dropOverlappingSpans(List)}, except that a span that is ignored or not applied changes no
     * text, so it does not hide a span of another filter. It still
     * hides a span of its own filter, and is kept only where it overlaps no other span. A dropped span
     * that partly overlaps a kept span of another filter is restored: the earlier of the two stays whole
     * and the later is trimmed to the text the earlier does not cover. The given list and spans are not
     * modified.
     * @param identifiedSpans A list of {@link Span spans} that may or may not contain overlapping spans.
     * @param input The text the span offsets refer to.
     * @return A list of {@link Span spans} without overlapping spans, in document order.
     */
    public static List<Span> resolveOverlappingSpans(final List<Span> identifiedSpans, final String input) {

        final List<Span> spans = dropYieldingSpans(identifiedSpans);

        final List<Span> ranked = dropOverlappingSpans(spans);

        if (ranked.size() == spans.size()) {
            return ranked;
        }

        final List<Span> unchanging = ranked.stream().filter(span -> !changesText(span)).toList();
        final DisjointSpans unchangingIndex = new DisjointSpans(unchanging);

        // The spans kept by rank stay, so nothing they cover is lost.
        final List<Span> kept = new ArrayList<>(ranked.stream().filter(Span::changesText).toList());

        final Set<Span> keptSpans = Collections.newSetFromMap(new IdentityHashMap<>());
        keptSpans.addAll(kept);

        final List<Span> dropped = spans.stream()
                .filter(Span::changesText)
                .filter(span -> !keptSpans.contains(span))
                .filter(span -> unchangingIndex.overlapping(span).stream().noneMatch(other -> other.getFilterType() == span.getFilterType()))
                .toList();

        // A span that overlaps only spans that change no text is free to be kept.
        final DisjointSpans rankedIndex = new DisjointSpans(kept);
        kept.addAll(dropOverlappingSpans(dropped.stream()
                .filter(span -> rankedIndex.overlapping(span).isEmpty())
                .toList()));

        final DisjointSpans keptIndex = new DisjointSpans(kept);
        final List<Span> candidates = new ArrayList<>(kept);
        for (final Span span : dropped) {
            if (partlyOverlapsAnotherFilter(span, keptIndex.overlapping(span))) {
                candidates.add(span);
            }
        }

        candidates.sort(Comparator.comparingInt(Span::getCharacterStart)
                .thenComparing(Comparator.comparingInt(Span::getCharacterEnd).reversed()));

        final List<Span> resolved = new LinkedList<>();
        int coveredTo = 0;

        for (final Span candidate : candidates) {

            if (candidate.getCharacterEnd() <= coveredTo) {
                continue;
            }

            if (candidate.getCharacterStart() >= coveredTo) {
                resolved.add(candidate);
                coveredTo = candidate.getCharacterEnd();
                continue;
            }

            final Span trimmed = trimStart(candidate, coveredTo, input);
            if (trimmed != null) {
                resolved.add(trimmed);
                coveredTo = candidate.getCharacterEnd();
            }

        }

        // The spans that change no text do not overlap each other, so only the resolved spans
        // from above can hide one.
        final DisjointSpans resolvedIndex = new DisjointSpans(resolved);
        for (final Span span : unchanging) {
            if (resolvedIndex.overlapping(span).isEmpty()) {
                resolved.add(span);
            }
        }

        resolved.sort(Comparator.comparingInt(Span::getCharacterStart));

        return resolved;

    }

    /** Whether a span of another filter was found after a cue word nearer than the given span's. */
    private static boolean hasNearerCue(final Span other, final Span span) {
        return span.cue != null && other.cue != null && !other.cueSource().equals(span.cueSource())
                && other.cue.isNearerThan(span.cue);
    }

    private Object cueSource() {
        return cueSource == null ? filterType : cueSource;
    }

    // Whether the outer span covers all of the inner span's text.
    private static boolean covers(final Span outer, final Span inner) {
        return outer.getCharacterStart() <= inner.getCharacterStart() && outer.getCharacterEnd() >= inner.getCharacterEnd();
    }

    private static boolean changesText(final Span span) {
        return span.isApplied() && !span.isIgnored();
    }

    /**
     * The spans without those that are covered whole by a span, changing the text, of a type they yield to (see
     * {@link #setYieldsTo(Set)}), or that overlap a span of another filter found after a nearer cue word (see
     * {@link #setCue(Cue)}), or that a span which outranks their type covers whole (see {@link #setOutranks(Set)}).
     * A span that changes no text does not outrank one of another filter, as in the
     * rest of the resolution. The given list is not modified.
     * @param spans A list of {@link Span spans}.
     * @return The spans that do not yield to another.
     */
    public static List<Span> dropYieldingSpans(final List<Span> spans) {

        if (spans.stream().allMatch(span -> span.yieldsTo.isEmpty() && span.outranks.isEmpty() && span.cue == null)) {
            return spans;
        }

        final OverlapIndex index = new OverlapIndex(spans);
        final Set<Span> yielding = Collections.newSetFromMap(new IdentityHashMap<>());

        for (final Span span : spans) {
            if (yields(span, index)) {
                yielding.add(span);
            }
        }

        final List<Span> kept = new ArrayList<>(spans.size());

        for (final Span span : spans) {

            // A span that gives way itself outranks nothing, so three spans cannot each drop another.
            if (!yielding.contains(span) && index.overlapping(span).stream().noneMatch(other ->
                    other.outranks.contains(span.getFilterType()) && changesText(other) && covers(other, span)
                            && !yielding.contains(other))) {
                kept.add(span);
            }

        }

        return kept;

    }

    /** Whether a span gives way to another, by its {@code yieldsTo} types or a nearer cue word. */
    private static boolean yields(final Span span, final OverlapIndex index) {
        return (!span.yieldsTo.isEmpty() || span.cue != null) && index.overlapping(span).stream().anyMatch(other ->
                changesText(other)
                        && ((span.yieldsTo.contains(other.getFilterType()) && coversValue(other, span))
                            || hasNearerCue(other, span)));
    }

    /** Whether a span covers the value of another, which starts after any keyword in it. */
    private static boolean coversValue(final Span outer, final Span inner) {
        return outer.getCharacterStart() <= inner.getCharacterStart() + inner.valueOffset
                && outer.getCharacterEnd() >= inner.getCharacterEnd();
    }

    /** Finds the spans that overlap one, among spans that may overlap each other, without comparing every pair. */
    private static final class OverlapIndex {

        private final List<Span> byStart;
        // For each span in order of start, the furthest end of it and the spans before it.
        private final int[] furthestEnds;

        private OverlapIndex(final List<Span> spans) {
            byStart = new ArrayList<>(spans);
            byStart.sort(Comparator.comparingInt(Span::getCharacterStart));
            furthestEnds = new int[byStart.size()];
            int furthest = Integer.MIN_VALUE;
            for (int i = 0; i < furthestEnds.length; i++) {
                furthest = Math.max(furthest, byStart.get(i).getCharacterEnd());
                furthestEnds[i] = furthest;
            }
        }

        /** The other spans that overlap a span. */
        private List<Span> overlapping(final Span span) {

            // The first span that starts at or after the end of this one.
            int low = 0;
            int high = byStart.size();
            while (low < high) {
                final int middle = (low + high) >>> 1;
                if (byStart.get(middle).getCharacterStart() < span.getCharacterEnd()) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }

            final List<Span> found = new ArrayList<>();
            for (int i = low - 1; i >= 0 && furthestEnds[i] > span.getCharacterStart(); i--) {
                if (byStart.get(i) != span && byStart.get(i).getCharacterEnd() > span.getCharacterStart()) {
                    found.add(byStart.get(i));
                }
            }
            return found;

        }

    }

    private static boolean partlyOverlapsAnotherFilter(final Span span, final List<Span> kept) {

        boolean partlyOverlaps = false;

        for (final Span other : kept) {
            if (span == other || !overlaps(span, other)) {
                continue;
            }
            if (span.getCharacterStart() >= other.getCharacterStart() && span.getCharacterEnd() <= other.getCharacterEnd()) {
                return false;
            }
            if (span.getFilterType() != other.getFilterType()) {
                partlyOverlaps = true;
            }
        }

        return partlyOverlaps;

    }

    // Returns a copy of the span that starts at the first non-whitespace character at or after start,
    // or null if what is left has no letter or digit to redact.
    private static Span trimStart(final Span span, final int start, final String input) {

        int trimmedStart = start;
        while (trimmedStart < span.getCharacterEnd() && Character.isWhitespace(input.charAt(trimmedStart))) {
            trimmedStart++;
        }

        final String text = input.substring(trimmedStart, span.getCharacterEnd());
        if (text.chars().noneMatch(Character::isLetterOrDigit)) {
            return null;
        }

        final Span trimmed = span.copy();
        trimmed.setCharacterStart(trimmedStart);
        trimmed.setText(text);
        trimmed.setMatchedText(span.getMatchedText() != null ? span.getMatchedText() : span.getText());

        return trimmed;

    }

    /**
     * Spans that do not overlap each other, sorted so that the spans overlapping a given span are
     * found by a binary search rather than a scan of every span.
     */
    private static final class DisjointSpans {

        private final List<Span> sorted;

        private DisjointSpans(final List<Span> spans) {
            this.sorted = new ArrayList<>(spans);
            this.sorted.sort(Comparator.comparingInt(Span::getCharacterStart).thenComparingInt(Span::getCharacterEnd));
        }

        /**
         * Gets the spans that overlap the given span. Because the spans do not overlap each other,
         * their ends never decrease in order of start, so these are the spans from the first one
         * that ends after the given span starts up to the last one that starts before it ends.
         */
        private List<Span> overlapping(final Span span) {

            int low = 0;
            int high = sorted.size();
            while (low < high) {
                final int middle = (low + high) >>> 1;
                if (sorted.get(middle).getCharacterEnd() <= span.getCharacterStart()) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }

            final List<Span> overlapping = new ArrayList<>();
            for (int i = low; i < sorted.size() && sorted.get(i).getCharacterStart() < span.getCharacterEnd(); i++) {
                if (overlaps(span, sorted.get(i))) {
                    overlapping.add(sorted.get(i));
                }
            }

            return overlapping;

        }

    }

    /**
     * Determines if two spans share at least one character. The end of a span is exclusive, so two
     * spans that merely abut, where one begins at the character the other ends at, share no
     * character and do not overlap.
     * @param span1 The first span.
     * @param span2 The second span.
     * @return <code>true</code> if the spans overlap.
     */
    private static boolean overlaps(final Span span1, final Span span2) {

        return span1.getCharacterStart() < span2.getCharacterEnd()
                && span2.getCharacterStart() < span1.getCharacterEnd();

    }

    @Override
    public int hashCode() {

        return new HashCodeBuilder(17, 37).
                append(characterStart).
                append(characterEnd).
                append(filterType).
                append(confidence).
                append(context).
                append(text).
                append(replacement).
                append(salt).
                append(ignored).
                append(applied).
                append(classification).
                append(classDecision).
                append(priority).
                append(lowerLeftX).
                append(lowerLeftY).
                append(upperRightX).
                append(upperRightY).
                append(lineNumber).
                append(pageNumber).
                append(paragraphNumber).
                append(row).
                append(column).
                append(pageAssignment).
                toHashCode();

    }

    @Override
    public boolean equals(Object o) {

        if (this == o) {
            return true;
        }

        if (!(o instanceof Span)) {
            return false;
        }

        final Span span = (Span) o;

        // Compares the same fields as hashCode() (transient fields such as pattern, window,
        // alwaysValid and lineHash are intentionally excluded, matching the previous
        // reflectionEquals behavior). Keep this list in sync with hashCode().
        return new EqualsBuilder()
                .append(characterStart, span.characterStart)
                .append(characterEnd, span.characterEnd)
                .append(confidence, span.confidence)
                .append(ignored, span.ignored)
                .append(applied, span.applied)
                .append(priority, span.priority)
                .append(lineNumber, span.lineNumber)
                .append(pageNumber, span.pageNumber)
                .append(paragraphNumber, span.paragraphNumber)
                .append(row, span.row)
                .append(column, span.column)
                .append(lowerLeftX, span.lowerLeftX)
                .append(lowerLeftY, span.lowerLeftY)
                .append(upperRightX, span.upperRightX)
                .append(upperRightY, span.upperRightY)
                .append(filterType, span.filterType)
                .append(context, span.context)
                .append(text, span.text)
                .append(replacement, span.replacement)
                .append(salt, span.salt)
                .append(classification, span.classification)
                .append(classDecision, span.classDecision)
                .append(pageAssignment, span.pageAssignment)
                .isEquals();

    }

    @Override
    public String toString() {

        return "characterStart: " + characterStart + "; "
                + " characterEnd: " + characterEnd + "; "
                + " filterType: " + filterType.getType() + "; "
                + " context: " + context + "; "
                + " confidence: " + confidence + "; "
                + " text: " + text + "; "
                + " replacement: " + replacement + "; "
                + " salt: " + salt + "; "
                + " ignored: " + ignored + "; "
                + " applied: " + applied + "; "
                + " classification: " + classification + "; "
                + " priority: " + priority + "; "
                + " line number: " + lineNumber + ";"
                + " page number: " + pageNumber + ";"
                + " line hash: " + lineHash;

    }

    public int length() {
        return characterEnd - characterStart;
    }

    public int getCharacterStart() {
        return characterStart;
    }

    public void setCharacterStart(int characterStart) {
        this.characterStart = characterStart;
    }

    public int getCharacterEnd() {
        return characterEnd;
    }

    public void setCharacterEnd(int characterEnd) {
        this.characterEnd = characterEnd;
    }

    public FilterType getFilterType() {
        return filterType;
    }

    public void setFilterType(FilterType filterType) {
        this.filterType = filterType;
    }

    public String getContext() {
        return context;
    }

    public void setContext(String context) {
        this.context = context;
    }

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getReplacement() {
        return replacement;
    }

    public void setReplacement(String replacement) {
        this.replacement = replacement;
    }

    public boolean isIgnored() {
        return ignored;
    }

    public void setIgnored(boolean ignored) {
        this.ignored = ignored;
    }

    public boolean isApplied() {
        return applied;
    }

    public void setApplied(boolean applied) {
        this.applied = applied;
    }

    public String getPattern() {
        return pattern;
    }

    public void setPattern(String pattern) {
        this.pattern = pattern;
    }

    public String[] getWindow() {
        return window;
    }

    public void setWindow(String[] window) {
        this.window = window;
    }

    public String getClassification() {
        return classification;
    }

    public void setClassification(String classification) {
        this.classification = classification;
    }

    public String getSalt() {
        return salt;
    }

    public void setSalt(String salt) {
        this.salt = salt;
    }

    public boolean isAlwaysValid() {
        return alwaysValid;
    }

    /**
     * The filter types this span gives way to where a span of one of them covers it whole.
     * @return The filter types, empty when it gives way to none.
     */
    public Set<FilterType> getYieldsTo() {
        return yieldsTo;
    }

    /**
     * Sets the filter types this span gives way to: when overlaps are resolved, it is dropped where a span of
     * one of these types that changes the text covers it whole. A span of one of these types inside it does not
     * outrank it, so no part of it is left in the text.
     * @param yieldsTo The filter types.
     */
    public void setYieldsTo(final Set<FilterType> yieldsTo) {
        this.yieldsTo = yieldsTo == null ? Collections.emptySet() : Set.copyOf(yieldsTo);
    }

    /**
     * Sets how far into this span its value starts, when it has a keyword before the value, as {@code ext. 1234} does.
     * This span then gives way to a span of a type in {@link #getYieldsTo()} that covers only the value.
     * @param valueOffset The number of characters before the value, or 0 when the whole span is the value.
     */
    public void setValueOffset(final int valueOffset) {
        this.valueOffset = valueOffset;
    }

    /**
     * The filter types that give way to this span where it covers a span of one of them whole.
     * @return The filter types, empty when none does.
     */
    public Set<FilterType> getOutranks() {
        return outranks;
    }

    /**
     * Sets the filter types that give way to this span: when overlaps are resolved, a span of one of these types is
     * dropped where this span covers it whole and changes the text, unless this span gives way to another itself.
     * @param outranks The filter types.
     */
    public void setOutranks(final Set<FilterType> outranks) {
        this.outranks = outranks == null ? Collections.emptySet() : Set.copyOf(outranks);
    }

    /**
     * The cue word the span's value was found after.
     * @return The cue word, or null if the value was not found by a cue word.
     */
    public Cue getCue() {
        return cue;
    }

    /**
     * Sets the cue word the span's value was found after. When overlaps are resolved, a span of another
     * filter type found after a nearer cue word takes priority over this one.
     * @param cue The cue word, or null if the value was not found by a cue word.
     */
    public void setCue(final Cue cue) {
        this.cue = cue;
    }

    /**
     * Sets what found the span's cue word, for filters that share a filter type. When overlaps are resolved, spans of
     * one type with different sources are compared by their cue words as spans of different types are.
     * @param cueSource The source, or null to use the span's filter type.
     */
    public void setCueSource(final Object cueSource) {
        this.cueSource = cueSource;
    }

    /**
     * How the value's class was decided.
     * @return The decision, or null unless the span's filter asks a decision model.
     */
    public ClassDecision getClassDecision() {
        return classDecision;
    }

    /**
     * Sets how the value's class was decided.
     * @param classDecision The decision.
     */
    public void setClassDecision(final ClassDecision classDecision) {
        this.classDecision = classDecision;
    }

    /**
     * Chooses a pending span's strategy from its text, and sets whether it applies and its color. A span already
     * marked as not applied stays so. Does nothing for a span that is not pending or has no {@link Replacer}.
     * @throws Exception Thrown if a condition cannot be evaluated.
     */
    public void select() throws Exception {

        if (!pending || replacer == null) {
            return;
        }

        // A span its filter marked as not applied after finding it, such as a zip code that does not exist,
        // stays that way.
        selection = replacer.select(text);
        applied = applied && selection.isApplied();
        color = selection.getColor();

    }

    /**
     * Makes a pending span's replacement from its current text, with the strategy {@link #select()} chose, and
     * marks it no longer pending. A span that is not applied, or is ignored, is not replaced: its replacement is
     * its text, and nothing is computed for it, so nothing is stored for it in a context. Does nothing for a span
     * that is not pending.
     * @throws IllegalStateException Thrown for a pending span that is applied and not ignored but has no
     *         {@link Replacer}, which would otherwise be left unreplaced.
     * @throws Exception Thrown if the replacement cannot be made.
     */
    public void replace() throws Exception {

        if (!pending) {
            return;
        }

        // Without a replacer a span that should be replaced would be left as it is, so it is refused instead.
        if (replacer == null && applied && !ignored) {
            throw new IllegalStateException("A pending " + filterType + " span has no Replacer, so it cannot be replaced.");
        }

        if (replacer != null && selection == null) {
            select();
        }

        if (replacer != null && applied && !ignored) {
            final Replacement made = replacer.replace(selection, text);
            replacement = made.getReplacement();
            salt = made.getSalt();
            strategy = made.getStrategy();
            if (made.getColor() != null) {
                color = made.getColor();
            }
        } else {
            replacement = text;
            strategy = null;
        }

        pending = false;

    }

    /**
     * @return Whether the span was detected without a strategy chosen or a replacement made.
     */
    public boolean isPending() {
        return pending;
    }

    /**
     * Marks the span as detected without a strategy chosen or a replacement made.
     * @param pending Whether the span is pending.
     */
    public void setPending(final boolean pending) {
        this.pending = pending;
    }

    /**
     * @return Whether the span is removed when no strategy applies or its replacement equals its text ignoring case.
     */
    public boolean isKeptOnlyWhenChanged() {
        return keptOnlyWhenChanged;
    }

    /**
     * Sets whether the span is removed when no strategy applies or its replacement equals its text ignoring case.
     * @param keptOnlyWhenChanged Whether the span is kept only when it changes the text.
     */
    public void setKeptOnlyWhenChanged(final boolean keptOnlyWhenChanged) {
        this.keptOnlyWhenChanged = keptOnlyWhenChanged;
    }

    public void setReplacer(final Replacer replacer) {
        this.replacer = replacer;
    }

    /**
     * @return What the span's filter matched, when resolving overlapping spans trimmed the span to less
     * than that; otherwise <code>null</code>.
     */
    public String getMatchedText() {
        return matchedText;
    }

    public void setMatchedText(final String matchedText) {
        this.matchedText = matchedText;
    }

    public void setAlwaysValid(boolean alwaysValid) {
        this.alwaysValid = alwaysValid;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    /**
     * @return The strategy that made the replacement, such as {@code CRYPTO_REPLACE}, or {@code null} when it is
     *         not known. See {@link Replacement#getStrategy()}.
     */
    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public int getPriority() {
        return priority;
    }

    public void setLineNumber(int lineNumber) {
        this.lineNumber = lineNumber;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(int pageNumber) {
        this.pageNumber = pageNumber;
    }

    /** The label of the PDF page assignment whose policy found this span, or null when none was used. */
    public String getPageAssignment() {
        return pageAssignment;
    }

    public void setPageAssignment(String pageAssignment) {
        this.pageAssignment = pageAssignment;
    }

    public String getLineHash() {
        return lineHash;
    }

    public void setLineHash(String lineHash) {
        this.lineHash = lineHash;
    }

    public float getLowerLeftX() {
        return lowerLeftX;
    }

    public void setLowerLeftX(float lowerLeftX) {
        this.lowerLeftX = lowerLeftX;
    }

    public float getLowerLeftY() {
        return lowerLeftY;
    }

    public void setLowerLeftY(float lowerLeftY) {
        this.lowerLeftY = lowerLeftY;
    }

    public float getUpperRightX() {
        return upperRightX;
    }

    public void setUpperRightX(float upperRightX) {
        this.upperRightX = upperRightX;
    }

    public float getUpperRightY() {
        return upperRightY;
    }

    public void setUpperRightY(float upperRightY) {
        this.upperRightY = upperRightY;
    }

    public int getParagraphNumber() {
        return paragraphNumber;
    }

    public void setParagraphNumber(int paragraphNumber) {
        this.paragraphNumber = paragraphNumber;
    }

    /**
     * For a CSV document, the row of the field the span is in, counting from 1.
     * @return The row, or <code>null</code> when the span is not in a CSV document.
     */
    public Integer getRow() {
        return row;
    }

    public void setRow(Integer row) {
        this.row = row;
    }

    /**
     * For a CSV document, the column of the field the span is in, counting from 1.
     * @return The column, or <code>null</code> when the span is not in a CSV document.
     */
    public Integer getColumn() {
        return column;
    }

    public void setColumn(Integer column) {
        this.column = column;
    }

}
