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
import ai.philterd.phileas.services.filters.regex.SsnFilter;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.SsnFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static ai.philterd.phileas.services.strategies.AbstractFilterStrategy.RANDOM_REPLACE;

public class SsnFilterTest extends AbstractFilterTest {

    private FilterConfiguration getSsnFilterConfiguration() {
        return new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();
    }

    @Test
    public void filterSsn1() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 22, FilterType.SSN));
        Assertions.assertEquals("123-45-6789", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterSsn2() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123456789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 20, FilterType.SSN));

    }

    @Test
    public void filterSsn3() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123 45 6789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 22, FilterType.SSN));

    }

    @Test
    public void filterSsn4() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123 45 6789.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 11, 22, FilterType.SSN));

    }

    @Test
    public void filterSsn5() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123 454 6789.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterSsn6() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123 4f 6789.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterSsn7() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        // NN-NNNNNNN is an EIN, which the EIN filter detects; the SSN filter does not.
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 11-1234567.");
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterSsn8() throws Exception {

        // https://github.com/philterd/phileas/issues/343
        // Two SSNs with nothing between them: a fragment straddling the two used to match instead.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "123-45-6789123-45-6789");
        showSpans(filtered.getSpans());

        // Each SSN in the run is its own span, so a strategy that derives the replacement from the
        // value gives each its own. https://github.com/philterd/phileas/issues/642
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 0, 11, FilterType.SSN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 11, 22, FilterType.SSN));
        Assertions.assertEquals("123-45-6789", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("123-45-6789", filtered.getSpans().get(1).getText());

    }

    @Test
    public void filterSsn9() throws Exception {

        // https://github.com/philterd/phileas/issues/343
        // A space between the two SSNs still gives two spans.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "123-45-6789 123-45-6789");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 0, 11, FilterType.SSN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 12, 23, FilterType.SSN));

    }

    @Test
    public void filterSsn10() throws Exception {

        // https://github.com/philterd/phileas/issues/343
        // A comma between the two SSNs still gives two spans.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "123-45-6789, 123-45-6789");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 0, 11, FilterType.SSN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 13, 24, FilterType.SSN));

    }

    @Test
    public void filterSsn11() throws Exception {

        // https://github.com/philterd/phileas/issues/343
        // A match may not start or end partway through a longer run of digits.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        // A run that does not divide evenly into SSNs matches nothing, however long it is. The
        // last nine digits of a twenty-digit account number are not an SSN.
        for (final String input : List.of("the account is 1234567891.",
                "the account is 12345678901234567890.",
                "the account is 123456789012345678901234567890123456789012345678.")) {

            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            showSpans(filtered.getSpans());
            Assertions.assertEquals(0, filtered.getSpans().size(), input);

        }

    }

    @Test
    public void filterSsn12() throws Exception {

        // https://github.com/philterd/phileas/issues/343
        // Nothing inside a longer hyphenated token is an SSN.

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new SsnFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "case 12-1234567-8");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(0, filtered.getSpans().size());

    }

    @Test
    public void filterSsn13() throws Exception {

        // The ASCII control for the Unicode and line-wrap cases below.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "SSN: 078-05-1120");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 16, FilterType.SSN));
        Assertions.assertEquals("078-05-1120", filtered.getSpans().get(0).getText());

    }

    @Test
    public void filterSsn14() throws Exception {

        // Each hyphen-like character an editor or a PDF extractor substitutes for an ASCII hyphen.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final char hyphen : new char[] {'­', '‐', '‑', '‒', '–',
                '—', '―', '−', '﹘', '﹣', '－'}) {

            final String input = "SSN: 078" + hyphen + "05" + hyphen + "1120";

            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            Assertions.assertEquals(1, filtered.getSpans().size(), input);
            Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 5, 16, FilterType.SSN), input);
            Assertions.assertEquals("078" + hyphen + "05" + hyphen + "1120", filtered.getSpans().get(0).getText());

        }

    }

    @Test
    public void filterSsn15() throws Exception {

        // An identifier wrapped onto the next line, with and without indentation on it.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered1 = filter.filter(contextService, getPolicy(), "context", PIECE, "SSN: 078-05-\n1120");
        showSpans(filtered1.getSpans());
        Assertions.assertEquals(1, filtered1.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered1.getSpans().get(0), 5, 17, FilterType.SSN));
        Assertions.assertEquals("078-05-\n1120", filtered1.getSpans().get(0).getText());

        final Filtered filtered2 = filter.filter(contextService, getPolicy(), "context", PIECE, "SSN: 078-05-\r\n    1120 end");
        showSpans(filtered2.getSpans());
        Assertions.assertEquals(1, filtered2.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered2.getSpans().get(0), 5, 22, FilterType.SSN));
        Assertions.assertEquals("078-05-\r\n    1120", filtered2.getSpans().get(0).getText());

        // The wrap may fall at either hyphen, and a non-breaking hyphen wraps the same way.
        final Filtered filtered3 = filter.filter(contextService, getPolicy(), "context", PIECE, "SSN: 078‑\n05-1120");
        showSpans(filtered3.getSpans());
        Assertions.assertEquals(1, filtered3.getSpans().size());
        Assertions.assertEquals("078‑\n05-1120", filtered3.getSpans().get(0).getText());

    }

    @Test
    public void filterSsn16() throws Exception {

        // A line break is only a separator when a hyphen precedes it, so digits on their own lines
        // are not joined into an SSN.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String input : List.of("totals\n123\n45\n6789\n",
                "row 1: 123\nrow 2: 45\nrow 3: 6789",
                "the ssn is 123\n45-6789",
                "the ssn is 123-45\n6789",
                "a 123456\n789 b",
                "invoice 12345-\n678 90")) {

            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
            showSpans(filtered.getSpans());
            Assertions.assertEquals(0, filtered.getSpans().size(), input);

        }

    }

    @Test
    public void filterSsn17() throws Exception {

        // Repeated identifiers in different forms, surrounded by non-ASCII text.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final String input = "СНИЛС 078‑05‑1120, "
                + "супруга 078-05-\n1120, конец";

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
        showSpans(filtered.getSpans());
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertEquals("078‑05‑1120", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("078-05-\n1120", filtered.getSpans().get(1).getText());

        // The spans index into the original text.
        for (final Span span : filtered.getSpans()) {
            Assertions.assertEquals(span.getText(), input.substring(span.getCharacterStart(), span.getCharacterEnd()));
        }

    }

    @Test
    public void filterSsn18() throws Exception {

        // NN-NNNNNNN is not an SSN in any of the forms the EIN filter accepts.

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String ein : List.of("11-1234567", "11\u20111234567", "11-\n1234567", "11-\n    1234567")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ein is " + ein + ".");
            Assertions.assertEquals(0, filtered.getSpans().size(), ein);
        }

        // A Unicode hyphen extends the token the same way an ASCII one does.
        final Filtered filtered3 = filter.filter(contextService, getPolicy(), "context", PIECE, "case 12‑1234567‑8");
        showSpans(filtered3.getSpans());
        Assertions.assertEquals(0, filtered3.getSpans().size());

    }

    @Test
    public void filterWithCandidates1() throws Exception {

        final List<String> candidates = List.of("candidate1", "candidate2");

        final SsnFilterStrategy ssnFilterStrategy = new SsnFilterStrategy();
        ssnFilterStrategy.setStrategy(RANDOM_REPLACE);
        ssnFilterStrategy.setAnonymizationCandidates(candidates);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(ssnFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        showSpans(filtered.getSpans());
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(candidates.contains(filtered.getSpans().get(0).getReplacement()));

    }

    @Test
    public void filterSsnContext() throws Exception {

        final SsnFilterStrategy ssnFilterStrategy = new SsnFilterStrategy();
        ssnFilterStrategy.setStrategy(RANDOM_REPLACE);
        ssnFilterStrategy.setReplacementScope(AbstractFilterStrategy.REPLACEMENT_SCOPE_CONTEXT);

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(ssnFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter = new SsnFilter(filterConfiguration);

        final Filtered filtered1 = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        Assertions.assertEquals(1, filtered1.getSpans().size());
        final String replacement1 = filtered1.getSpans().get(0).getReplacement();

        final Filtered filtered2 = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123-45-6789.");
        Assertions.assertEquals(1, filtered2.getSpans().size());
        final String replacement2 = filtered2.getSpans().get(0).getReplacement();

        Assertions.assertEquals(replacement1, replacement2);

        final FilterConfiguration filterConfiguration2 = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(ssnFilterStrategy))
                .withWindowSize(windowSize)
                .build();

        final SsnFilter filter2 = new SsnFilter(filterConfiguration2);

        final Filtered filtered3 = filter2.filter(contextService, getPolicy(), "anothercontext", PIECE, "the ssn is 555-55-1234.");
        Assertions.assertEquals(1, filtered3.getSpans().size());
        final String replacement3 = filtered3.getSpans().get(0).getReplacement();

        Assertions.assertNotEquals(replacement1, replacement3);

    }

    @Test
    public void filterSsnSeparatorsMustMatch() throws Exception {

        // https://github.com/philterd/phileas/issues/460
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String ssn : List.of("123-45-6789", "123 45 6789", "123456789", "123\u201145\u20116789", "123-45\u20116789", "123-45-\n6789")) {
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is " + ssn + ".");
            Assertions.assertEquals(1, filtered.getSpans().size(), ssn);
            Assertions.assertEquals(ssn, filtered.getSpans().get(0).getText());
        }

        for (final String mismatched : List.of("123-456789", "12345-6789", "123 456789", "12345 6789", "123-45 6789", "123 45-6789")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the value is " + mismatched + ".").getSpans().size(), mismatched);
        }

    }

    @Test
    public void filterSsnZipPlus4NotMatched() throws Exception {

        // https://github.com/philterd/phileas/issues/460
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String zip : List.of("52168-1208", "02965-1837", "12345-6789")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "ships to " + zip + " today.").getSpans().size(), zip);
        }

    }

    @Test
    public void filterSsnRunWithMatchingSeparators() throws Exception {

        // https://github.com/philterd/phileas/issues/343 and https://github.com/philterd/phileas/issues/460
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssns are 123-45-6789123456789.");
        // One span per SSN in the run. https://github.com/philterd/phileas/issues/642
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertEquals("123-45-6789", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("123456789", filtered.getSpans().get(1).getText());

    }

    @Test
    public void filterSsnOneDigitToABox() throws Exception {

        // The SSN fields on Form 1040 are one digit to a box, so the text of a filled form reads
        // 5 1 2 4 8 7 3 2 9. https://github.com/philterd/phileas/issues/544
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "Your social security number 5 1 2 4 8 7 3 2 9 Spouse");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 28, 45, FilterType.SSN));
        Assertions.assertEquals("5 1 2 4 8 7 3 2 9", filtered.getSpans().get(0).getText());

        for (final String ssn : List.of("5\t1\t2\t4\t8\t7\t3\t2\t9", "5 1 2 4 8 7 3 2 9", "1 2 3 4 5 6 7 8 9")) {
            final Filtered spaced = filter.filter(contextService, getPolicy(), "context", PIECE, "ssn " + ssn + ".");
            Assertions.assertEquals(1, spaced.getSpans().size(), ssn);
            Assertions.assertEquals(ssn, spaced.getSpans().get(0).getText());
        }

    }

    @Test
    public void filterSsnOneDigitToABoxInGroups() throws Exception {

        // A form prints the boxes in groups of 3, 2, and 4, so the text can have a wider gap or a hyphen
        // between groups. https://github.com/philterd/phileas/issues/544
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String ssn : List.of("5 1 2  4 8  7 3 2 9", "5 1 2   4 8   7 3 2 9", "5 1 2 - 4 8 - 7 3 2 9", "5 1 2-4 8-7 3 2 9")) {
            final Filtered spaced = filter.filter(contextService, getPolicy(), "context", PIECE, "ssn " + ssn + ".");
            Assertions.assertEquals(1, spaced.getSpans().size(), ssn);
            Assertions.assertEquals(ssn, spaced.getSpans().get(0).getText());
        }

        // Not with a wider gap inside a group, or with a group of the wrong size, and the range checks still apply.
        for (final String input : List.of("5  1 2 4 8 7 3 2 9", "5 1 2 4  8 7 3 2 9", "5 1  2 4 8  7 3 2 9", "5 1 2  0 0  7 3 2 9",
                "6 6 6 - 4 8 - 7 3 2 9", "5 1 2    4 8    7 3 2 9", "5 1 2  4 8 - 7 3 2 9", "5 1 2 -4 8- 7 3 2 9")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "ssn " + input + ".").getSpans().size(), input);
        }

    }

    @Test
    public void filterSsnOneDigitToABoxInGroupsWithAHyphenSubstitute() throws Exception {

        // A form may print another dash than the ASCII hyphen between its groups of boxes, as Form W-7 prints an
        // en dash. https://github.com/philterd/phileas/issues/687
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String dash : List.of("\u00AD", "\u2010", "\u2011", "\u2012", "\u2013", "\u2014", "\u2015", "\u2212", "\uFE58", "\uFE63", "\uFF0D")) {
            for (final String gap : List.of(" " + dash + " ", dash)) {
                final String ssn = "5 1 2" + gap + "4 8" + gap + "7 3 2 9";
                final String name = String.format("U+%04X in '%s'", (int) dash.charAt(0), ssn);
                final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the number " + ssn + ".");
                Assertions.assertEquals(1, filtered.getSpans().size(), name);
                Assertions.assertEquals(ssn, filtered.getSpans().get(0).getText(), name);
                Assertions.assertEquals(0.75, filtered.getSpans().get(0).getConfidence(), 0.0001, name);
            }
        }

        // Both gaps must be the same, and the range checks and the limits on a longer run still apply.
        for (final String input : List.of("5 1 2 \u2013 4 8 - 7 3 2 9", "5 1 2 \u2013 4 8 7 3 2 9", "5 1 2 \u2013 4 8\u20137 3 2 9",
                "0 0 0 \u2013 4 8 \u2013 7 3 2 9", "6 6 6 \u2013 4 8 \u2013 7 3 2 9", "5 1 2 \u2013 0 0 \u2013 7 3 2 9",
                "5 1 2 \u2013 4 8 \u2013 0 0 0 0", "9 6 8 \u2013 8 7 \u2013 7 7 2 1", "5 1 2 \u2013 4 8 \u2013 7 3 2 9 1",
                "1 5 1 2 \u2013 4 8 \u2013 7 3 2 9", "5 1 2 \u2013 4 8 \u2013 7 3 2")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the values are " + input + " here.").getSpans().size(), input);
        }

    }

    @Test
    public void filterSsnOneDigitToABoxKeepsTheRangeChecks() throws Exception {

        // https://github.com/philterd/phileas/issues/544
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        // Area 000, area 666, group 00, serial 0000, and a value beginning with 9 (an ITIN).
        for (final String excluded : List.of("0 0 0 4 5 6 7 8 9", "6 6 6 4 5 6 7 8 9", "1 2 3 0 0 6 7 8 9", "1 2 3 4 5 0 0 0 0", "9 1 2 7 0 1 2 3 4")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "ssn " + excluded + ".").getSpans().size(), excluded);
        }

    }

    @Test
    public void filterSsnsSideBySideOneDigitToABox() throws Exception {

        // The dependents' SSNs on Form 1040 are side by side, and extract with one space between every digit.
        // https://github.com/philterd/phileas/issues/678
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());
        final List<String> ssns = List.of("5 1 2 4 8 7 3 2 9", "2 1 7 4 5 6 8 0 3", "0 1 0 0 1 0 0 0 1", "6 6 5 9 9 0 0 1 0");

        for (int count = 2; count <= 4; count++) {
            final List<String> expected = ssns.subList(0, count);
            final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "the values are " + String.join(" ", expected) + " here.");
            Assertions.assertEquals(expected, filtered.getSpans().stream().map(Span::getText).toList());
            for (int i = 0; i < count; i++) {
                Assertions.assertTrue(checkSpan(filtered.getSpans().get(i), 15 + 18 * i, 32 + 18 * i, FilterType.SSN));
                Assertions.assertEquals(0.70, filtered.getSpans().get(i).getConfidence(), 0.0001);
            }
        }

        // An ITIN among them is left to the ITIN filter.
        final Filtered mixed = filter.filter(contextService, getPolicy(), "context", PIECE, "5 1 2 4 8 7 3 2 9 9 1 2 7 0 1 2 3 4 2 1 7 4 5 6 8 0 3");
        Assertions.assertEquals(List.of("5 1 2 4 8 7 3 2 9", "2 1 7 4 5 6 8 0 3"), mixed.getSpans().stream().map(Span::getText).toList());

        // Only ITINs.
        Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "9 1 2 7 0 1 2 3 4 9 1 2 7 0 1 2 3 5").getSpans().size());

    }

    @Test
    public void filterSsnsSideBySideOnlyWhenTheWholeRunDivides() throws Exception {

        // https://github.com/philterd/phileas/issues/678
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());
        final String one = "5 1 2 4 8 7 3 2 9";
        final String two = one + " 2 1 7 4 5 6 8 0 3";

        for (final String input : List.of(
                // 10, 17, 19, 20, and 45 digits.
                one + " 1", two.substring(0, two.length() - 2), two + " 1", two + " 1 2", two + " " + two + " " + one,
                // One value in the run fails a check: area 000, area 666, group 00, or serial 0000.
                one + " 0 0 0 4 5 6 8 0 3", "6 6 6 4 5 6 8 0 3 " + one, one + " 2 1 7 0 0 6 8 0 3", one + " 2 1 7 4 5 0 0 0 0",
                // Touching a letter or digit, or a wider gap inside a value.
                "x" + two, two + "x", "1" + two, one + " 2 1 7  4 5 6 8 0 3")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the values are " + input + " here.").getSpans().size(), input);
        }

    }

    @Test
    public void filterSsnOneDigitToABoxNotPartOfALongerRun() throws Exception {

        // https://github.com/philterd/phileas/issues/544
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String input : List.of(
                "5 1 2 4 8 7 3 2",
                "5 1 2 4 8 7 3 2 9 1",
                "1 5 1 2 4 8 7 3 2 9",
                "5 1  2 4 8 7 3 2 9",
                "5 1 2 4 8 7 3 2 9a",
                "a5 1 2 4 8 7 3 2 9",
                "15 1 2 4 8 7 3 2 9")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the values are " + input + " here.").getSpans().size(), input);
        }

    }

    @Test
    public void filterSsnOneDigitToABoxHasALowerConfidence() throws Exception {

        // Any nine single digits written this way match, such as a row of scores, so the spaced form
        // starts at a lower confidence, which a strategy condition can tell apart from the other forms.
        // https://github.com/philterd/phileas/issues/544
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        Assertions.assertEquals(0.75, filter.filter(contextService, getPolicy(), "context", PIECE, "the number 5 1 2 4 8 7 3 2 9").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.90, filter.filter(contextService, getPolicy(), "context", PIECE, "the number 512-48-7329").getSpans().get(0).getConfidence(), 0.0001);

        // A contextual term raises both, and the spaced form stays below the others.
        Assertions.assertEquals(0.80, filter.filter(contextService, getPolicy(), "context", PIECE, "ssn 5 1 2 4 8 7 3 2 9").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.95, filter.filter(contextService, getPolicy(), "context", PIECE, "ssn 512-48-7329").getSpans().get(0).getConfidence(), 0.0001);

        final SsnFilterStrategy strategy = new SsnFilterStrategy();
        strategy.setConditions("confidence >= 0.9");

        final SsnFilter conditional = new SsnFilter(new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy))
                .withWindowSize(windowSize)
                .build());

        final List<Span> spans = conditional.filter(contextService, getPolicy(), "context", PIECE, "scores 1 2 3 4 5 6 7 8 9 and ssn 512-48-7329").getSpans();
        Assertions.assertEquals(2, spans.size());
        Assertions.assertFalse(spans.stream().filter(s -> s.getText().equals("1 2 3 4 5 6 7 8 9")).findFirst().orElseThrow().isApplied());
        Assertions.assertTrue(spans.stream().filter(s -> s.getText().equals("512-48-7329")).findFirst().orElseThrow().isApplied());

    }

    @Test
    public void filterSsnSpaceBeforeAHyphen() throws Exception {

        // OCR output often puts a space on both sides of a hyphen. https://github.com/philterd/phileas/issues/600
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "The number is 123 - 45 - 6789 today.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 29, FilterType.SSN));
        Assertions.assertEquals("123 - 45 - 6789", filtered.getSpans().get(0).getText());

        for (final String ssn : List.of("123 -45 -6789", "123\t-\t45\t-\t6789", "123 ‑ 45 ‑ 6789", "123 – 45 – 6789", "123 -\n45 - 6789")) {
            final Filtered spaced = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is " + ssn + ".");
            Assertions.assertEquals(1, spaced.getSpans().size(), ssn);
            Assertions.assertEquals(ssn, spaced.getSpans().get(0).getText());
        }

        // Both separators are still the same kind.
        for (final String mismatched : List.of("123 - 45 6789", "123 45 - 6789", "123 - 456789", "12345 - 6789")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, "the value is " + mismatched + ".").getSpans().size(), mismatched);
        }

    }

    @Test
    public void filterSsnDotSeparators() throws Exception {

        // https://github.com/philterd/phileas/issues/600
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "The number is 123.45.6789 today.");
        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 14, 25, FilterType.SSN));
        Assertions.assertEquals("123.45.6789", filtered.getSpans().get(0).getText());

        // A period that ends the sentence is not part of the SSN.
        final Filtered end = filter.filter(contextService, getPolicy(), "context", PIECE, "the ssn is 123.45.6789.");
        Assertions.assertEquals(1, end.getSpans().size());
        Assertions.assertEquals("123.45.6789", end.getSpans().get(0).getText());

        // Mixed separators, a ZIP+4, a version string, a decimal amount, a value inside a longer dotted
        // token, the range checks, a value beginning with 9 (an ITIN), and slashes.
        for (final String input : List.of("The number is 123.45-6789 today.", "The number is 123-45.6789 today.",
                "The number is 123.456789 today.", "The number is 12345.6789 today.", "The number is 123 45.6789 today.",
                "The number is 52168-1208 today.", "Running version 1.2.3 today.", "The total is 4567.89 today.",
                "Running version 10.123.45.6789 today.", "Running version 123.45.6789.10 today.",
                "The number is 000.45.6789 today.", "The number is 666.45.6789 today.", "The number is 123.00.6789 today.",
                "The number is 123.45.0000 today.", "The number is 912.70.1234 today.", "The number is 123/45/6789 today.")) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    // A dotted SSN has a lower confidence than the other forms, raised by a contextual term, so a strategy condition
    // can require a term near a dotted value. https://github.com/philterd/phileas/issues/600
    @Test
    public void filterSsnDottedConfidence() throws Exception {

        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        Assertions.assertEquals(0.70, filter.filter(contextService, getPolicy(), "context", PIECE, "The number is 123.45.6789 today.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.75, filter.filter(contextService, getPolicy(), "context", PIECE, "My ssn is 123.45.6789 today.").getSpans().get(0).getConfidence(), 0.0001);
        Assertions.assertEquals(0.90, filter.filter(contextService, getPolicy(), "context", PIECE, "The number is 123 - 45 - 6789 today.").getSpans().get(0).getConfidence(), 0.0001);

        final SsnFilterStrategy strategy = new SsnFilterStrategy();
        strategy.setConditions("confidence >= 0.75");

        final SsnFilter conditional = new SsnFilter(new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy))
                .withWindowSize(windowSize)
                .build());

        Assertions.assertFalse(conditional.filter(contextService, getPolicy(), "context", PIECE, "The number is 123.45.6789 today.").getSpans().get(0).isApplied());
        Assertions.assertTrue(conditional.filter(contextService, getPolicy(), "context", PIECE, "My ssn is 123.45.6789 today.").getSpans().get(0).isApplied());
        Assertions.assertTrue(conditional.filter(contextService, getPolicy(), "context", PIECE, "The number is 123-45-6789 today.").getSpans().get(0).isApplied());

    }

    @Test
    public void filterSsnRunUnpunctuatedIsOneSpanPerSsn() throws Exception {

        // https://github.com/philterd/phileas/issues/642
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "123456789456789012");
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 0, 9, FilterType.SSN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 9, 18, FilterType.SSN));
        Assertions.assertEquals("123456789", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("456789012", filtered.getSpans().get(1).getText());

    }

    @Test
    public void filterSsnRunMixedIsOneSpanPerSsn() throws Exception {

        // https://github.com/philterd/phileas/issues/642
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "123-45-6789456789012");
        Assertions.assertEquals(2, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 0, 11, FilterType.SSN));
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(1), 11, 20, FilterType.SSN));

    }

    @Test
    public void filterSsnRunOfEightIsEightSpans() throws Exception {

        // https://github.com/philterd/phileas/issues/642
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final String input = "123-45-6789".repeat(8);
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, input);
        Assertions.assertEquals(8, filtered.getSpans().size());
        for (int i = 0; i < 8; i++) {
            Assertions.assertTrue(checkSpan(filtered.getSpans().get(i), i * 11, (i + 1) * 11, FilterType.SSN));
        }

    }

    @Test
    public void filterSsnRunThatDoesNotDivideIntoSsnsIsUnchanged() throws Exception {

        // https://github.com/philterd/phileas/issues/642: only whole runs of SSNs are split. A run with
        // a partial SSN at its end matches nothing, as before, and no fragment of it is redacted alone.
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        for (final String input : List.of("123-45-67891", "123-45-6789123-45-678", "1234567891234", "12345678912345678",
                "123-45-6789".repeat(9))) {
            Assertions.assertEquals(0, filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans().size(), input);
        }

    }

    @Test
    public void filterSsnRunSplitsOnlyTheRun() throws Exception {

        // https://github.com/philterd/phileas/issues/642: an SSN on its own next to a run is still one span.
        final SsnFilter filter = new SsnFilter(getSsnFilterConfiguration());

        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "ssn 111-22-3333 and 123-45-6789456-78-9012.");
        Assertions.assertEquals(3, filtered.getSpans().size());
        Assertions.assertEquals("111-22-3333", filtered.getSpans().get(0).getText());
        Assertions.assertEquals("123-45-6789", filtered.getSpans().get(1).getText());
        Assertions.assertEquals("456-78-9012", filtered.getSpans().get(2).getText());

    }

}
