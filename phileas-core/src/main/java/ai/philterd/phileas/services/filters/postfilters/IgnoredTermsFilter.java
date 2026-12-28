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

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.model.filtering.PostFiltered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Ignored;
import ai.philterd.phileas.utils.BloomFilter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import ai.philterd.phileas.services.PolicyFiles;
import java.nio.file.NoSuchFileException;
import java.util.List;

/**
 * Implementation of {@link PostFilter} that removes identified
 * tokens found in an ignore list.
 */
public class IgnoredTermsFilter extends IgnoreListFilter {

    private static final Logger LOGGER = LogManager.getLogger(IgnoredTermsFilter.class);

    private final BloomFilter<String> bloomFilter;
    private final Set<String> ignoredTerms = new HashSet<>();
    private final Ignored ignored;

    public IgnoredTermsFilter(final Ignored ignored) throws IOException {
        this(ignored, PolicyFiles.unrestricted());
    }

    /**
     * @param ignored The ignored terms and the files of ignored terms.
     * @param policyFiles How the files a policy names are read.
     */
    public IgnoredTermsFilter(final Ignored ignored, final PolicyFiles policyFiles) throws IOException {

        this.ignored = ignored;

        // Read the ignored terms from the files.
        final Set<String> ignoredTermsFromFiles = new HashSet<>();

        for(final String file : ignored.getFiles()) {
            final List<String> lines = policyFiles.readLines("the ignored files", file);
            if (lines == null) {
                // As before: an ignored file that does not exist fails the policy.
                throw new NoSuchFileException(file);
            }
            ignoredTermsFromFiles.addAll(lines);
        }

        // Runs of whitespace are compared as a single space, so a term also ignores the same words
        // separated by a line break.
        if(ignored.isCaseSensitive()) {

            ignoredTerms.addAll(ignored.getTerms().stream()
                    .map(Filter::normalizeWhitespace)
                    .toList());

            ignoredTerms.addAll(ignoredTermsFromFiles.stream()
                    .map(Filter::normalizeWhitespace)
                    .toList());

        } else {

            LOGGER.debug("Ignore terms is not case sensitive.");

            // Not case-sensitive. Lowercase everything before adding.
            ignoredTerms.addAll(ignored.getTerms().stream()
                    .map(t -> Filter.normalizeWhitespace(t).toLowerCase(Locale.ROOT))
                    .toList());

            ignoredTerms.addAll(ignoredTermsFromFiles.stream()
                    .map(t -> Filter.normalizeWhitespace(t).toLowerCase(Locale.ROOT))
                    .toList());

        }

        skipped = ignoredTerms.isEmpty();
        this.bloomFilter = new BloomFilter<>(ignoredTerms);

        LOGGER.info("Added {} terms to ignore.", ignoredTerms.size());

    }

    @Override
    protected PostFiltered process(final String text, final Span span) {

        // A span trimmed where it overlapped another is also compared with what its filter matched.
        final boolean ignored = isIgnoredTerm(span.getText(text))
                || (span.getMatchedText() != null && isIgnoredTerm(span.getMatchedText()));

        // Return false if allowed; true if ignored.
        return new PostFiltered(span, ignored);

    }

    private boolean isIgnoredTerm(final String term) {

        String normalized = Filter.normalizeWhitespace(term);

        if(!ignored.isCaseSensitive()) {
            normalized = normalized.toLowerCase(Locale.ROOT);
        }

        return bloomFilter.mightContain(normalized) && ignoredTerms.contains(normalized);

    }

}
