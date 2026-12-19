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
package ai.philterd.phileas.filters.cases;

import ai.philterd.phileas.model.filtering.FilterType;

import java.util.List;

/**
 * The values each filter is tested with, one per form the filter accepts. {@link FilterCaseTest} runs every
 * value through every context in {@link Contexts}, and {@link PatternCoverageTest} checks that every pattern of
 * a filter listed here matches at least one of its values.
 *
 * <p>To cover a filter: add a {@link FilterSpec} here with a value for each form it accepts, remove its policy
 * key from {@link PatternCoverageTest#NOT_YET_COVERED}, and run the tests. A value Phileas gets wrong today
 * goes in {@code filter-cases-known-failures.json} with an issue, not out of this list.
 *
 * <p>Add a value here for every regression found, so the input that broke stays tested.
 */
public final class FilterCases {

    private FilterCases() {
    }

    /**
     * A filter and the values it is tested with.
     * @param name The name used in case IDs, such as {@code tracking-number}.
     * @param policyKey The filter's key under {@code identifiers} in a policy, such as {@code trackingNumber}.
     * @param type The type every span for these values must have.
     * @param cue A contextual term of the filter, as it would appear in text.
     * @param forms The values, one per form.
     */
    public record FilterSpec(String name, String policyKey, FilterType type, String cue, List<Form> forms) {
    }

    /**
     * One form a filter accepts.
     * @param name The form's name, used in case IDs, such as {@code usps-printed-20}.
     * @param value An example value in that form.
     * @param cueRequired Whether the filter redacts this form only with a contextual term nearby. Without one,
     *                    the value is expected to be left alone.
     */
    public record Form(String name, String value, boolean cueRequired) {

        static Form of(final String name, final String value) {
            return new Form(name, value, false);
        }

        static Form needsCue(final String name, final String value) {
            return new Form(name, value, true);
        }

    }

    public static final List<FilterSpec> SPECS = List.of(

            new FilterSpec("tracking-number", "trackingNumber", FilterType.TRACKING_NUMBER, "tracking number", List.of(
                    Form.of("fedex-12", "771234567890"),
                    Form.of("fedex-15", "771234567890123"),
                    Form.of("fedex-20", "77123456789012345678"),
                    Form.of("fedex-22", "7712345678901234567890"),
                    Form.needsCue("fedex-printed", "7712 3456 7890"),
                    Form.of("ups-1z", "1Z9YF1280343418566"),
                    Form.needsCue("ups-printed", "1Z 9YF 128 03 4341 8566"),
                    Form.of("ups-t", "T1234567890"),
                    Form.of("ups-26", "12345678901234567890123456"),
                    Form.of("usps-22", "9400100000000000000000"),
                    Form.of("usps-24", "940010000000000000000000"),
                    // The input from issue #625, which stopped being redacted without a contextual term.
                    Form.of("usps-printed-20", "9400 1000 0000 0000 0000"),
                    Form.of("usps-printed-22", "9400 1000 0000 0000 0000 00"),
                    Form.of("usps-16", "7012345678901234"),
                    Form.of("usps-international", "EC123456789US"),
                    Form.of("usps-28", "1234567890123456789012345678"),
                    Form.of("usps-30", "123456789012345678901234567890"),
                    Form.of("usps-34", "1234567890123456789012345678901234")
            )),

            new FilterSpec("ssn", "ssn", FilterType.SSN, "SSN", List.of(
                    Form.of("hyphenated", "123-45-6789"),
                    Form.of("unseparated", "123456789"),
                    Form.of("spaced-groups", "123 45 6789"),
                    Form.of("en-dash", "123\u201345\u20136789"),
                    Form.of("digit-boxes", "1 2 3 4 5 6 7 8 9"),
                    Form.of("dotted", "123.45.6789")
            ))

    );

}
