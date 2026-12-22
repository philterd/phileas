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
import ai.philterd.phileas.filters.rules.DeadlineCharSequence;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Position;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataRequest;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataResult;
import ai.philterd.phileas.model.metadata.zipcode.ZipCodeMetadataService;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.classes.AddressClassifier;
import ai.philterd.phileas.services.classes.SurroundingText;
import ai.philterd.phileas.services.context.ContextService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ZipCodeFilter extends RegexFilter {

    // Five digits joined by a hyphen to a letter or digit before them, as in a case number like 2026-00847
    // or a reference code like FR-48213, are part of a longer identifier and not a zip code. See issue #485.
    // A standalone five-digit number before the hyphen is still allowed, so both ends of a range like
    // 02116-02118 are found.
    private static final String NOT_AFTER_HYPHEN = "(?:(?<![\\p{L}\\p{N}][" + IdentifierSeparators.JOINING_HYPHENS + "])"
            + "|(?<=(?:^|[^" + IdentifierSeparators.JOINING_HYPHENS + "\\p{L}\\p{N}])[0-9]{5}[" + IdentifierSeparators.JOINING_HYPHENS + "]))";

    // Five digits right after a digit and a period are the decimal places of a number, as the 14159 of 3.14159, and not
    // a ZIP code. A period with no digit before it, as in "Apt. 90210", still allows one. The SSN, EIN, ITIN, and
    // Canadian SIN filters refuse a value in the same place. See issue #660.
    private static final String NOT_AFTER_DECIMAL_POINT = "(?<!\\d\\.)";

    // The hyphen before a ZIP+4 code's extension: the ASCII hyphen, the hyphens the identifier filters accept
    // between digits, and the en dash, which word processors often put in its place. Without them, only the five
    // digits were redacted and the extension, which narrows the location to a block or a building, was left in
    // the output. A space is not accepted: four digits after a space are more often another number, such as a
    // year or a count. See issue #613.
    private static final String EXTENSION_HYPHEN = "[" + IdentifierSeparators.JOINING_HYPHENS + "\\u2013]";

    private final boolean validate;

    private final AddressClassifier addressClassifier;

    // The street addresses found in each text, so the lines of a PDF's column, which share one, search it once.
    // Held only as long as the text is.
    private final Map<String, NavigableMap<Integer, Position>> streetAddresses =
            Collections.synchronizedMap(new WeakHashMap<>());

    public ZipCodeFilter(FilterConfiguration filterConfiguration, boolean requireDelimiter, boolean validate) {
        this(filterConfiguration, requireDelimiter, validate,
                new AddressClassifier(null, filterConfiguration.getWindowSize()));
    }

    /**
     * Creates a ZIP code filter.
     * @param filterConfiguration The filter's configuration.
     * @param requireDelimiter Whether a ZIP+4 code needs its hyphen.
     * @param validate Whether to find only ZIP codes that exist.
     * @param addressClassifier Decides the class of the street address before a ZIP code, as the street address
     *                          filter would.
     */
    public ZipCodeFilter(FilterConfiguration filterConfiguration, boolean requireDelimiter, boolean validate,
                         AddressClassifier addressClassifier) {
        super(FilterType.ZIP_CODE, filterConfiguration);

        this.addressClassifier = addressClassifier;
        this.validate = validate;

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("zip");
        this.contextualTerms.add("zipcode");
        this.contextualTerms.add("postal");

        if(requireDelimiter) {

            // With delimiter
            final Pattern zipCodePattern = Pattern.compile(NOT_AFTER_HYPHEN + NOT_AFTER_DECIMAL_POINT + "\\b[0-9]{5}(?:" + EXTENSION_HYPHEN + "[0-9]{4})?\\b");
            final FilterPattern zipCode = new FilterPattern.FilterPatternBuilder(zipCodePattern, 0.90).build();

            this.analyzer = new Analyzer(contextualTerms, zipCode);

        } else {

            // Without delimiter.
            final Pattern zipCodePattern = Pattern.compile(NOT_AFTER_HYPHEN + NOT_AFTER_DECIMAL_POINT + "\\b[0-9]{5}(?:" + EXTENSION_HYPHEN + "?[0-9]{4})?\\b");
            final FilterPattern zipCode = new FilterPattern.FilterPatternBuilder(zipCodePattern, 0.50).build();

            this.analyzer = new Analyzer(contextualTerms, zipCode);

        }

    }

    @Override
    protected SpanClassifier spanClassifier(final String input) {
        // In a PDF, the line's column, so a street address on the line above counts.
        final SurroundingText around = SurroundingText.of(input);
        final String text = around.text();
        final int offset = around.offset();
        return new SpanClassifier() {

            // Found for the first ZIP code, so a text without one is not searched for addresses.
            private NavigableMap<Integer, Position> addresses;

            @Override
            public Set<String> classify(final int start, final int end) {
                if (addresses == null) {
                    addresses = streetAddressesIn(text);
                }
                return Set.of(addressClassifier.classifyZipCode(text, start + offset, windowSize, addresses));
            }

            @Override
            public Decided decide(final int start, final int end) {
                if (addresses == null) {
                    addresses = streetAddressesIn(text);
                }
                final ClassDecision decision = addressClassifier.decideZipCode(text, start + offset, windowSize,
                        addresses);
                return decision == null ? new Decided(classify(start, end), null)
                        : new Decided(Set.of(decision.className()), decision);
            }

        };
    }

    // The street addresses in a text, found once for it. Found outside the lock, since the filter is shared.
    private NavigableMap<Integer, Position> streetAddressesIn(final String text) {
        NavigableMap<Integer, Position> found = streetAddresses.get(text);
        if (found == null) {
            found = findStreetAddresses(text);
            streetAddresses.put(text, found);
        }
        return found;
    }

    // The street addresses in the text, by where each ends, whether or not the policy redacts street addresses. Of
    // matches that overlap, the first is kept, so one address is not counted twice.
    private NavigableMap<Integer, Position> findStreetAddresses(final String input) {

        final List<Position> matches = new ArrayList<>();
        for (final Pattern pattern : StreetAddressFilter.PATTERNS) {
            final DeadlineCharSequence guardedInput = new DeadlineCharSequence(input, regexTimeoutMs);
            final Matcher matcher = pattern.matcher(guardedInput);
            while (findNext(matcher, guardedInput)) {
                matches.add(new Position(matcher.start(), matcher.end()));
            }
        }
        matches.sort(Comparator.comparingInt(Position::getStart));

        final NavigableMap<Integer, Position> addresses = new TreeMap<>();
        for (final Position match : matches) {
            if (addresses.isEmpty() || match.getStart() >= addresses.lastKey()) {
                addresses.put(match.getEnd(), match);
            }
        }
        return addresses;

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        if(validate) {

            final ZipCodeMetadataService zipCodeMetadataService = new ZipCodeMetadataService();

            for (final Span span : spans) {

                // Zip code database only has first 5 digits.
                final String zipCode = span.getText().substring(0, 5);

                final ZipCodeMetadataResult zipCodeMetadataResponse = zipCodeMetadataService.getMetadata(new ZipCodeMetadataRequest(zipCode));

                if (!zipCodeMetadataResponse.isExists()) {
                    span.setApplied(false);
                }

            }

        }

        return new Filtered(context, spans);

    }

}
