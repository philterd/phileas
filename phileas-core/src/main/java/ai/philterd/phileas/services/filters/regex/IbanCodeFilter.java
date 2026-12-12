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
import ai.philterd.phileas.utils.IbanValidator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.regex.Pattern;

public class IbanCodeFilter extends RegexFilter {

    // An IBAN with no spaces: the country code, the check digits, and up to 30 more characters.
    private static final String COMPACT_IBAN = "[A-Z]{2}\\d{2}[A-Z0-9]{1,30}";

    // The same, but at least 15 characters long, the shortest any country's IBAN is. The allowSpaces pattern
    // uses it, so a shorter value such as FY2024Q3 or CA90210 is not a candidate there, even when
    // onlyValidIBANCodes is off and nothing validates it.
    private static final String COMPACT_IBAN_MIN_LENGTH = "[A-Z]{2}\\d{2}[A-Z0-9]{11,30}";

    private static final Pattern COMPACT_IBAN_PATTERN = Pattern.compile("\\b" + COMPACT_IBAN + "\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern PRINTED_IBAN_PATTERN = Pattern.compile(printedIbanRegex(), Pattern.CASE_INSENSITIVE);

    private final boolean validate;

    public IbanCodeFilter(FilterConfiguration filterConfiguration, boolean validate, boolean allowSpaces) {
        super(FilterType.IBAN_CODE, filterConfiguration);

        // Whether to validate the found IBAN codes.
        this.validate = validate;

        // PHL-139: Allow spaces in IBAN Codes.
        // It is important to note that there are no spaces in an IBAN when transmitted electronically.
        // When printed it is expressed in groups of four characters separated by a single space, the last group being of variable length.
        // https://fexco.com/fexco/news/swift-bic-iban-explained/

        // See https://stackoverflow.com/q/44656264
        final Pattern ibanPattern = allowSpaces ? PRINTED_IBAN_PATTERN : COMPACT_IBAN_PATTERN;

        final FilterPattern iban = new FilterPattern.FilterPatternBuilder(ibanPattern, 0.90).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("iban");
        this.contextualTerms.add("bank");

        this.analyzer = new Analyzer(contextualTerms, iban);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        final List<Span> validSpans = new LinkedList<>();

        if(validate) {

            // Validate the IBANs against the in-tree IBAN registry (country structure + checksum).

            for (final Span span : spans) {

                // An IBAN's letters are upper case, but one written in lower case is still the account number.
                final boolean valid = IbanValidator.isValid(span.getText().replaceAll("\\s", "").toUpperCase(Locale.ROOT));

                if(valid) {
                    validSpans.add(span);
                }

            }

        } else {

            validSpans.addAll(spans);

        }

        return new Filtered(context, validSpans);

    }

    /**
     * The pattern for an IBAN written compact or printed in groups of four characters, the last group
     * one to four characters long. IBANs run from 15 to 34 characters and each country's IBAN has one
     * length, so for each length there is an alternative that takes exactly that many characters after
     * the country codes with that length. A printed IBAN followed by a word or another group of digits
     * then ends where the IBAN ends, rather than taking the next group and failing validation. A compact
     * value of any other length or country is still matched whole, so validation rejects it rather than
     * a shorter IBAN being cut out of it. See issue #614.
     * @return The regular expression.
     */
    private static String printedIbanRegex() {

        final Map<Integer, List<String>> countriesByLength = new TreeMap<>();

        IbanValidator.getLengthsByCountry().forEach((country, length) ->
                countriesByLength.computeIfAbsent(length, l -> new ArrayList<>()).add(country));

        final StringJoiner alternatives = new StringJoiner("|");

        countriesByLength.forEach((length, countries) -> {

            // The characters after the country code and the check digits.
            final int rest = length - 4;

            final StringBuilder alternative = new StringBuilder()
                    .append("(?:").append(String.join("|", countries)).append(")\\d{2}")
                    .append("(?:\\s?[A-Z0-9]{4}){").append(rest / 4).append('}');

            if(rest % 4 != 0) {
                alternative.append("\\s?[A-Z0-9]{").append(rest % 4).append('}');
            }

            alternatives.add(alternative);

        });

        alternatives.add(COMPACT_IBAN_MIN_LENGTH);

        // The lookahead passes over words that cannot start an IBAN before any alternative is tried.
        return "\\b(?=[A-Z]{2}\\d{2})(?:" + alternatives + ")\\b";

    }

}
