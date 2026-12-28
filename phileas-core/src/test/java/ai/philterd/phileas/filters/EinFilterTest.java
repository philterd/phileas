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
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.EinFilter;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.EinFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class EinFilterTest extends AbstractFilterTest {

    @Test
    public void filterEin1() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 12-3456789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 21, FilterType.EIN));
        Assertions.assertEquals("12-3456789", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterEinBareNineDigitsNotClaimed() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration);

        // A bare nine-digit run is ambiguous with SSN and is deliberately not claimed as an EIN.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number is 123456789.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterEinSsnFormNotClaimed() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration);

        // SSN hyphenation (3-2-4) is not an EIN; the hyphen position distinguishes them.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterEinOnlyValidPrefixesOff() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        // Default (off): a format-valid EIN with a prefix the IRS does not issue (07) is still detected.
        final EinFilter filter = new EinFilter(filterConfiguration, false);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 07-1234567.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertEquals("07-1234567", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterEinOnlyValidPrefixesOn() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration, true);

        // 07 is not an IRS-issued prefix, so it is dropped when onlyValidPrefixes is on.
        final Filtered invalid = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 07-1234567.");
        Assertions.assertEquals(0, invalid.getSpans().size());

        // 12 is a valid IRS prefix, so it is kept.
        final Filtered valid = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 12-3456789.");
        Assertions.assertEquals(1, valid.getSpans().size());
        Assertions.assertEquals("12-3456789", valid.getSpans().get(0).getText());

    }

    @Test
    public void filterEinContext() throws Exception {

        final EinFilterStrategy einFilterStrategy = new EinFilterStrategy();
        einFilterStrategy.setStrategy(RANDOM_REPLACE);
        einFilterStrategy.setReplacementScope(AbstractFilterStrategy.REPLACEMENT_SCOPE_CONTEXT);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(einFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration);

        // The same EIN in the same context resolves to the same replacement.
        final Filtered filtered1 = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 12-3456789.");
        Assertions.assertEquals(1, filtered1.getSpans().size());
        final String replacement1 = filtered1.getSpans().get(0).getReplacement();

        final Filtered filtered2 = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 12-3456789.");
        Assertions.assertEquals(1, filtered2.getSpans().size());
        final String replacement2 = filtered2.getSpans().get(0).getReplacement();

        Assertions.assertEquals(replacement1, replacement2);

        // A different EIN in a different context resolves to a different replacement.
        final FilterConfiguration filterConfiguration2 = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(einFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter2 = new EinFilter(filterConfiguration2);

        final Filtered filtered3 = filter2.filter(contextService, getPolicy(), "anothercontext", PIECE, "the ein is 98-7654321.");
        Assertions.assertEquals(1, filtered3.getSpans().size());
        final String replacement3 = filtered3.getSpans().get(0).getReplacement();

        Assertions.assertNotEquals(replacement1, replacement3);

    }

    @Test
    public void filterEinStrategyApplied() throws Exception {

        final EinFilterStrategy strategy = new EinFilterStrategy();
        strategy.setStrategy("MASK");

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy))
                .withWindowSize(windowSize)
                .build();

        final EinFilter filter = new EinFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is 12-3456789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        // MASK replaces each character with the mask character.
        Assertions.assertEquals("**********", filtered.getSpans().get(0).getReplacement());

    }

    private EinFilter filter(final boolean onlyValidPrefixes) {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EinFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        return new EinFilter(filterConfiguration, onlyValidPrefixes);

    }

    @Test
    public void filterEinEveryHyphenSubstitute() throws Exception {

        // The soft hyphen, U+2010 through U+2015, the minus sign, and the small and fullwidth hyphen-minus.
        for (final char hyphen : new char[]{'\u00AD', '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2015',
                '\u2212', '\uFE58', '\uFE63', '\uFF0D'}) {

            final String ein = "12" + hyphen + "3456789";
            final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".");

            Assertions.assertEquals(1, filtered.getSpans().size(), String.format("U+%04X", (int) hyphen));
            Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 21, FilterType.EIN), String.format("U+%04X", (int) hyphen));
            Assertions.assertEquals(ein, filtered.getSpans().get(0).getText());

        }

    }

    @Test
    public void filterEinWrappedAfterTheHyphen() throws Exception {

        // Wrapped onto the next line, and onto an indented continuation line.
        for (final String ein : List.of("12-\n3456789", "12-\r\n3456789", "12-\n    3456789", "12\u2011\n\t3456789")) {

            final String input = "the ein is " + ein + ".";
            final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);

            Assertions.assertEquals(1, filtered.getSpans().size(), ein);
            final Span span = filtered.getSpans().get(0);
            Assertions.assertEquals(FilterType.EIN, span.getFilterType());
            Assertions.assertEquals(ein, span.getText());

            // The span indexes into the original text and covers the whole EIN, line break included.
            Assertions.assertEquals(11, span.getCharacterStart());
            Assertions.assertEquals(11 + ein.length(), span.getCharacterEnd());
            Assertions.assertEquals(ein, input.substring(span.getCharacterStart(), span.getCharacterEnd()));

        }

    }

    @Test
    public void filterEinNotWrappedWithoutAHyphen() throws Exception {

        // A line break is a separator only after a hyphen.
        Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, "12\n3456789").getSpans().size());
        Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, "12-3456\n789").getSpans().size());

    }

    @Test
    public void filterEinNotInsideALongerHyphenatedToken() throws Exception {

        // https://github.com/philterd/phileas/issues/343: "45-6789123" is not an EIN inside two adjacent SSNs.
        for (final String input : List.of("123-45-6789123-45-6789", "case 12-1234567-8", "case 12\u20111234567\u20118",
                "case 12\u20121234567\u20128", "case 12\u22121234567\u22128", "x-12-3456789")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    @Test
    public void filterEinNextToPunctuationDashes() throws Exception {

        // An en dash, em dash, horizontal bar, or small em dash next to an EIN is punctuation, not part of
        // a longer token.
        for (final char dash : new char[]{'\u2013', '\u2014', '\u2015', '\uFE58'}) {

            final String label = String.format("U+%04X", (int) dash);

            final Filtered after = filter(false).filter(contextService, getPolicy(), "context", PIECE, "EIN 12-3456789" + dash + "see below.");
            Assertions.assertEquals(1, after.getSpans().size(), label);
            Assertions.assertEquals("12-3456789", after.getSpans().get(0).getText(), label);

            final Filtered range = filter(false).filter(contextService, getPolicy(), "context", PIECE, "EINs 12-3456789" + dash + "98-7654321.");
            Assertions.assertEquals(2, range.getSpans().size(), label);

        }

    }

    @Test
    public void filterEinOnlyValidPrefixesOnAWrappedOrUnicodeEin() throws Exception {

        for (final String ein : List.of("12\u20113456789", "12-\n    3456789")) {
            Assertions.assertEquals(1, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".").getSpans().size(), ein);
        }

        // 07 is not an IRS-issued prefix.
        for (final String ein : List.of("07\u20111234567", "07-\n    1234567")) {
            Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".").getSpans().size(), ein);
            Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".").getSpans().size(), ein);
        }

    }

    @Test
    public void filterEinSpaceBeforeAHyphenAndDotSeparator() throws Exception {

        // https://github.com/philterd/phileas/issues/600
        for (final String ein : List.of("12 - 3456789", "12.3456789", "12 ‑ 3456789", "12 -\n3456789")) {
            final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, "The number is " + ein + " today.");
            Assertions.assertEquals(1, filtered.getSpans().size(), ein);
            Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 14 + ein.length(), FilterType.EIN), ein);
            Assertions.assertEquals(ein, filtered.getSpans().get(0).getText());
        }

        // A period that ends the sentence is not part of the EIN.
        final Filtered end = filter(false).filter(contextService, getPolicy(), "context", PIECE, "the ein is 12.3456789.");
        Assertions.assertEquals(1, end.getSpans().size());
        Assertions.assertEquals("12.3456789", end.getSpans().get(0).getText());

        // onlyValidPrefixes reads the prefix of either form: 07 is not an IRS-issued prefix.
        for (final String ein : List.of("07.1234567", "07 - 1234567")) {
            Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".").getSpans().size(), ein);
            Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".").getSpans().size(), ein);
        }

        // A version string, a decimal amount, a decimal with more or fewer digits, a value inside a longer
        // dotted token, and a slash.
        for (final String input : List.of("Running version 1.2.3 today.", "The total is 4567.89 today.", "The total is 12.34567890 today.",
                "The total is 123.3456789 today.", "The total is 12.345678 today.", "Running version 1.12.3456789 today.",
                "Running version 12.3456789.5 today.", "The number is 12/3456789 today.")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    // A decimal such as a map coordinate has a dotted EIN's shape, so the dotted form has a lower confidence.
    // https://github.com/philterd/phileas/issues/600
    @Test
    public void filterEinDottedConfidence() throws Exception {
        Assertions.assertEquals(0.70, filter(false).filter(contextService, getPolicy(), "context", PIECE, "The office is at 40.7127753 north.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.75, filter(false).filter(contextService, getPolicy(), "context", PIECE, "The ein is 12.3456789 today.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.95, filter(false).filter(contextService, getPolicy(), "context", PIECE, "The number is 12 - 3456789 today.").getSpans().get(0).getConfidence(), 0.0001);
    }

    // https://github.com/philterd/phileas-conformance/issues/7
    @Test
    public void filterEinConfidence() throws Exception {
        Assertions.assertEquals(0.95, confidence("The number is 12-3456789 today."), 0.0001);
        Assertions.assertEquals(1.0, confidence("The ein is 12-3456789 today."), 0.0001);
        // The forms that need a cue word are lower, and one beginning with 9 stays below an ITIN.
        Assertions.assertEquals(0.95, confidence("The ein is 12 3456789 today."), 0.0001);
        Assertions.assertEquals(0.95, confidence("The ein is 123456789 today."), 0.0001);
        Assertions.assertEquals(0.90, confidence("The ein is 912701234 today."), 0.0001);
    }

    private double confidence(final String input) throws Exception {
        final List<Span> spans = filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans();
        Assertions.assertEquals(1, spans.size(), input);
        return spans.get(0).getConfidence();
    }

    // https://github.com/philterd/phileas/issues/674
    @Test
    public void filterEinSpacedOrUnseparatedAfterACueWord() throws Exception {

        for (final String cue : List.of("EIN", "ein:", "FEIN", "TIN", "(EIN)", "EIN #", "Tax ID", "TaxID:", "Tax-ID", "Federal Tax ID No.",
                "Tax Identification Number:", "Employer ID", "Employer Identification Number", "Taxpayer ID",
                "Taxpayer Identification Number", "The EIN is")) {
            for (final String ein : List.of("82 1234567", "82\u00A01234567", "821234567", "981234567")) {
                final String input = cue + " " + ein + ".";
                final Filtered filtered = filter(false).filter(contextService, getPolicy(), "context", PIECE, input);
                Assertions.assertEquals(1, filtered.getSpans().size(), input);
                Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), cue.length() + 1, cue.length() + 1 + ein.length(), FilterType.EIN), input);
            }
        }

    }

    @Test
    public void filterEinSpacedOrUnseparatedWithoutACueWord() throws Exception {

        for (final String ein : List.of("82 1234567", "821234567", "981234567")) {
            // No cue word, one outside the window, one inside a longer word, and words that are only
            // contextual terms.
            for (final String before : List.of("", "The number is ", "EIN a b c d e ", "protein ", "Employer ", "Tax ")) {
                final String input = before + ein;
                Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
            }
        }

        // A cue word after the number does not count.
        Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, "821234567 EIN").getSpans().size());

    }

    @Test
    public void filterEinSpacedOrUnseparatedInsideALongerNumber() throws Exception {

        for (final String input : List.of("EIN 8212345678", "EIN 82 12345678", "EIN 182 1234567", "EIN 82  1234567",
                "EIN 82\n1234567", "EIN 821234567-8", "EIN 821234567.50", "EIN 1.821234567", "EIN A821234567")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    @Test
    public void filterEinUnseparatedAfterANearerCueWordForAnotherIdentifier() throws Exception {

        for (final String input : List.of("EIN or SSN 821234567", "Tax ID (Social Security): 821234567",
                "EIN on file, routing 821234567", "EIN, ITIN 981234567")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

        Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "SSN or EIN 821234567").getSpans().size());

        // A space after the second digit is an EIN's grouping, so a nearer label does not rule it out.
        Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "EIN or SSN 82 1234567").getSpans().size());

    }

    @Test
    public void filterEinUnseparatedOnlyWhenTheCueWordLabelsIt() throws Exception {

        // Each cue word is within the window of 3.
        for (final String input : List.of("EIN, employee 512345678", "EIN for Widgets 821234567", "EIN, Member ID 821234567",
                "EIN, SSN/TIN: 512345678", "EIN, SS# 512345678",
                "Individual Taxpayer Identification Number 912701234", "Individual Taxpayer ID No. is: 912701234")) {
            Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

        // Another number between is the one the cue word labels.
        for (final String input : List.of("EIN 82-1234567, MRN 512345678", "EIN 82-1234567, employee 512345678 (SSN)",
                "EIN 82-1234567; 512345678 is her SSN", "EIN: 821234567, 831234568")) {
            final List<Span> spans = filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans();
            Assertions.assertEquals(1, spans.size(), input);
            Assertions.assertTrue(spans.get(0).getText().startsWith("82"), input);
        }

        for (final String input : List.of("D Employer ID number (EIN) (see instr.) 821234567", "EIN:821234567", "EIN .... 821234567")) {
            Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

        // The form with a space needs a cue word only within the window.
        Assertions.assertEquals(1, filter(false).filter(contextService, getPolicy(), "context", PIECE, "EIN for Widgets 82 1234567").getSpans().size());

    }

    // The time grew with the square of the length: 20 seconds for this input.
    @Test
    public void filterEinInALongRunOfJoinedNumbers() {
        // A no-break space joins too.
        for (final String joined : List.of("821234567,", "82\u00A01234567,")) {
            final String input = joined.repeat(32000);
            Assertions.assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                    Assertions.assertEquals(0, filter(false).filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size()));
        }
    }

    @Test
    public void filterEinOnlyValidPrefixesOnASpacedOrUnseparatedEin() throws Exception {

        Assertions.assertEquals(1, filter(true).filter(contextService, getPolicy(), "context", PIECE, "EIN 82 1234567").getSpans().size());
        Assertions.assertEquals(1, filter(true).filter(contextService, getPolicy(), "context", PIECE, "EIN 821234567").getSpans().size());
        Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "EIN 07 1234567").getSpans().size());
        Assertions.assertEquals(0, filter(true).filter(contextService, getPolicy(), "context", PIECE, "EIN 071234567").getSpans().size());

    }

}
