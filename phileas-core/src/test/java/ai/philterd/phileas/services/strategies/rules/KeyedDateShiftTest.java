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
package ai.philterd.phileas.services.strategies.rules;

import ai.philterd.phileas.model.filtering.FilterType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The keyed date shift's offset and normalization. The expected offsets were computed with Python's hmac module, apart
 * from this implementation, so an ETL job can reproduce them.
 */
class KeyedDateShiftTest {

    @ParameterizedTest
    @CsvSource(value = {
            "123456789|test-key|1|365|332",
            "234567890|test-key|1|365|-6",
            "MRN0042|test-key|30|90|58",
            "abc-123|another key|1|1|1",
            "123456789|test-key|1000000|2000000000|1252272543",
            "''|k|5|10|-6",
    }, delimiter = '|')
    void offsetsMatchAnIndependentImplementation(final String value, final String key, final int minDays,
                                                 final int maxDays, final long expected) {
        Assertions.assertEquals(expected, KeyedDateShift.offsetDays(value, key, minDays, maxDays));
    }

    @Test
    void offsetsStayInTheWindow() {
        for (int i = 0; i < 2000; i++) {
            final long offset = Math.abs(KeyedDateShift.offsetDays("value-" + i, "key", 10, 20));
            Assertions.assertTrue(offset >= 10 && offset <= 20, "offset " + offset);
        }
    }

    @Test
    void bothDirectionsOccur() {
        boolean forward = false;
        boolean back = false;
        for (int i = 0; i < 200; i++) {
            final long offset = KeyedDateShift.offsetDays("value-" + i, "key", 1, 365);
            forward |= offset > 0;
            back |= offset < 0;
        }
        Assertions.assertTrue(forward && back);
    }

    @Test
    void numbersKeepOnlyTheirDigits() {
        Assertions.assertEquals("123456789", KeyedDateShift.normalize("123-45-6789", FilterType.SSN, false));
        Assertions.assertEquals("123456789", KeyedDateShift.normalize("123 45 6789", FilterType.SSN, false));
        Assertions.assertEquals("912345678", KeyedDateShift.normalize("912-34-5678", FilterType.ITIN, false));
        Assertions.assertEquals("046454286", KeyedDateShift.normalize("046 454 286", FilterType.CANADA_SIN, false));
        // Full-width digits become ASCII under NFKC.
        Assertions.assertEquals("123456789", KeyedDateShift.normalize("１２３-４５-６７８９", FilterType.SSN, false));
    }

    @Test
    void anAccountNumberCannotIdentifyAPerson() {
        Assertions.assertFalse(KeyedDateShift.FILTERS.containsKey("financialAccount"));
    }

    @Test
    void recordNumbersAreUpperCasedWithoutSpacesOrHyphens() {
        Assertions.assertEquals("MRN0042", KeyedDateShift.normalize("mrn-00 42", FilterType.MEDICAL_RECORD_NUMBER, false));
        Assertions.assertEquals("1EG4TE5MK73", KeyedDateShift.normalize("1eg4-te5-mk73", FilterType.MBI, false));
        Assertions.assertEquals("X1234567", KeyedDateShift.normalize("x123 4567", FilterType.PASSPORT_NUMBER, false));
        Assertions.assertEquals("A.B", KeyedDateShift.normalize("a.b", FilterType.DRIVERS_LICENSE_NUMBER, false));
        Assertions.assertEquals("W123", KeyedDateShift.normalize("w-123", FilterType.HEALTH_PLAN_MEMBER_ID, false));
        Assertions.assertEquals("884122107", KeyedDateShift.normalize("8841-22 107", FilterType.FINANCIAL_ACCOUNT, false));
    }

    @Test
    void customIdentifiersAreTrimmedAndLowercasedOnlyWhenCaseInsensitive() {
        Assertions.assertEquals("Ab-12", KeyedDateShift.normalize(" Ab-12 ", FilterType.IDENTIFIER, false));
        Assertions.assertEquals("ab-12", KeyedDateShift.normalize(" Ab-12 ", FilterType.IDENTIFIER, true));
    }

}
