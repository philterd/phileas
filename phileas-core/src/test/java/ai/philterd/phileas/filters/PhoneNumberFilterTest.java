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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.policy.filters.Identifier;
import ai.philterd.phileas.services.filters.custom.PhoneNumberRulesFilter;
import ai.philterd.phileas.services.filters.regex.IdentifierFilter;
import ai.philterd.phileas.services.strategies.rules.IdentifierFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.PhoneNumberFilterStrategy;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.google.i18n.phonenumbers.PhoneNumberUtil;

import java.util.List;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class PhoneNumberFilterTest extends AbstractFilterTest {

    private static final Logger LOGGER = LogManager.getLogger(PhoneNumberFilterTest.class);

    @Test
    public void filterPhone1() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is (123) 456-7890.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("(123) 456-7890", filtered.getSpans().get(0).getText());
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhone2() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is (123) 456-7890 and (123) 456-7890.");
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 33, 47, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.95, filtered.getSpans().get(1).getConfidence());

    }

    @Test
    public void filterPhone3() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 123-456-7890.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 26, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhone4() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 123-456-7890 and he was ok.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 26, FilterType.PHONE_NUMBER));

    }

    @Test
    public void filterPhone5() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is ( 800 ) 123-4567 and he was ok.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 30, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.75, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhone6() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is (800) 123-4567 x532 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 33, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.75, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhone7() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is (800) 123-4567x532 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 32, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.75, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhone8() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "7 64116-3220");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals(0.60, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhoneRegionGb() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration, List.of("GB"));

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 020 7946 0958.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("020 7946 0958", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneRegionGbNotFoundWithUsDefault() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // The default (US) region does not recognize this UK national-format number.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 020 7946 0958.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterPhoneMultiRegion() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration, List.of("US", "GB", "FR"));

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context",
                PIECE, "call 123-456-7890 or 020 7946 0958 or 01 42 68 53 00.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(3, filtered.getSpans().size());

    }

    @Test
    public void filterPhoneInternationalRegardlessOfRegion() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // A "+"-prefixed international number is detected even though the configured region is GB.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration, List.of("GB"));

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is +1 202-555-0182.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("+1 202-555-0182", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneMultiRegionDedupe() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // A single "+"-prefixed number is found under every region; the merged result must not double it.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration, List.of("US", "GB", "FR"));

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is +1 202-555-0182.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("+1 202-555-0182", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterWithCandidates1() throws Exception {

        final List<String> candidates = List.of("candidate1", "candidate2");

        final IdentifierFilterStrategy identifierFilterStrategy = new IdentifierFilterStrategy();
        identifierFilterStrategy.setStrategy(RANDOM_REPLACE);
        identifierFilterStrategy.setAnonymizationCandidates(candidates);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(identifierFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final IdentifierFilter filter = new IdentifierFilter(filterConfiguration, "name", Identifier.DEFAULT_IDENTIFIER_REGEX, true, 0);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the id is AB4736021 in california.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(candidates.contains(filtered.getSpans().get(0).getReplacement()));

    }

    @Test
    public void filterPhone9() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "George Washington was president and his SSN was 123-45-6789. His phone number was (555) 123-9988 and he lived in 20001.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        // 0.95, raised by "phone" nearby and capped.
        Assertions.assertEquals(1.0, filtered.getSpans().get(0).getConfidence());
        Assertions.assertEquals(82, filtered.getSpans().get(0).getCharacterStart());
        Assertions.assertEquals(96, filtered.getSpans().get(0).getCharacterEnd());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneDashes() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // libphonenumber rejects this as impossible without a "+" (see phileas#458), so it is found through a "+1" rewrite.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1-112-997-5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("1-112-997-5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneSpaces() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1 112 997 5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("1 112 997 5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneDots() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1.112.997.5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("1.112.997.5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneParentheses() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // "(112) 997-5633" is found without the "+1" rewrite, so its span and confidence are kept.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1 (112) 997-5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 16, 30, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("(112) 997-5633", filtered.getSpans().get(0).getText());
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneExtension() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1-109-299-5128 x512 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 33, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("1-109-299-5128 x512", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhonePlusCountryCodeAreaCodeOne() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // Found by libphonenumber directly; pins the behavior across libphonenumber upgrades.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is +1 112-997-5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 29, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("+1 112-997-5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBareCountryCodeValidAreaCode() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1-212-997-5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 28, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("1-212-997-5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneNoSeparators() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // Not found: rewriting to "+1" would shift the offsets, so the bare form without separators is not rewritten.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 11129975633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterPhoneBareCountryCodeAreaCodeOneNotRewrittenForOtherRegions() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // The "+1" rewrite only applies when a configured region uses country code 1.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration, List.of("GB"));

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 1-112-997-5633 and he was ok.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterPhoneBareOneBeforeFoundNumberUnchanged() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // "112-997-5633" is found without the "+1" rewrite, so the rewrite must not widen it to "1 112-997-5633".
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Item 1 112-997-5633 is here.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 7, 19, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("112-997-5633", filtered.getSpans().get(0).getText());
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void validLeniencyRejectsYearButDetectsPhone() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(
                filterConfiguration, List.of("US", "GB", "DE"), PhoneNumberUtil.Leniency.VALID);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE,
                "Calendar: Oct 9, 2026. Call +1 202-555-0182.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("+1 202-555-0182", filtered.getSpans().get(0).getText());

    }

    @Test
    public void validLeniencyAppliesToBareCountryCodeRewrite() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // An area code beginning with 1 is not valid in the North American plan, so the "+1" rewrite must not
        // find "1-112-997-5633" under VALID leniency, while the valid "1-212-997-5633" is still found.
        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(
                filterConfiguration, List.of("US"), PhoneNumberUtil.Leniency.VALID);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE,
                "the numbers are 1-112-997-5633 and 1-212-997-5633.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("1-212-997-5633", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneDoesNotRunIntoTheNextSentence() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        // "123-45-6789. 57" is not one number: the period ends the sentence with the SSN.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "SSN 123-45-6789. 57-year-old male.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterPhoneAtTheEndOfASentence() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Call 412.555.0187. 57 people called.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 17, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("412.555.0187", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneWithDotSeparators() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Call 412.555.0187 today.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 17, FilterType.PHONE_NUMBER));
        Assertions.assertEquals(0.95, filtered.getSpans().get(0).getConfidence());

    }

    @Test
    public void filterPhoneWithSpacedDotsBeforeASentenceThatStartsWithANumber() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        // The period after "0187" ends the number, which has all ten digits, and "57" starts the next sentence.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Call 412. 555. 0187. 57 people called.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 19, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("412. 555. 0187", filtered.getSpans().get(0).getText());

    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Call 1 412. 555. 0187. 57 people called.|1 412. 555. 0187",
            "Call 1-412. 555. 0187. 57 people called.|1-412. 555. 0187"
    })
    public void filterPhoneWithALeadingOneAndSpacedDotsBeforeASentenceThatStartsWithANumber(final String input, final String number) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        // The leading 1 is the country code, so it does not count toward the digits before the period after "0187".
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 5 + number.length(), FilterType.PHONE_NUMBER));
        Assertions.assertEquals(number, filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneWithASpacedDotAfterTheAreaCodeBeforeASentenceThatStartsWithANumber() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        // The whole number is one span, not only "555-0187" after the area code.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Call 412. 555-0187. 57 people called.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 18, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("412. 555-0187", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterPhoneBeforeASentenceThatStartsWithANumber() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new PhoneNumberFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final PhoneNumberRulesFilter filter = new PhoneNumberRulesFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Call 412-555-0187. 57 people called.");
        showSpans(filtered.getSpans());

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 17, FilterType.PHONE_NUMBER));
        Assertions.assertEquals("412-555-0187", filtered.getSpans().get(0).getText());

    }

}
