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

import org.apache.commons.lang3.StringUtils;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public class PhoneNumberExtensionFilter extends RegexFilter {

    // The filters whose values can begin with, or be, the digits after a keyword, as in "lease extension 5 January 2026"
    // and "Road Ext 12180". Each reads the digits better, so an extension gives way where one covers them.
    private static final Set<FilterType> YIELDS_TO = EnumSet.of(FilterType.CANADA_SIN, FilterType.CREDIT_CARD,
            FilterType.DATE, FilterType.ITIN, FilterType.PHONE_NUMBER, FilterType.SSN, FilterType.ZIP_CODE);

    public PhoneNumberExtensionFilter(FilterConfiguration filterConfiguration) {
        super(FilterType.PHONE_NUMBER_EXTENSION, filterConfiguration);

        final Pattern phoneNumberExtendionPattern = Pattern.compile("\\bx[0-9]+\\b");
        final FilterPattern phoneExtension1 = new FilterPattern.FilterPatternBuilder(phoneNumberExtendionPattern, 0.75).build();

        // A keyword, then optionally a period, a colon or number sign, and spaces, as in "ext. 1234" and "Ext.: 1234".
        // An "x" set apart from its digits is left out: it is often a dose ("2 x 500 mg") or a size ("1920 x 1080").
        // Also left out are the end of a longer name ("host-ext:8080"), one digit joined to the keyword ("ext4"), and
        // digits that continue after punctuation, as a date or phone number does ("extension 12/31/2026"). See issue #621.
        final Pattern keywordPattern = Pattern.compile("(?<![A-Za-z][0-9]{0,3}[-.])\\b(?:ext|extn|extension)(?![0-9]\\b)"
                + "\\.?[:#]?\\h*+[0-9]{1,6}\\b(?![-\\u2010-\\u2015./,:][0-9])", Pattern.CASE_INSENSITIVE);
        final FilterPattern phoneExtension2 = new FilterPattern.FilterPatternBuilder(keywordPattern, 0.75).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("phone");
        this.contextualTerms.add("extension");
        this.contextualTerms.add("ext");

        this.analyzer = new Analyzer(contextualTerms, phoneExtension1, phoneExtension2);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        for(final Span span : spans) {
            span.setYieldsTo(YIELDS_TO);
            span.setValueOffset(StringUtils.indexOfAny(span.getText(), "0123456789".toCharArray()));
        }

        return new Filtered(context, spans);

    }

}
