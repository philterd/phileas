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

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNull;
import org.apache.pdfbox.pdmodel.PDDocument;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cuts the pages copied from one document to another loose from the first. PDFBox saves every object a page reaches,
 * and an annotation can reach the page it is on, the page a link goes to, and, through its form field, every other
 * field. Without this, a copied page can bring a redacted page into the output with its text.
 */
final class PdfCopiedPages {

    private final Map<COSBase, COSDictionary> outputPages = new IdentityHashMap<>();
    private final Set<COSBase> copiedAnnotations = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<COSBase> otherAnnotations = Collections.newSetFromMap(new IdentityHashMap<>());

    private PdfCopiedPages() {
    }

    /**
     * Makes each reference to a page of the source one to the same page of the output, and removes each reference to
     * the source's page tree, its form fields, and the annotations of pages that were not copied.
     * @param source The document the pages were copied from.
     * @param output The document they were copied to, with a page for each of the source's.
     * @param copied The pages that were copied, counting from 0.
     */
    static void detach(final PDDocument source, final PDDocument output, final Set<Integer> copied) {

        if (copied.isEmpty()) {
            return;
        }

        final PdfCopiedPages pages = new PdfCopiedPages();
        final List<COSDictionary> roots = new ArrayList<>();

        for (int i = 0; i < source.getNumberOfPages(); i++) {
            final COSDictionary page = source.getPage(i).getCOSObject();
            pages.outputPages.put(page, output.getPage(i).getCOSObject());
            if (page.getDictionaryObject(COSName.ANNOTS) instanceof COSArray annotations) {
                for (int j = 0; j < annotations.size(); j++) {
                    (copied.contains(i) ? pages.copiedAnnotations : pages.otherAnnotations).add(annotations.getObject(j));
                }
            }
            if (copied.contains(i)) {
                roots.add(output.getPage(i).getCOSObject());
            }
        }

        pages.walk(roots);

    }

    private void walk(final List<COSDictionary> roots) {

        final Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        // An output page leads to the output's own page tree, so its parent is not followed.
        final Set<COSBase> outputs = Collections.newSetFromMap(new IdentityHashMap<>());
        outputs.addAll(outputPages.values());
        visited.addAll(outputs);
        final Deque<COSBase> pending = new ArrayDeque<>(roots);

        while (!pending.isEmpty()) {
            final COSBase base = pending.pop();
            if (base instanceof COSDictionary dictionary) {
                final boolean root = outputs.contains(dictionary);
                if (COSName.WIDGET.equals(dictionary.getCOSName(COSName.SUBTYPE))) {
                    dictionary.removeItem(COSName.PARENT);
                }
                for (final COSName key : new ArrayList<>(dictionary.keySet())) {
                    if (root && COSName.PARENT.equals(key)) {
                        continue;
                    }
                    final COSBase value = dictionary.getDictionaryObject(key);
                    if (outputPages.containsKey(value)) {
                        dictionary.setItem(key, outputPages.get(value));
                    } else if (isCut(value)) {
                        dictionary.removeItem(key);
                    } else if (value != null && visited.add(value)) {
                        pending.push(value);
                    }
                }
            } else if (base instanceof COSArray array) {
                for (int i = 0; i < array.size(); i++) {
                    final COSBase value = array.getObject(i);
                    if (outputPages.containsKey(value)) {
                        array.set(i, outputPages.get(value));
                    } else if (isCut(value)) {
                        array.set(i, COSNull.NULL);
                    } else if (value != null && visited.add(value)) {
                        pending.push(value);
                    }
                }
            }
        }

    }

    private boolean isCut(final COSBase value) {

        if (!(value instanceof COSDictionary dictionary) || copiedAnnotations.contains(value)) {
            return false;
        }

        final COSName type = dictionary.getCOSName(COSName.TYPE);
        final boolean field = dictionary.containsKey(COSName.T)
                && (dictionary.containsKey(COSName.FT) || dictionary.containsKey(COSName.KIDS));

        return field || otherAnnotations.contains(value) || COSName.PAGE.equals(type) || COSName.PAGES.equals(type)
                || COSName.CATALOG.equals(type);

    }

}
