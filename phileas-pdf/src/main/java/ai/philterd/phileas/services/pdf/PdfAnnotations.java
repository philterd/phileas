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
package ai.philterd.phileas.services.pdf;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the text of a PDF's annotations and form fields, which is not in its pages' content. A form field is shown on
 * a page by an annotation of its own, a widget.
 */
public final class PdfAnnotations {

    private static final COSName RICH_CONTENTS = COSName.getPDFName("RC");
    private static final COSName RICH_VALUE = COSName.getPDFName("RV");
    private static final COSName SUBJECT = COSName.getPDFName("Subj");
    private static final Pattern TAG = Pattern.compile("<[^<>]*>");

    /**
     * Text stored in an annotation or a form field.
     * @param pageNumber The page, counting from 0, or -1 for a form field that is on no page.
     * @param text The text.
     * @param rectangle Where the annotation is drawn on the page, or {@code null} when it is not drawn.
     */
    public record StoredText(int pageNumber, String text, PDRectangle rectangle) {

        // As PdfLine.lineHash, not used for cryptographic purposes. It ties a span to the text it was found in.
        @SuppressWarnings("squid:S4790")
        String hash() {
            return DigestUtils.md5Hex("annotation\n" + pageNumber + "\n" + text);
        }

        /** The value for {@code Span.setLineHash}, by which the redactor finds the annotation. */
        public String getLineHash() {
            return hash();
        }

    }

    private PdfAnnotations() {
    }

    /**
     * Gives a page with annotations and no content an empty content stream, since PDFBox does not read the text of a
     * page without one.
     */
    static void prepare(final PDDocument document) throws IOException {
        for (final PDPage page : document.getPages()) {
            if (!page.hasContents() && !page.getAnnotations().isEmpty()) {
                final PDStream empty = new PDStream(document);
                empty.createOutputStream().close();
                page.setContents(empty);
            }
        }
    }

    /** Reads what the page's annotations draw, as the engine reads the page's content. */
    static void show(final PDFStreamEngine engine, final PDDocument document, final PDPage page) throws IOException {
        for (final PDAnnotation annotation : page.getAnnotations()) {
            if (annotation.isHidden()) {
                continue;
            }
            // PDFBox draws a default appearance for an annotation that has none, so its text is read too.
            if (annotation.getAppearance() == null) {
                annotation.constructAppearances(document);
            }
            engine.showAnnotation(annotation);
        }
    }

    /**
     * The text stored in the document's annotations and form fields, whether or not it is drawn: a field's value, and
     * an annotation's contents, subject, and author. An annotation can draw other text than it stores, or none.
     */
    static List<StoredText> read(final PDDocument document) throws IOException {

        final List<StoredText> texts = new ArrayList<>();
        final Set<COSDictionary> onPages = Collections.newSetFromMap(new IdentityHashMap<>());

        for (int pageNumber = 0; pageNumber < document.getNumberOfPages(); pageNumber++) {
            for (final PDAnnotation annotation : document.getPage(pageNumber).getAnnotations()) {
                final COSDictionary dictionary = annotation.getCOSObject();
                final Set<String> values = new LinkedHashSet<>();
                if (COSName.WIDGET.equals(dictionary.getCOSName(COSName.SUBTYPE))) {
                    addText(values, inherited(dictionary, COSName.V, onPages), false);
                    addText(values, inherited(dictionary, RICH_VALUE, onPages), true);
                }
                addText(values, dictionary.getDictionaryObject(COSName.CONTENTS), false);
                addText(values, dictionary.getDictionaryObject(RICH_CONTENTS), true);
                addText(values, dictionary.getDictionaryObject(SUBJECT), false);
                if (!COSName.WIDGET.equals(dictionary.getCOSName(COSName.SUBTYPE))) {
                    // An annotation's author. In a widget, the same key holds the field's name.
                    addText(values, dictionary.getDictionaryObject(COSName.T), false);
                }
                final PDRectangle rectangle = annotation.isHidden() ? null : annotation.getRectangle();
                for (final String value : values) {
                    texts.add(new StoredText(pageNumber, value, rectangle));
                }
            }
        }

        final COSBase form = document.getDocumentCatalog().getCOSObject().getDictionaryObject(COSName.ACRO_FORM);
        if (form instanceof COSDictionary dictionary) {
            final Set<String> values = new LinkedHashSet<>();
            readFieldsOnNoPage(dictionary.getDictionaryObject(COSName.FIELDS), onPages, values);
            for (final String value : values) {
                texts.add(new StoredText(-1, value, null));
            }
        }

        return texts;

    }

    // A widget's own entry or that of the nearest field above it, noting each as having a widget on a page.
    private static COSBase inherited(final COSDictionary widget, final COSName key, final Set<COSDictionary> onPages) {
        final Set<COSDictionary> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        COSDictionary dictionary = widget;
        while (dictionary != null && seen.add(dictionary)) {
            onPages.add(dictionary);
            final COSBase value = dictionary.getDictionaryObject(key);
            if (value != null) {
                return value;
            }
            dictionary = dictionary.getDictionaryObject(COSName.PARENT) instanceof COSDictionary parent ? parent : null;
        }
        return null;
    }

    private static void readFieldsOnNoPage(final COSBase fields, final Set<COSDictionary> onPages,
                                           final Set<String> values) {

        final Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<COSBase> pending = new ArrayList<>();
        pending.add(fields);
        while (!pending.isEmpty()) {
            final COSBase base = pending.remove(pending.size() - 1);
            if (base == null || !seen.add(base)) {
                continue;
            }
            if (base instanceof COSArray array) {
                for (int i = 0; i < array.size(); i++) {
                    pending.add(array.getObject(i));
                }
            } else if (base instanceof COSDictionary field) {
                if (!onPages.contains(field)) {
                    addText(values, field.getDictionaryObject(COSName.V), false);
                    addText(values, field.getDictionaryObject(RICH_VALUE), true);
                }
                pending.add(field.getDictionaryObject(COSName.KIDS));
            }
        }

    }

    // Text is a string, a stream, or, for a list with several choices, an array of strings.
    private static void addText(final Collection<String> values, final COSBase value, final boolean rich) {

        String text = null;
        if (value instanceof COSString string) {
            text = string.getString();
        } else if (value instanceof COSStream stream) {
            text = stream.toTextString();
        } else if (value instanceof COSArray array) {
            for (int i = 0; i < array.size(); i++) {
                addText(values, array.getObject(i) instanceof COSString string ? string : null, rich);
            }
        }

        if (text != null) {
            if (rich) {
                text = TAG.matcher(text).replaceAll(" ").replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").strip();
            }
            text = text.replace("\r\n", "\n").replace('\r', '\n');
            if (!text.isBlank()) {
                values.add(text);
            }
        }

    }

}
