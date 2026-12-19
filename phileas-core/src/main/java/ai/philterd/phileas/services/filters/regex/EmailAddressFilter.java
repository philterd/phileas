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
package ai.philterd.phileas.services.filters.regex;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class EmailAddressFilter extends RegexFilter {

    private final boolean onlyValidTLDs;

    private Collection<String> tlds = null;

    public EmailAddressFilter(FilterConfiguration filterConfiguration, boolean onlyStrictMatches, boolean onlyValidTLDs) throws IOException {
        super(FilterType.EMAIL_ADDRESS, filterConfiguration);

        final Pattern emailAddressPattern = onlyStrictMatches
                ? Pattern.compile("\\b(?:[a-z\\d!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z\\d!#$%&'*+/=?^_`{|}~-]+)*|\"(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21\\x23-\\x5b\\x5d-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])*\")@(?:(?:[a-z\\d](?:[a-z\\d-]*[a-z\\d])?\\.)+[a-z\\d](?:[a-z\\d-]*[a-z\\d])?|\\[(?:(?:25[0-5]|2[0-4][\\d]|[01]?[\\d][\\d]?)\\.){3}(?:25[0-5]|2[0-4][\\d]|[01]?[\\d][\\d]?|[a-z\\d-]*[a-z\\d]:(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21-\\x5a\\x53-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])+)\\b])", Pattern.CASE_INSENSITIVE)
                : Pattern.compile("\\b[\\w.-]+?@(?:([a-zA-Z\\d\\-])+?\\.)+(?:[a-zA-Z\\d]{2,4})+\\b");

        final FilterPattern email1 = new FilterPattern.FilterPatternBuilder(emailAddressPattern, 0.90).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("email");
        this.contextualTerms.add("e-mail");

        this.analyzer = new Analyzer(contextualTerms, email1);
        this.onlyValidTLDs = onlyValidTLDs;

        if(onlyValidTLDs) {
            this.tlds = ValidTlds.LIST;
        }

    }

    /**
     * The registered top-level domains, each lowercased with a leading dot. The list is read through the class
     * loader as a stream because a resource inside a jar is not a file on disk (issue #645). It does not change,
     * so it is read once per JVM; this holder class defers the read until a filter that checks TLDs is built.
     */
    private static final class ValidTlds {

        private static final String RESOURCE = "tlds-alpha-by-domain.txt";

        private static final List<String> LIST = load();

        private static List<String> load() {

            try (final InputStream inputStream = EmailAddressFilter.class.getClassLoader().getResourceAsStream(RESOURCE)) {
                if(inputStream == null) {
                    throw new FileNotFoundException("Resource " + RESOURCE + " is missing from the classpath.");
                }
                try (final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                    return reader.lines()
                            .filter(str -> !str.startsWith("#"))
                            .map(str -> "." + str.toLowerCase(Locale.ROOT))
                            .toList();
                }
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }

        }

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        if(onlyValidTLDs) {
            // Domain names are not case-sensitive and the list is lowercase, so the address is compared in lowercase:
            // PAT@EXAMPLE.COM has a valid TLD. Locale.ROOT keeps the result the same on every JVM; in a Turkish
            // locale, the I of .BIZ would become a dotless i. The span keeps the text as found. See issue #654.
            spans.removeIf(span -> {
                final String address = span.getText().toLowerCase(Locale.ROOT);
                return tlds.stream().noneMatch(address::endsWith);
            });
        }

        return new Filtered(context, spans);

    }

}
