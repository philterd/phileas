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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.anonymization.ItinAnonymizationService;
import ai.philterd.phileas.services.filters.regex.ItinFilter;
import ai.philterd.phileas.services.filters.regex.SsnFilter;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.ItinFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

// All numbers in these tests are invented.
public class ItinFilterTest extends AbstractFilterTest {

    private ItinFilter filter(final boolean onlyValidRanges, final AbstractFilterStrategy strategy) {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy))
                .withWindowSize(windowSize)
                .build();

        return new ItinFilter(filterConfiguration, onlyValidRanges);

    }

    private ItinFilter filter(final boolean onlyValidRanges) {
        return filter(onlyValidRanges, new ItinFilterStrategy());
    }

    private SsnFilter ssnFilter() {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        return new SsnFilter(filterConfiguration);

    }

    @Test
    public void filterItinHyphenated() throws Exception {

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912-70-1234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 12, 23, FilterType.ITIN));
        Assertions.assertEquals("912-70-1234", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterItinSpaceSeparated() throws Exception {

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912 70 1234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 12, 23, FilterType.ITIN));
        Assertions.assertEquals("912 70 1234", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterItinUnformatted() throws Exception {

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912701234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 12, 21, FilterType.ITIN));
        Assertions.assertEquals("912701234", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterItinWrappedAfterHyphen() throws Exception {

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912-\n70-1234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("912-\n70-1234", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterItinNotWithinLongerRun() throws Exception {

        final ItinFilter filter = filter(false);

        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "account 1912701234 closed.").getSpans().size());
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "account 9127012345 closed.").getSpans().size());
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the code is A912-70-1234.").getSpans().size());

    }

    @Test
    public void filterSsnNotClaimedAsItin() throws Exception {

        final ItinFilter filter = filter(false);

        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.").getSpans().size());
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123 45 6789.").getSpans().size());
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123456789.").getSpans().size());

        // The same value is still an SSN.
        final Filtered ssn = ssnFilter().filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        Assertions.assertEquals(1, ssn.getSpans().size());
        Assertions.assertEquals(FilterType.SSN, ssn.getSpans().get(0).getFilterType());

    }

    @Test
    public void filterItinNotClaimedAsSsn() throws Exception {

        final SsnFilter ssnFilter = ssnFilter();

        for (final String itin : List.of("912-70-1234", "912 70 1234", "912701234", "912-\n70-1234", "999-99-9999", "900-00-0001")) {
            final Filtered filtered = ssnFilter.filter(contextService, getPolicy(), "context", PIECE, "the number is " + itin + ".");
            Assertions.assertEquals(0, filtered.getSpans().size(), itin);
        }

    }

    @Test
    public void filterItinOutsideValidRanges() throws Exception {

        // 40 is outside the IRS ITIN ranges: detected by default, dropped with onlyValidRanges.
        final String input = "the itin is 912-40-1234.";

        final Filtered byDefault = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(1, byDefault.getSpans().size());
        Assertions.assertEquals(FilterType.ITIN, byDefault.getSpans().get(0).getFilterType());

        final Filtered onlyValid = filter(true).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(0, onlyValid.getSpans().size());

    }

    @Test
    public void filterAtin() throws Exception {

        // An ATIN (fourth and fifth digits 93) is an ITIN by default and dropped with onlyValidRanges.
        final String input = "the atin is 912-93-1234.";

        final Filtered byDefault = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(1, byDefault.getSpans().size());
        Assertions.assertEquals(FilterType.ITIN, byDefault.getSpans().get(0).getFilterType());

        final Filtered onlyValid = filter(true).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(0, onlyValid.getSpans().size());

    }

    @Test
    public void filterItinInsideValidRanges() throws Exception {

        final ItinFilter filter = filter(true);

        for (final String itin : List.of("912-50-1234", "912-65-1234", "912-70-1234", "912 88 1234", "912901234", "912-92-1234", "912-94-1234", "912-99-1234")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the itin is " + itin + ".");
            Assertions.assertEquals(1, filtered.getSpans().size(), itin);
        }

        for (final String itin : List.of("912-49-1234", "912-66-1234", "912-69-1234", "912-89-1234", "912 93 1234", "912001234")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the itin is " + itin + ".");
            Assertions.assertEquals(0, filtered.getSpans().size(), itin);
        }

    }

    @Test
    public void filterItinLastFour() throws Exception {

        final ItinFilterStrategy strategy = new ItinFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.LAST_4);

        final Filtered filtered = filter(false, strategy).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912-70-1234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("1234", filtered.getSpans().get(0).getReplacement());

    }

    @Test
    public void filterItinMask() throws Exception {

        final ItinFilterStrategy strategy = new ItinFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.MASK);

        final Filtered filtered = filter(false, strategy).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912-70-1234.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("***********", filtered.getSpans().get(0).getReplacement());

    }

    @Test
    public void filterItinUsesItinAnonymization() throws Exception {

        final ItinFilterStrategy strategy = new ItinFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.RANDOM_REPLACE);

        filter(false, strategy);

        // RANDOM_REPLACE on an ITIN draws from the ITIN anonymization service, not the generic one
        // SSN uses, so a realistic replacement is ITIN-shaped. See ItinFilterStrategyTest.
        Assertions.assertInstanceOf(ItinAnonymizationService.class, strategy.getAnonymizationService());

    }

    @Test
    public void filterItinSeparatorsMustMatch() throws Exception {

        // https://github.com/philterd/phileas/issues/460
        final ItinFilter filter = filter(false);

        for (final String itin : List.of("912-70-1234", "912 70 1234", "912701234")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the itin is " + itin + ".");
            Assertions.assertEquals(1, filtered.getSpans().size(), itin);
            Assertions.assertEquals(itin, filtered.getSpans().get(0).getText());
        }

        for (final String mismatched : List.of("912-701234", "91270-1234", "912 70-1234", "912-70 1234")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the value is " + mismatched + ".").getSpans().size(), mismatched);
        }

    }

    @Test
    public void filterItinZipPlus4NotMatched() throws Exception {

        // A ZIP+4 beginning with 9 matched as an ITIN when the separators could differ.
        // https://github.com/philterd/phileas/issues/460
        final ItinFilter filter = filter(false);

        for (final String zip : List.of("90210-1234", "97070-1234", "99501 2345")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the address ends " + zip + " here.").getSpans().size(), zip);
        }

    }

    @Test
    public void filterItinOneDigitToABox() throws Exception {

        // An ITIN goes in the same one-digit-to-a-box SSN fields on Form 1040.
        // https://github.com/philterd/phileas/issues/544
        final String input = "Your social security number 9 1 2 7 0 1 2 3 4 Spouse";

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 28, 45, FilterType.ITIN));
        Assertions.assertEquals("9 1 2 7 0 1 2 3 4", filtered.getSpans().get(0).getText());
        Assertions.assertEquals(0.75, filtered.getSpans().get(0).getConfidence(), 0.0001);

        // The SSN filter leaves it to the ITIN filter.
        Assertions.assertEquals(0, ssnFilter().filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size());

        // In groups of boxes, as a form prints them.
        for (final String itin : List.of("9 1 2  7 0  1 2 3 4", "9 1 2 - 7 0 - 1 2 3 4")) {
            final Filtered grouped = filter(false).filter(contextService, getPolicy(), "context", PIECE, "itin " + itin + ".");
            Assertions.assertEquals(1, grouped.getSpans().size(), itin);
            Assertions.assertEquals(itin, grouped.getSpans().get(0).getText());
        }

    }

    @Test
    public void filterItinOneDigitToABoxInGroupsWithAnEnDash() throws Exception {

        // Form W-7 prints an en dash between the groups of its ITIN and IRSN boxes.
        // https://github.com/philterd/phileas/issues/687
        final String itin = "9 6 8 \u2013 8 7 \u2013 7 7 2 1";
        final String input = "ITIN " + itin + " IRSN";

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 5 + itin.length(), FilterType.ITIN));
        Assertions.assertEquals(itin, filtered.getSpans().get(0).getText());

        // The SSN filter leaves it to the ITIN filter.
        Assertions.assertEquals(0, ssnFilter().filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size());

        // An IRSN that begins with 9 has the same form, but its fourth and fifth digits can be outside the ITIN ranges.
        final String irsn = "IRSN 9 5 7 \u2013 2 2 \u2013 6 7 8 3";
        Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, irsn).getSpans().size());
        Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, irsn).getSpans().size());

        // Not when the gaps differ, or as part of a longer run.
        for (final String other : List.of("9 6 8 \u2013 8 7 - 7 7 2 1", "9 6 8 \u2013 8 7 \u2013 7 7 2 1 4", "9 6 8 \u2013 8 7 \u2013 7 7 2")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, "the values are " + other + " here.").getSpans().size(), other);
        }

    }

    @Test
    public void filterItinsSideBySideOneDigitToABox() throws Exception {

        // https://github.com/philterd/phileas/issues/678
        final String mixed = "5 1 2 4 8 7 3 2 9 9 1 2 7 0 1 2 3 4 2 1 7 4 5 6 8 0 3 9 1 2 9 3 1 2 3 5";

        final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, mixed);
        Assertions.assertEquals(List.of("9 1 2 7 0 1 2 3 4", "9 1 2 9 3 1 2 3 5"), filtered.getSpans().stream().map(Span::getText).toList());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 18, 35, FilterType.ITIN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 54, 71, FilterType.ITIN));
        Assertions.assertEquals(0.70, filtered.getSpans().get(0).getConfidence(), 0.0001);

        // onlyValidRanges applies to each value.
        Assertions.assertEquals(List.of("9 1 2 7 0 1 2 3 4"),
                filter(true).filter(contextService, getPolicy(), "context", PIECE, mixed).getSpans().stream().map(Span::getText).toList());

        // Only SSNs, a value that fails an SSN check, and a run that does not divide.
        for (final String input : List.of("5 1 2 4 8 7 3 2 9 2 1 7 4 5 6 8 0 3", "9 1 2 7 0 1 2 3 4 0 0 0 4 5 6 8 0 3", "9 1 2 7 0 1 2 3 4 9 1 2 7 0 1 2 3")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    @Test
    public void filterItinOneDigitToABoxOutsideValidRanges() throws Exception {

        // https://github.com/philterd/phileas/issues/544
        for (final String itin : List.of("9 1 2 8 9 1 2 3 4", "9 1 2 9 3 1 2 3 4")) {
            Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "itin " + itin).getSpans().size(), itin);
            Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "itin " + itin).getSpans().size(), itin);
        }

        Assertions.assertEquals(1, filter(true).filter(contextService, getPolicy(), "context", PIECE, "itin 9 1 2 7 0 1 2 3 4").getSpans().size());

    }

    @Test
    public void filterItinOneDigitToABoxNotMatched() throws Exception {

        // https://github.com/philterd/phileas/issues/544
        final ItinFilter filter = filter(false);

        for (final String input : List.of(
                "8 1 2 7 0 1 2 3 4",
                "9 1 2 7 0 1 2 3",
                "9 1 2 7 0 1 2 3 4 5",
                "1 9 1 2 7 0 1 2 3 4",
                "9 1 2  7 0 1 2 3 4",
                "9 1 2 7 0 1 2 3 4x")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the values are " + input + " here.").getSpans().size(), input);
        }

    }

    @Test
    public void filterItinSpaceBeforeAHyphenAndDotSeparators() throws Exception {

        // https://github.com/philterd/phileas/issues/600
        final ItinFilter filter = filter(false);

        for (final String itin : List.of("912 - 70 - 1234", "912.70.1234")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "The number is " + itin + " today.");
            Assertions.assertEquals(1, filtered.getSpans().size(), itin);
            Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 14 + itin.length(), FilterType.ITIN), itin);
            Assertions.assertEquals(itin, filtered.getSpans().get(0).getText());
        }

        // onlyValidRanges reads the digits of either form: 93 is used for ATINs.
        Assertions.assertEquals(1, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912.70.1234.").getSpans().size());
        Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912.93.1234.").getSpans().size());
        Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the itin is 912 - 93 - 1234.").getSpans().size());

        for (final String input : List.of("Running version 1.2.3 today.", "The total is 4567.89 today.", "The number is 912.70-1234 today.",
                "The number is 912 - 70 1234 today.", "The number is 912/70/1234 today.", "Running version 1.912.70.1234 today.",
                "Running version 912.70.1234.5 today.")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    // https://github.com/philterd/phileas/issues/600
    @Test
    public void filterItinDottedConfidence() throws Exception {
        Assertions.assertEquals(0.70, filter(false).filter(contextService, getPolicy(), "context", PIECE, "The number is 912.70.1234 today.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.75, filter(false).filter(contextService, getPolicy(), "context", PIECE, "My itin is 912.70.1234 today.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.90, filter(false).filter(contextService, getPolicy(), "context", PIECE, "The number is 912-70-1234 today.").getSpans().get(0).getConfidence(), 0.0001);
    }
}
