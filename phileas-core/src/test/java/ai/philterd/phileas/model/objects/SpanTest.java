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
package ai.philterd.phileas.model.objects;

import ai.philterd.phileas.model.filtering.Cue;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import nl.jqno.equalsverifier.EqualsVerifier;
import nl.jqno.equalsverifier.Warning;
import java.nio.file.Files;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

public class SpanTest {

    private static final Logger LOGGER = LogManager.getLogger(SpanTest.class);

    @Test
    public void equalsContract() {
        EqualsVerifier.forClass(Span.class).suppress(Warning.NONFINAL_FIELDS).verify();
    }

    @Test
    public void cloneTest() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0,  "test", "***", "salt", false, true, new String[0], 0);
        Span span2 = span1.copy();

        Assertions.assertEquals(span1, span2);

    }

    @Test
    public void shiftSpansTest1() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        Span span2 = Span.make(8, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 2);
        Span span3 = Span.make(14, 20, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 5);

        final List<Span> spans = Arrays.asList(span1, span2, span3);
        final List<Span> shiftedSpans = Span.shiftSpans(4, span1, spans);

        Assertions.assertEquals(2, shiftedSpans.size());
        Assertions.assertEquals(12, shiftedSpans.get(0).getCharacterStart());
        Assertions.assertEquals(16, shiftedSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(18, shiftedSpans.get(1).getCharacterStart());
        Assertions.assertEquals(24, shiftedSpans.get(1).getCharacterEnd());

    }

    @Test
    public void copyAndShiftKeepTheClassification() {

        final Span span = Span.make(1, 6, FilterType.CUSTOM_DICTIONARY, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0);
        span.setClassification("codename");

        Assertions.assertEquals("codename", span.copy().getClassification());
        Assertions.assertEquals("codename", Span.shiftSpans(4, List.of(span)).get(0).getClassification());
        Assertions.assertEquals("codename", Span.shiftSpans(4, null, List.of(span)).get(0).getClassification());

    }

    @Test
    public void shiftSpansTest2() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        final List<Span> spans = List.of(span1);
        final List<Span> shiftedSpans = Span.shiftSpans(4, span1, spans);

        Assertions.assertEquals(0, shiftedSpans.size());

    }

    @Test
    public void doesIndexStartSpanTest1() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        Span span2 = Span.make(8, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        List<Span> spans = Arrays.asList(span1, span2);

        Span span = Span.doesIndexStartSpan(8, spans);

        Assertions.assertNotNull(span);
        Assertions.assertEquals(span2, span);

    }

    @Test
    public void doesIndexStartSpanTest2() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        Span span2 = Span.make(8, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        List<Span> spans = Arrays.asList(span1, span2);

        Span span = Span.doesIndexStartSpan(1, spans);

        Assertions.assertNotNull(span);
        Assertions.assertEquals(span1, span);

    }

    @Test
    public void doesIndexStartSpanTest3() {

        Span span1 = Span.make(1, 6, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        Span span2 = Span.make(8, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        List<Span> spans = Arrays.asList(span1, span2);

        Span span = Span.doesIndexStartSpan(4, spans);

        Assertions.assertNull(span);

    }

    @Test
    public void overlapping1() {

        List<Span> spans = new LinkedList<>();
        spans.add(Span.make(1, 5, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(2, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(12, nonOverlappingSpans.get(0).getCharacterEnd());

    }

    @Test
    public void overlapping2() {

        List<Span> spans = new LinkedList<>();
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 0.5, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(2, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(12, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(1.0, nonOverlappingSpans.get(0).getConfidence(), 0);

    }

    @Test
    public void overlapping3() {

        List<Span> spans = new LinkedList<>();
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 0.5, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(14, 20, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(2, nonOverlappingSpans.size());

    }

    @Test
    public void overlapping4() {

        List<Span> spans = new LinkedList<>();
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 0.5, "test", "***", "salt",  false, true, new String[0], 0));

        List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());

    }

    @Test
    public void overlapping5() {

        List<Span> spans = new LinkedList<>();
        spans.add(Span.make(7, 17, FilterType.AGE, "context", 0.5, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(0, 17, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(0, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(17, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(1.0, nonOverlappingSpans.get(0).getConfidence(), 0);

    }

    @Test
    public void overlapping6() {

        // Duplicate spans should be dropped in favor of the one that appears in the list first.

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 1));
        spans.add(Span.make(7, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 2));

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(7, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(17, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(FilterType.IDENTIFIER, nonOverlappingSpans.get(0).getFilterType());

    }

    @Test
    public void overlapping7() {

        // Duplicate spans should be dropped in favor of the one that appears in the list first.

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(10, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(13, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);
        //final List<Span> nonOverlappingSpans2 = Span.dropOverlappingSpans(nonOverlappingSpans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(7, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(17, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(FilterType.ZIP_CODE, nonOverlappingSpans.get(0).getFilterType());

    }

    @Test
    public void overlapping8() {

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(10, 38, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(20, 38, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(24, 38, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(29, 38, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(10, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(38, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(FilterType.SURNAME, nonOverlappingSpans.get(0).getFilterType());

    }

    @Test
    public void overlapping9() {

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(0, 6, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(0, 12, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(0, 18, FilterType.SURNAME, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(1, nonOverlappingSpans.size());
        Assertions.assertEquals(0, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(18, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(FilterType.SURNAME, nonOverlappingSpans.get(0).getFilterType());

    }

    @Test
    public void abuttingSpansAreNotOverlapping() {

        // The end of a span is exclusive, so two spans that abut share no character and are both
        // kept. They were compared as inclusive ranges, so the second was dropped as overlapping.

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(0, 11, FilterType.SSN, "context", 0.9, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(11, 22, FilterType.SSN, "context", 0.9, "test", "***", "salt", false, true, new String[0], 0));

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);

        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(2, nonOverlappingSpans.size());
        Assertions.assertEquals(0, nonOverlappingSpans.get(0).getCharacterStart());
        Assertions.assertEquals(11, nonOverlappingSpans.get(0).getCharacterEnd());
        Assertions.assertEquals(11, nonOverlappingSpans.get(1).getCharacterStart());
        Assertions.assertEquals(22, nonOverlappingSpans.get(1).getCharacterEnd());

    }

    /**
     * Exercises winner selection across several independent overlap groups in a single call: the
     * longest span wins, ties break to highest confidence then highest priority, and a disjoint
     * span is left untouched. The result is returned in ascending start order with no overlaps.
     */
    @Test
    public void dropOverlappingSpansSelectsCorrectWinnerAcrossMultipleGroups() {

        final List<Span> spans = new LinkedList<>();

        // Group A: longest span wins.
        spans.add(Span.make(2, 7, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(0, 10, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(5, 9, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));

        // Group B: same extent, highest confidence wins.
        spans.add(Span.make(20, 24, FilterType.AGE, "context", 0.5, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(20, 24, FilterType.AGE, "context", 0.9, "test", "***", "salt", false, true, new String[0], 0));

        // Group C: same extent and confidence, highest priority wins.
        spans.add(Span.make(30, 40, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 1));
        spans.add(Span.make(30, 40, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt", false, true, new String[0], 5));

        // Disjoint span: kept untouched.
        spans.add(Span.make(50, 55, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));

        final List<Span> result = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(4, result.size());

        // Ascending start order, correct winner per group.
        Assertions.assertEquals(0, result.get(0).getCharacterStart());
        Assertions.assertEquals(10, result.get(0).getCharacterEnd());

        Assertions.assertEquals(20, result.get(1).getCharacterStart());
        Assertions.assertEquals(0.9, result.get(1).getConfidence(), 0);

        Assertions.assertEquals(30, result.get(2).getCharacterStart());
        Assertions.assertEquals(FilterType.IDENTIFIER, result.get(2).getFilterType());

        Assertions.assertEquals(50, result.get(3).getCharacterStart());

        // No two returned spans overlap.
        for (int i = 0; i < result.size(); i++) {
            for (int j = i + 1; j < result.size(); j++) {
                final Span a = result.get(i);
                final Span b = result.get(j);
                final boolean overlap = a.getCharacterStart() <= b.getCharacterEnd()
                        && b.getCharacterStart() <= a.getCharacterEnd();
                Assertions.assertFalse(overlap, "result must not contain overlapping spans: " + a + " / " + b);
            }
        }

    }

    @Test
    public void dropOverlappingSpansDoesNotMutateTheInputList() {

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(1, 5, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(2, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(14, 20, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));

        final List<Span> snapshot = new LinkedList<>(spans);

        Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(snapshot, spans, "the input list must not be reordered or modified");

    }

    /**
     * Documents the deliberate behavior for a partial overlap (neither span contains the other):
     * the longer span is kept and the shorter is dropped (its non-overlapping tail is not retained).
     */
    @Test
    public void dropOverlappingSpansKeepsTheLongerSpanOnPartialOverlap() {

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(0, 8, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));
        spans.add(Span.make(5, 12, FilterType.AGE, "context", 1.0, "test", "***", "salt", false, true, new String[0], 0));

        final List<Span> result = Span.dropOverlappingSpans(spans);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(0, result.get(0).getCharacterStart());
        Assertions.assertEquals(8, result.get(0).getCharacterEnd());

    }

    private static Span span(final int start, final int end, final FilterType filterType, final String input) {
        return Span.make(start, end, filterType, "context", 0.8, input.substring(start, end), "***", "salt", false, true, new String[0], 0);
    }

    @Test
    public void resolveOverlappingSpansTrimsTheLaterSpanOfDifferentFilters() {

        final String input = "DOB 1/2/20 CAD stable.";
        final List<Span> spans = List.of(span(4, 10, FilterType.DATE, input), span(8, 14, FilterType.CURRENCY, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals("1/2/20", result.get(0).getText());
        Assertions.assertEquals(FilterType.DATE, result.get(0).getFilterType());
        Assertions.assertEquals("CAD", result.get(1).getText());
        Assertions.assertEquals(11, result.get(1).getCharacterStart());
        Assertions.assertEquals(14, result.get(1).getCharacterEnd());
        Assertions.assertEquals(FilterType.CURRENCY, result.get(1).getFilterType());

    }

    @Test
    public void resolveOverlappingSpansKeepsTheOverlapOfTheSameFilterAsDropped() {

        final String input = "Age: 69 years";
        final List<Span> spans = List.of(span(0, 7, FilterType.AGE, input), span(5, 13, FilterType.AGE, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals("69 years", result.get(0).getText());

    }

    @Test
    public void resolveOverlappingSpansDropsASpanInsideAnother() {

        final String input = "Zip 90210 USD paid";
        final List<Span> spans = List.of(span(4, 9, FilterType.ZIP_CODE, input), span(4, 13, FilterType.CURRENCY, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(FilterType.CURRENCY, result.get(0).getFilterType());

    }

    @Test
    public void resolveOverlappingSpansDropsARemainderWithNothingToRedact() {

        final String input = "1/2/20 -";
        final List<Span> spans = List.of(span(0, 6, FilterType.DATE, input), span(4, 8, FilterType.CURRENCY, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(FilterType.DATE, result.get(0).getFilterType());

    }

    @Test
    public void resolveOverlappingSpansLeavesTheInputAndItsSpansUnchanged() {

        final String input = "DOB 1/2/20 CAD stable.";
        final Span later = span(8, 14, FilterType.CURRENCY, input);
        final List<Span> spans = new LinkedList<>(List.of(span(4, 10, FilterType.DATE, input), later));

        Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(2, spans.size());
        Assertions.assertEquals(8, later.getCharacterStart());
        Assertions.assertEquals("20 CAD", later.getText());

    }

    private static Span ignored(final int start, final int end, final FilterType filterType, final String input) {
        return Span.make(start, end, filterType, "context", 0.8, input.substring(start, end), "***", "salt", true, true, new String[0], 0);
    }

    @Test
    public void resolveOverlappingSpansKeepsASpanInsideAnIgnoredSpanOfAnotherFilter() {

        final String input = "Zip 90210 USD paid";
        final List<Span> spans = List.of(ignored(4, 13, FilterType.CURRENCY, input), span(4, 9, FilterType.ZIP_CODE, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(FilterType.ZIP_CODE, result.get(0).getFilterType());

    }

    @Test
    public void resolveOverlappingSpansLetsAnIgnoredSpanHideASpanOfItsOwnFilter() {

        final String input = "New York City hall";
        final List<Span> spans = List.of(ignored(0, 13, FilterType.LOCATION_CITY, input), span(4, 8, FilterType.LOCATION_CITY, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(1, result.size());
        Assertions.assertTrue(result.get(0).isIgnored());

    }

    @Test
    public void resolveOverlappingSpansReportsASpanThatChangesNoTextWhenNothingOverlapsIt() {

        final String input = "Zip 90210 and USD 5";
        final List<Span> spans = List.of(ignored(4, 9, FilterType.ZIP_CODE, input), span(14, 19, FilterType.CURRENCY, input),
                span(14, 17, FilterType.CURRENCY, input));

        final List<Span> result = Span.resolveOverlappingSpans(spans, input);

        Assertions.assertEquals(2, result.size());
        Assertions.assertTrue(result.get(0).isIgnored());

    }

    @Test
    public void getIdenticalSpans1() {

        final Span span1 = Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        final List<Span> spans = new LinkedList<>();
        spans.add(span1);
        spans.add(Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(7, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(4, 19, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(22, 25, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> identicalSpans = Span.getIdenticalSpans(span1, spans);

        Assertions.assertEquals(1, identicalSpans.size());

    }

    @Test
    public void getIdenticalSpans2() {

        final Span span1 = Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        final List<Span> spans = new LinkedList<>();
        spans.add(span1);
        spans.add(Span.make(7, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(4, 19, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(22, 25, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(7, 17, FilterType.URL, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> identicalSpans = Span.getIdenticalSpans(span1, spans);

        Assertions.assertEquals(2, identicalSpans.size());

    }

    @Test
    public void getIdenticalSpans3() {

        final Span span1 = Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);

        final List<Span> spans = new LinkedList<>();
        spans.add(span1);
        spans.add(Span.make(7, 17, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(7, 17, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(4, 19, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(22, 25, FilterType.IDENTIFIER, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(7, 17, FilterType.URL, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));
        spans.add(Span.make(22, 25, FilterType.AGE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0));

        final List<Span> identicalSpans = Span.getIdenticalSpans(span1, spans);

        Assertions.assertEquals(2, identicalSpans.size());

    }

    @Test
    public void adjacent1() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(13, 17, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf test qwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertTrue(adjacent);

    }

    @Test
    public void adjacent2() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(12, 16, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf testqwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertTrue(adjacent);

    }

    @Test
    public void adjacent3() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(15, 16, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf test   qwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertTrue(adjacent);

    }

    @Test
    public void adjacent4() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(15, 16, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf test f  qwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertFalse(adjacent);

    }

    @Test
    public void adjacent5() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(15, 16, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf test .  qwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertFalse(adjacent);

    }

    @Test
    public void adjacent6() {

        final Span span1 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "test", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(15, 16, FilterType.ZIP_CODE, "context", 1.0, "qwer", "***", "salt",  false, true, new String[0], 0);
        final String text = "asdfbf test    qwer asdf";

        final boolean adjacent = Span.areSpansAdjacent(span2, span1, text);

        Assertions.assertFalse(adjacent);

    }

    @Test
    public void adjacent7() {

        final Span span1 = Span.make(0, 5, FilterType.ZIP_CODE, "context", 1.0, "Smith", "***", "salt",  false, true, new String[0], 0);
        final Span span2 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "John", "***", "salt",  false, true, new String[0], 0);
        final String text = "Smith, John D asdf";

        final boolean adjacent = Span.areSpansAdjacent(span1, span2, text);

        Assertions.assertTrue(adjacent);

    }

    @Test
    public void lapps1() throws IOException {

        final File file = new File("src/test/resources/lapps/lapps1.json");
        final String input = Files.readString(file.toPath(), Charset.defaultCharset());

        final List<Span> spans = Span.fromLappsJson(input);

        Assertions.assertEquals(2, spans.size());

    }

    @Test
    public void priority() {

        final Span span1 = Span.make(0, 5, FilterType.CREDIT_CARD, "context", 1.0, "Smith", "***", "salt",  false, true, new String[0], 1);
        final Span span2 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "John", "***", "salt",  false, true, new String[0], 3);
        final Span span3 = Span.make(7, 11, FilterType.AGE, "context", 1.0, "John", "***", "salt",  false, true, new String[0], 5);

        List<Span> spans = Arrays.asList(span1, span2, span3);

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);
        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(2, nonOverlappingSpans.size());

        for(final Span span : nonOverlappingSpans) {
            Assertions.assertTrue(span.getFilterType() == FilterType.CREDIT_CARD || span.getFilterType() == FilterType.AGE);
        }

    }

    @Test
    public void priorityWithEqualPriorities() {

        final Span span1 = Span.make(0, 5, FilterType.CREDIT_CARD, "context", 1.0, "Smith", "***", "salt",  false, true, new String[0], 5);
        final Span span2 = Span.make(7, 11, FilterType.ZIP_CODE, "context", 1.0, "John", "***", "salt",  false, true, new String[0], 7);
        final Span span3 = Span.make(7, 11, FilterType.AGE, "context", 1.0, "John", "***", "salt",  false, true, new String[0], 1);

        List<Span> spans = Arrays.asList(span1, span2, span3);

        final List<Span> nonOverlappingSpans = Span.dropOverlappingSpans(spans);
        showSpans(nonOverlappingSpans);

        Assertions.assertEquals(2, nonOverlappingSpans.size());

        for(final Span span : nonOverlappingSpans) {
            Assertions.assertTrue(span.getFilterType() == FilterType.CREDIT_CARD || span.getFilterType() == FilterType.ZIP_CODE);
        }

    }

    private void showSpans(List<Span> spans) {

        for(Span span : spans) {
            LOGGER.info(span.toString());
        }

    }


    @Test
    public void shiftingASpanShiftsItsCueWord() {

        final Span span = Span.make(50, 58, FilterType.DEVICE_IDENTIFIER, "context", 0.9, "SN998877", "***", "salt",
                false, true, new String[0], 0);
        span.setCue(new Cue(35, 45));

        Assertions.assertEquals(new Cue(985, 995), Span.shiftSpans(950, List.of(span)).get(0).getCue());
        Assertions.assertEquals(new Cue(985, 995), Span.shiftSpans(950, null, List.of(span)).get(0).getCue());

    }

    @Test
    public void cueWordsOfSpansFromDifferentPiecesAreCompared() {

        // The member ID was found in a piece at the start of the text, after a cue word at 970.
        final Span memberId = Span.make(1000, 1008, FilterType.HEALTH_PLAN_MEMBER_ID, "context", 0.9, "SN998877",
                "***", "salt", false, true, new String[0], 0);
        memberId.setCue(new Cue(970, 979));

        // The serial number was found in a piece starting at 950, after a cue word at 35 in that piece, so 985 in the text.
        final Span serial = Span.make(50, 58, FilterType.DEVICE_IDENTIFIER, "context", 0.9, "SN998877", "***", "salt",
                false, true, new String[0], 0);
        serial.setCue(new Cue(35, 45));

        final List<Span> spans = new LinkedList<>(List.of(memberId));
        spans.addAll(Span.shiftSpans(950, List.of(serial)));

        final List<Span> kept = Span.dropYieldingSpans(spans);

        Assertions.assertEquals(1, kept.size());
        Assertions.assertEquals(FilterType.DEVICE_IDENTIFIER, kept.get(0).getFilterType());

    }

    @Test
    public void aSpanOutranksASpanItCoversWhole() {

        final Span account = Span.make(8, 17, FilterType.FINANCIAL_ACCOUNT, "context", 0.9, "884122107", "***", "salt",
                false, true, new String[0], 0);
        account.setOutranks(Set.of(FilterType.SSN));
        account.setYieldsTo(Set.of(FilterType.BANK_ROUTING_NUMBER));

        final Span ssn = Span.make(8, 17, FilterType.SSN, "context", 0.95, "884122107", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(List.of(account), Span.dropYieldingSpans(List.of(ssn, account)));
        Assertions.assertEquals(Set.of(FilterType.SSN), account.copy().getOutranks());

        // Not one that extends past it, nor one of another type.
        final Span longer = Span.make(4, 17, FilterType.SSN, "context", 0.95, "SSN 884122107", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(2, Span.dropYieldingSpans(List.of(longer, account)).size());
        final Span npi = Span.make(8, 17, FilterType.NPI, "context", 0.95, "884122107", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(2, Span.dropYieldingSpans(List.of(npi, account)).size());

        // A span that gives way to another outranks nothing.
        final Span routing = Span.make(8, 17, FilterType.BANK_ROUTING_NUMBER, "context", 0.95, "884122107", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(List.of(ssn, routing), Span.dropYieldingSpans(List.of(ssn, account, routing)));

        // Nor does one that changes no text.
        final Span ignored = account.copy();
        ignored.setIgnored(true);
        Assertions.assertEquals(2, Span.dropYieldingSpans(List.of(ssn, ignored)).size());

    }

    @Test
    public void aSpanYieldsOnlyToASpanThatCoversItWhole() {

        final Span memberId = Span.make(10, 19, FilterType.HEALTH_PLAN_MEMBER_ID, "context", 0.9, "XJ4417203", "***",
                "salt", false, true, new String[0], 0);
        memberId.setYieldsTo(Set.of(FilterType.PHONE_NUMBER));

        // A phone number inside the member ID does not outrank it.
        final Span inside = Span.make(12, 19, FilterType.PHONE_NUMBER, "context", 0.6, "4417203", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(2, Span.dropYieldingSpans(List.of(memberId, inside)).size());

        // A phone number covering the same text does.
        final Span same = Span.make(10, 19, FilterType.PHONE_NUMBER, "context", 0.6, "XJ4417203", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(List.of(same), Span.dropYieldingSpans(List.of(memberId, same)));

        // So does one that extends past it.
        final Span longer = Span.make(7, 21, FilterType.PHONE_NUMBER, "context", 0.6, "ID XJ4417203 x", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(List.of(longer), Span.dropYieldingSpans(List.of(memberId, longer)));

        // One that only overlaps its end does not.
        final Span partly = Span.make(15, 25, FilterType.PHONE_NUMBER, "context", 0.6, "7203 55512", "***", "salt",
                false, true, new String[0], 0);
        Assertions.assertEquals(2, Span.dropYieldingSpans(List.of(memberId, partly)).size());

    }

    @Test
    public void aValueFoundByACueWordIsRedactedWholeAroundAValidatedSpan() {

        // A validated span inside the value, even at a higher confidence, does not leave part of the value.
        final String input = "MRN XJ123456789 on file.";
        final Span mrn = Span.make(4, 15, FilterType.MEDICAL_RECORD_NUMBER, "context", 0.9, "XJ123456789", "***",
                "salt", false, true, new String[0], 0);
        mrn.setYieldsTo(Set.of(FilterType.SSN));
        final Span ssn = Span.make(6, 15, FilterType.SSN, "context", 1.0, "123456789", "***", "salt",
                false, true, new String[0], 0);

        final List<Span> resolved = Span.resolveOverlappingSpans(List.of(mrn, ssn), input);
        Assertions.assertEquals(1, resolved.size());
        Assertions.assertEquals(FilterType.MEDICAL_RECORD_NUMBER, resolved.get(0).getFilterType());
        Assertions.assertEquals("XJ123456789", resolved.get(0).getText());

        // A validated span over the value's end is kept for the text after the value (from 11, past the space),
        // and the value is kept whole.
        final String input2 = "MRN XJ4817 2055512 ok";
        final Span mrn2 = Span.make(4, 10, FilterType.MEDICAL_RECORD_NUMBER, "context", 0.9, "XJ4817", "***",
                "salt", false, true, new String[0], 0);
        mrn2.setYieldsTo(Set.of(FilterType.PHONE_NUMBER));
        final Span phone = Span.make(6, 18, FilterType.PHONE_NUMBER, "context", 0.6, "4817 2055512", "***", "salt",
                false, true, new String[0], 0);

        final List<Span> resolved2 = Span.resolveOverlappingSpans(List.of(mrn2, phone), input2);
        Assertions.assertEquals(2, resolved2.size());
        Assertions.assertEquals("XJ4817", resolved2.get(0).getText());
        Assertions.assertEquals(FilterType.PHONE_NUMBER, resolved2.get(1).getFilterType());
        Assertions.assertEquals(11, resolved2.get(1).getCharacterStart());
        Assertions.assertEquals(18, resolved2.get(1).getCharacterEnd());

    }

}
