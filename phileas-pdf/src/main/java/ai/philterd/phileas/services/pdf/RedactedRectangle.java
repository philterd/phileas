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
package ai.philterd.phileas.services.pdf;

import ai.philterd.phileas.model.filtering.Span;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

public class RedactedRectangle {

    private final PDRectangle pdRectangle;
    private final Span span;
    private final int direction;

    public RedactedRectangle(final PDRectangle pdRectangle, final Span span) {
        this(pdRectangle, span, 0);
    }

    /**
     * @param direction The direction the text runs in, as PDFBox gives it: 0, or 90, 180, or 270 degrees
     *                  counterclockwise for text turned by its text matrix.
     */
    public RedactedRectangle(final PDRectangle pdRectangle, final Span span, final int direction) {

        this.pdRectangle = pdRectangle;
        this.span = span;
        this.direction = direction;

    }

    public Span getSpan() {
        return span;
    }

    public int getDirection() {
        return direction;
    }

    public PDRectangle getPdRectangle() {
        return pdRectangle;
    }

}

