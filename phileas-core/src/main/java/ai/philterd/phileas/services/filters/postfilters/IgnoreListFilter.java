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
package ai.philterd.phileas.services.filters.postfilters;

import ai.philterd.phileas.model.filtering.Span;

import java.util.ArrayList;
import java.util.List;

/**
 * A {@link PostFilter} that removes the spans on one of the policy's top-level ignore lists.
 */
public abstract class IgnoreListFilter extends PostFilter {

    /**
     * Marks the spans on any of the policy's top-level ignore lists as ignored. Called before overlaps are resolved,
     * so that such a span does not hide a span of another filter.
     * @param text The input text.
     * @param spans The {@link Span spans}, which are modified.
     * @param postFilters The policy's post-filters. Those that are not ignore lists are not used.
     */
    public static void markIgnored(final String text, final List<Span> spans, final List<PostFilter> postFilters) {

        final List<IgnoreListFilter> ignoreLists = new ArrayList<>();
        for(final PostFilter postFilter : postFilters) {
            if(postFilter instanceof IgnoreListFilter ignoreList && !ignoreList.skipped()) {
                ignoreLists.add(ignoreList);
            }
        }

        if(ignoreLists.isEmpty()) {
            return;
        }

        for(final Span span : spans) {
            final boolean ignored = ignoreLists.stream().anyMatch(list -> list.process(text, span).isPostFiltered());
            span.setIgnoredByPolicy(ignored);
            if(ignored) {
                span.setIgnored(true);
            }
        }

    }

    /**
     * Removes the ignored spans. A span {@link #markIgnored} compared with the lists is not compared again, unless it
     * was trimmed since.
     */
    @Override
    public List<Span> filter(final String text, final List<Span> spans) {

        spans.removeIf(span -> span.getIgnoredByPolicy() != null
                ? span.getIgnoredByPolicy() : process(text, span).isPostFiltered());

        return spans;

    }

}
