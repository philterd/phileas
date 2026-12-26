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
package ai.philterd.phileas.services.ooxml;
import ai.philterd.phileas.model.filtering.RedactionWarning;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A redacted document, the redactions made in it, and warnings about the policy, such as a column rule whose
 * header matches no column.
 */
public record OoxmlRedactionResult(byte[] document, List<OfficeRedactionSpan> spans, List<RedactionWarning> warnings) {

    public OoxmlRedactionResult(final byte[] document, final List<OfficeRedactionSpan> spans) {
        this(document, spans, List.of());
    }

    // A record compares an array by reference; these compare the document's bytes.
    @Override
    public boolean equals(final Object o) {
        return this == o || o instanceof OoxmlRedactionResult other
                && Arrays.equals(document, other.document)
                && Objects.equals(spans, other.spans)
                && Objects.equals(warnings, other.warnings);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(spans, warnings) + Arrays.hashCode(document);
    }

    @Override
    public String toString() {
        return "OoxmlRedactionResult[document=" + (document == null ? "null" : document.length + " bytes")
                + ", spans=" + spans
                + ", warnings=" + warnings
                + "]";
    }

}
