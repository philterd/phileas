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

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

class DocumentUnitTest {

    @Test
    void aValueFoundAgainIsListedOnce() {

        final DocumentUnit unit = new DocumentUnit();
        unit.add("SSN 123-45-6789.", List.of(span("SSN 123-45-6789.", "123-45-6789", FilterType.SSN, null)), true);
        unit.add("SSN 123-45-6789. Next", List.of(span("SSN 123-45-6789. Next", "123-45-6789", FilterType.SSN, null)), true);

        Assertions.assertEquals(2, unit.spans().size());
        Assertions.assertEquals(List.of("123-45-6789"), texts(unit.distinctSpans()));

    }

    @Test
    void theSameTextOfAnotherTypeOrClassificationIsKept() {

        final DocumentUnit unit = new DocumentUnit();
        unit.add("ID 123456789 and 123456789 again", List.of(
                span("ID 123456789 and 123456789 again", "123456789", FilterType.SSN, null),
                span("ID 123456789 and 123456789 again", "123456789", FilterType.IDENTIFIER, "mrn"),
                span("ID 123456789 and 123456789 again", "123456789", FilterType.IDENTIFIER, "account")), false);

        Assertions.assertEquals(3, unit.distinctSpans().size());

    }

    @Test
    void aValueCutAtEitherEdgeOfACutPartIsAFragment() {

        final DocumentUnit unit = new DocumentUnit();
        // A line ending in the start of a name, the next line starting with its end, and the two lines together.
        unit.add("The applicant was Jane", List.of(span("The applicant was Jane", "Jane", FilterType.PERSON, null)), true);
        unit.add("Example, of this town.", List.of(span("Example, of this town.", "Example", FilterType.PERSON, null)), true);
        unit.add("The applicant was Jane\nExample, of this town.",
                List.of(span("The applicant was Jane\nExample, of this town.", "Jane\nExample", FilterType.PERSON, null)), true);

        Assertions.assertEquals(List.of("Jane\nExample"), texts(unit.distinctSpans()));

    }

    @Test
    void aShorterValueAwayFromTheEdgeOrInAPartNotCutIsKept() {

        final DocumentUnit unit = new DocumentUnit();
        // Inside a cut part, but not at its edge.
        unit.add("Dear Jane, from Jane Example today.", List.of(
                span("Dear Jane, from Jane Example today.", "Jane", FilterType.PERSON, null),
                span("Dear Jane, from Jane Example today.", "Jane Example", FilterType.PERSON, null)), true);
        // At the edges of cells, which are not cut.
        unit.add("Ada", List.of(span("Ada", "Ada", FilterType.PERSON, null)), false);
        unit.add("Ada Lovelace", List.of(span("Ada Lovelace", "Ada Lovelace", FilterType.PERSON, null)), false);

        Assertions.assertEquals(List.of("Jane", "Jane Example", "Ada", "Ada Lovelace"), texts(unit.distinctSpans()));

    }

    // A span over the first occurrence of the value in the part's text.
    private static Span span(final String partText, final String value, final FilterType type, final String classification) {
        final int start = partText.indexOf(value);
        final Span span = Span.make(start, start + value.length(), type, "context", 1.0, value, value, "", false, true,
                new String[0], 0);
        span.setClassification(classification);
        return span;
    }

    private static List<String> texts(final List<Span> spans) {
        return spans.stream().map(Span::getText).toList();
    }

}
