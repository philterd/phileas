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
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.DeviceIdentifierFilter;
import ai.philterd.phileas.services.filters.regex.DriversLicenseFilter;
import ai.philterd.phileas.services.filters.regex.HealthPlanMemberIdFilter;
import ai.philterd.phileas.services.filters.regex.MedicalRecordNumberFilter;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.DeviceIdentifierFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.DriversLicenseFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.HealthPlanMemberIdFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.MedicalRecordNumberFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;

/**
 * Which values after a cue word a filter keeps: a list of values in one shape after a cue word, but not a value in
 * another shape joined to the list only by spaces, "and", "or", "&", a comma, or a semicolon, and not the end of another
 * identifier joined to a license number's digits by a hyphen.
 * See issue #657. All values in these tests are invented.
 */
class ValueAfterCueWordTest extends AbstractFilterTest {

    // The default span.window.size, so the examples read as they do in the docs.
    private static final int WINDOW_SIZE = 5;

    private FilterConfiguration configuration(final AbstractFilterStrategy strategy) {
        return new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(strategy))
                .withWindowSize(WINDOW_SIZE)
                .build();
    }

    private List<Span> mrnSpans(final String text) throws Exception {
        return new MedicalRecordNumberFilter(configuration(new MedicalRecordNumberFilterStrategy()))
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private List<Span> memberIdSpans(final String text) throws Exception {
        return new HealthPlanMemberIdFilter(configuration(new HealthPlanMemberIdFilterStrategy()))
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private List<Span> serialNumberSpans(final String text) throws Exception {
        return new DeviceIdentifierFilter(configuration(new DeviceIdentifierFilterStrategy()))
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    private List<Span> licenseSpans(final String text) throws Exception {
        return new DriversLicenseFilter(configuration(new DriversLicenseFilterStrategy()))
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans();
    }

    /** Checks that the spans are exactly the given values, in order, with the given type. */
    private static void assertSpans(final String text, final List<Span> spans, final FilterType type,
                                    final String... values) {

        Assertions.assertEquals(values.length, spans.size(), "spans in \"" + text + "\": " + spans);
        int from = 0;
        for (int i = 0; i < values.length; i++) {
            final int start = text.indexOf(values[i], from);
            final Span span = spans.get(i);
            Assertions.assertEquals(start, span.getCharacterStart(), values[i] + " in \"" + text + "\"");
            Assertions.assertEquals(start + values[i].length(), span.getCharacterEnd(), values[i] + " in \"" + text + "\"");
            Assertions.assertEquals(type, span.getFilterType());
            from = start + values[i].length();
        }

    }

    @Test
    void aListOfValuesInOneShapeAfterACueWordIsKept() throws Exception {
        final String text = "MRN 00482913, 00482914 are on file.";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "00482913", "00482914");
    }

    @Test
    void aListSeparatedBySemicolonsInOneShapeIsKept() throws Exception {
        final String text = "MRN 00482913; 00482914; 00482915";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "00482913", "00482914", "00482915");
    }

    @Test
    void valuesOfOneKindThatDifferInLengthShareAShape() throws Exception {
        final String text = "MRN 482913 and 1048291 are on file.";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "482913", "1048291");
    }

    @Test
    void theValueRightAfterTheCueWordSetsTheShapeOfTheList() throws Exception {
        final String mrn = "MRN AB-1234 and 00482913";
        assertSpans(mrn, mrnSpans(mrn), FilterType.MEDICAL_RECORD_NUMBER, "AB-1234");
        final String memberId = "Member ID AB-1234 and 778899";
        assertSpans(memberId, memberIdSpans(memberId), FilterType.HEALTH_PLAN_MEMBER_ID, "AB-1234");
        final String serialNumber = "S/N AB-1234 and 4X2-0091";
        assertSpans(serialNumber, serialNumberSpans(serialNumber), FilterType.DEVICE_IDENTIFIER, "AB-1234");
    }

    @Test
    void aValueAfterADroppedOneIsComparedWithTheLastKept() throws Exception {
        final String text = "MRN 00482913, AB-1234, 00482914";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "00482913", "00482914");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " and ", " or ", " & ", ", ", ", and ", " AND ", "; ", ";"})
    void aValueInAnotherShapeInAListIsNotKept(final String separator) throws Exception {
        final String text = "MRN MR4471902" + separator + "AB-1234 are on file.";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "MR4471902");
    }

    @Test
    void aValueInAnotherShapeAfterItsOwnLabelIsKept() throws Exception {
        // The label may name a value no filter in the policy detects, so the value is still redacted.
        final String text = "MRN MR4471902, chart AB-1234";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "MR4471902", "AB-1234");
    }

    @Test
    void aMemberIdInAnotherShapeAfterItsOwnLabelIsKept() throws Exception {
        final String text = "Member ID XQZ884512903, plan AB-1234";
        assertSpans(text, memberIdSpans(text), FilterType.HEALTH_PLAN_MEMBER_ID, "XQZ884512903", "AB-1234");
    }

    @Test
    void aSerialNumberInAnotherShapeAfterItsOwnLabelIsKept() throws Exception {
        final String text = "Serial number SN8842X7, part AB-1234";
        assertSpans(text, serialNumberSpans(text), FilterType.DEVICE_IDENTIFIER, "SN8842X7", "AB-1234");
    }

    @ParameterizedTest
    @ValueSource(strings = {" band ", " ordered ", " andor ", " sand "})
    void aWordThatOnlyContainsASeparatorIsNotOne(final String gap) throws Exception {
        final String text = "MRN MR4471902" + gap + "AB-1234";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "MR4471902", "AB-1234");
    }

    @Test
    void aLongGapBetweenTwoValuesIsCheckedQuickly() {
        // Spaces do not count toward the window, so the gap between two values of one cue word can be any length. The
        // separator check must fail on it in linear time, not try every way of splitting the spaces.
        final String text = "MRN 00482913" + " ".repeat(100_000) + "x 00482914";
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(2), () -> mrnSpans(text));
    }

    @Test
    void eachCueWordSetsTheShapeOfTheValuesAfterIt() throws Exception {
        final String text = "MRN 00482913; MRN AB123456.";
        assertSpans(text, mrnSpans(text), FilterType.MEDICAL_RECORD_NUMBER, "00482913", "AB123456");
    }

    @Test
    void theShapeRuleAppliesToHealthPlanMemberIds() throws Exception {
        final String text = "Values member ID XQZ884512903 and AB-1234 are on file.";
        assertSpans(text, memberIdSpans(text), FilterType.HEALTH_PLAN_MEMBER_ID, "XQZ884512903");
    }

    @Test
    void theShapeRuleAppliesToSerialNumbers() throws Exception {
        final String text = "Values serial number SN8842X7 and AB-1234 are on file.";
        assertSpans(text, serialNumberSpans(text), FilterType.DEVICE_IDENTIFIER, "SN8842X7");
    }

    @Test
    void aListOfSerialNumbersInOneShapeIsKept() throws Exception {
        final String text = "S/N 4X2-0091, 4X2-0092";
        assertSpans(text, serialNumberSpans(text), FilterType.DEVICE_IDENTIFIER, "4X2-0091", "4X2-0092");
    }

    @Test
    void aListOfMemberIdsInOneShapeIsKept() throws Exception {
        final String text = "Member ID: 778899 and 112233";
        assertSpans(text, memberIdSpans(text), FilterType.HEALTH_PLAN_MEMBER_ID, "778899", "112233");
    }

    @Test
    void theDigitsOfAHyphenatedTokenAreNotALicenseNumber() throws Exception {
        final String text = "Values driver's license 1234567 and AB-1234 are on file.";
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER, "1234567");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Driver's license TX-12345678          | 12345678",          // A state code before the number.
            "Driver's license ID-1234567           | 1234567",           // A label before the number.
            "Driver's license F255-921-50-094-0    | F255-921-50-094",   // Florida, with its check digit after it.
            "Driver's license D1234567-1           | D1234567",          // A letter, so no contextual term is needed.
            "Driver's license 12345678-9           | 12345678",          // Digits after the number, not before it.
    })
    void aLicenseNumberNextToAHyphenIsStillFound(final String text, final String value) throws Exception {
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER, value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"dl-1234567", "Dl-1234567", "dln-1234567", "tx-1234567", "CA-1234567", "ny-1234567",
            "PR-1234567", "id-1234567", "No-1234567", "nr-1234567", "NUM-1234567"})
    void aLabelBeforeTheNumberCountsInAnyCase(final String value) throws Exception {
        final String text = "Driver's license " + value;
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER, "1234567");
    }

    @ParameterizedTest
    @ValueSource(strings = {"XY-1234567", "A1-1234567", "AB\u20101234567", "AB\u20111234567", "AB\uFF0D1234567"})
    void aNumberJoinedToAnotherWordByAnyJoiningHyphenIsNotALicenseNumber(final String value) throws Exception {
        final String text = "Driver's license on file. Part " + value + ".";
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"S530-4567-8901", "S530-4567-8901-2345"})
    void everyGroupOfALicensePrintedWithHyphensIsFound(final String value) throws Exception {
        // Illinois prints its numbers in groups. No pattern matches the whole number, so each group is
        // its own match, and the groups after the first follow a match of this filter, not another identifier.
        final String text = "Driver's license " + value;
        final List<Span> spans = licenseSpans(text);
        final int start = text.indexOf(value);
        Assertions.assertEquals(start, spans.stream().mapToInt(Span::getCharacterStart).min().orElse(-1), spans.toString());
        Assertions.assertEquals(start + value.length(), spans.stream().mapToInt(Span::getCharacterEnd).max().orElse(-1), spans.toString());
        for(final String group : value.split("-")) {
            final int groupStart = start + value.indexOf(group);
            Assertions.assertTrue(spans.stream().anyMatch(span -> span.getCharacterStart() <= groupStart
                    && span.getCharacterEnd() >= groupStart + group.length()), group + " in " + spans);
        }
    }

    @Test
    void aLowercaseDlJoinedToTheNumberIsNotAContextualTerm() throws Exception {
        // Lowercase "dl" is the deciliter unit, so with no other contextual term the number is not identified.
        final String text = "On file: dl-1234567";
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER);
    }

    @Test
    void bothEndsOfARangeOfLicenseNumbersAreFound() throws Exception {
        final String text = "license numbers 1234567-1234569";
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER, "1234567", "1234569");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DL-1234567", "Lic-1234567", "License-1234567"})
    void aLicenseNumberJoinedToItsLabelIsStillFound(final String value) throws Exception {
        // The hyphen rule keeps a number joined to the filter's own contextual term. A separate term is also in the
        // window; a joined term alone is enough since issue #664, which DriversLicenseJoinedTermTest covers.
        final String text = "Driver's license: " + value + ".";
        assertSpans(text, licenseSpans(text), FilterType.DRIVERS_LICENSE_NUMBER, "1234567");
    }

}
