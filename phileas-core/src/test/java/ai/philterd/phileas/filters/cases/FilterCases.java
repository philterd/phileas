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
     * @param options The filter's options in the policy, as a JSON object, such as {@code {"validate": true}}.
     *                A spec that sets options is a variant of the filter's spec with its defaults: it lists the
     *                values the options change, and {@link PatternCoverageTest} loads the filter with them.
     */
    public record FilterSpec(String name, String policyKey, FilterType type, String cue, List<Form> forms,
                             String options) {

        FilterSpec(final String name, final String policyKey, final FilterType type, final String cue,
                   final List<Form> forms) {
            this(name, policyKey, type, cue, forms, "{}");
        }

    }

    /**
     * One form a filter accepts.
     * @param name The form's name, used in case IDs, such as {@code usps-printed-20}.
     * @param value An example value in that form.
     * @param cueRequired Whether the filter redacts this form only with a contextual term nearby. Without one,
     *                    the value is expected to be left alone.
     * @param redacted Whether the value is one the filter redacts. A form that is not, such as digits split
     *                 across a line break without the hyphen a wrapped value needs, is expected to be left
     *                 alone in every context and does not count toward pattern coverage.
     * @param redactedPart The part of the value that is redacted, when it is not the whole value, such as a card
     *                     number inside a longer token. Null for the whole value.
     */
    public record Form(String name, String value, boolean cueRequired, boolean redacted, String redactedPart) {

        static Form of(final String name, final String value) {
            return new Form(name, value, false, true, null);
        }

        static Form needsCue(final String name, final String value) {
            return new Form(name, value, true, true, null);
        }

        static Form notRedacted(final String name, final String value) {
            return new Form(name, value, false, false, null);
        }

        static Form partly(final String name, final String value, final String redactedPart) {
            if (!value.contains(redactedPart)) {
                throw new IllegalArgumentException(redactedPart + " is not part of " + value);
            }
            return new Form(name, value, false, true, redactedPart);
        }

        /** The value's redacted part. */
        String expected() {
            return redactedPart == null ? value : redactedPart;
        }

    }

    /**
     * Text that looks like an identifier but is not one, which no filter may redact.
     * @param name The name used in case IDs, such as {@code decimal}.
     * @param text The sentence.
     */
    public record LookAlike(String name, String text) {
    }

    /**
     * Look-alikes every filter in {@link #SPECS} is run against. A value with the exact shape of an identifier, such
     * as nine digits for an SSN or five for a ZIP code, is redacted on purpose and does not belong here: only text
     * that no reading makes an identifier does.
     */
    public static final List<LookAlike> LOOK_ALIKES = List.of(
            new LookAlike("fiscal-quarter", "The FY2024Q3 report is due."),
            new LookAlike("part-number", "Part AB12C is in stock."),
            new LookAlike("letters-and-zip-digits", "Code CA90210 was entered."),
            new LookAlike("letters-and-year", "Batch DE2024 shipped."),
            new LookAlike("years", "It happened in 1999 and again in 2024."),
            new LookAlike("version", "Upgrade to version 2.4.1 today."),
            new LookAlike("decimal", "The ratio was 3.14159 overall."),
            new LookAlike("count", "He scored 35 points."),
            new LookAlike("chapter-and-page", "Chapter 12 begins on page 345."),
            new LookAlike("x-in-a-word", "Take the x-ray to radiology.")
    );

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
                    Form.of("digit-boxes-en-dash", "1 2 3 \u2013 4 5 \u2013 6 7 8 9"),
                    Form.partly("digit-boxes-side-by-side", "1 2 3 4 5 6 7 8 9 9 1 2 7 0 1 2 3 4", "1 2 3 4 5 6 7 8 9"),
                    Form.of("dotted", "123.45.6789"),
                    Form.of("wrapped", "123-\n45-6789"),
                    Form.of("wrapped-indented", "123-\n    45-6789"),
                    Form.notRedacted("split-without-hyphen", "123\n45 6789")
            )),

            new FilterSpec("age", "age", FilterType.AGE, "age", List.of(
                    Form.of("years-old", "35 years old"),
                    Form.of("age-number", "age 35"),
                    Form.of("hyphenated-year-old", "35-year-old"),
                    Form.of("slash-o", "35 y/o"),
                    Form.of("words-years-old", "thirty-five years old"),
                    Form.of("aged-words", "aged thirty-five"),
                    Form.of("aged-range", "aged 35 to 40"),
                    Form.of("ages-list", "ages 5, 7 and 9"),
                    Form.of("age-between", "age between 35 and 40")
            )),

            new FilterSpec("bank-routing-number", "bankRoutingNumber", FilterType.BANK_ROUTING_NUMBER, "routing number", List.of(
                    Form.of("aba", "011000015")
            )),

            new FilterSpec("bitcoin-address", "bitcoinAddress", FilterType.BITCOIN_ADDRESS, "bitcoin", List.of(
                    Form.of("p2pkh", "1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2"),
                    Form.of("p2sh", "3J98t1WpEZ73CNmQviecrnyiWrnqRhWNLy"),
                    Form.of("bech32", "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq")
            )),

            new FilterSpec("canada-sin", "canadaSin", FilterType.CANADA_SIN, "SIN", List.of(
                    Form.of("spaced-groups", "046 454 286"),
                    Form.of("hyphenated", "046-454-286"),
                    Form.of("unseparated", "046454286"),
                    Form.of("dotted", "046.454.286"),
                    Form.of("wrapped", "046-\n454-286"),
                    Form.notRedacted("split-without-hyphen", "046\n454 286")
            )),

            new FilterSpec("credit-card", "creditCard", FilterType.CREDIT_CARD, "credit card", List.of(
                    Form.of("visa-unseparated", "4111111111111111"),
                    Form.of("visa-spaced", "4111 1111 1111 1111"),
                    Form.of("visa-hyphenated", "4111-1111-1111-1111"),
                    Form.of("amex-unseparated", "378282246310005"),
                    Form.of("amex-spaced", "3782 822463 10005"),
                    Form.notRedacted("failing-luhn", "4111111111111112"),
                    Form.notRedacted("timestamp", "1609459200000"),
                    Form.notRedacted("inside-a-token", "ID4111111111111111")
            )),

            new FilterSpec("currency", "currency", FilterType.CURRENCY, "amount", List.of(
                    Form.of("dollar-sign", "$1,234.56"),
                    Form.of("symbol-after", "25\u20AC"),
                    Form.of("code-before", "USD 1,234.56"),
                    Form.of("ambiguous-code-before", "CHF 1,234.50"),
                    Form.of("code-after", "1,234.56 USD"),
                    Form.of("ambiguous-code-after", "1,234.50 CHF"),
                    Form.of("named", "250 Australian dollars")
            )),

            new FilterSpec("date", "date", FilterType.DATE, "date", List.of(
                    Form.of("day-month-comma-year", "3rd March, 2024"),
                    Form.of("day-month-year-hyphens", "3-Mar-2024"),
                    Form.of("day-month-year-slashes", "3/Mar/2024"),
                    Form.of("day-month-year-spaces", "3 Mar 2024"),
                    Form.of("day-month-year-dots", "3.Mar.2024"),
                    Form.of("month-day-comma-year", "March 3, 2024"),
                    Form.of("month-day-year", "March 3 2024"),
                    Form.of("month-day", "March 15"),
                    Form.of("month-year", "March 2024"),
                    Form.of("iso", "2024-03-15"),
                    Form.of("day-month-year-numeric-hyphens", "15-03-2024"),
                    Form.of("short-year-hyphens", "3-15-24"),
                    Form.of("month-year-hyphen", "03-2024"),
                    Form.of("month-abbreviation-ordinal", "Mar. 3rd, 2024"),
                    Form.of("year-first-slashes", "2024/03/15"),
                    Form.of("us-slashes", "03/15/2024"),
                    Form.of("short-year-slashes", "3/15/24"),
                    Form.of("month-year-slash", "3/2024"),
                    Form.of("year-first-spaces", "2024 03 15"),
                    Form.of("numeric-spaces", "03 15 2024"),
                    Form.of("short-year-spaces", "3 15 24"),
                    Form.of("month-year-space", "3 2024"),
                    Form.of("year-first-dots", "2024.03.15"),
                    Form.of("day-month-year-dots-numeric", "15.03.2024"),
                    Form.of("short-year-dots", "3.15.24"),
                    Form.of("month-day-ordinal-year", "March 15th, 2024"),
                    Form.of("impossible-day", "02/30/2024")
            )),

            new FilterSpec("dea-number", "deaNumber", FilterType.DEA_NUMBER, "DEA", List.of(
                    Form.of("two-letters", "AB1234563"),
                    Form.of("letter-nine", "A91234563")
            )),

            new FilterSpec("device-identifier", "deviceIdentifier", FilterType.DEVICE_IDENTIFIER, "serial number", List.of(
                    Form.of("gs1-udi", "(01)00012345678905"),
                    Form.of("hibcc-udi", "+H123ABC01C"),
                    Form.needsCue("serial-number", "SN8842X7")
            )),

            new FilterSpec("drivers-license", "driversLicense", FilterType.DRIVERS_LICENSE_NUMBER, "driver's license", List.of(
                    Form.of("letter-12-digits", "A123456789012"),
                    Form.of("letter-11-digits", "A12345678901"),
                    Form.needsCue("digits-7", "1234567"),
                    Form.needsCue("digits-8", "12345678"),
                    Form.needsCue("digits-9", "123456789"),
                    Form.needsCue("digits-10", "1234567890"),
                    Form.needsCue("digits-13", "1234567890123"),
                    Form.needsCue("digits-leading-zero", "01234567"),
                    Form.needsCue("digits-leading-nine", "91234567"),
                    Form.needsCue("digits-spaced", "12 345 678"),
                    Form.needsCue("digits-6-3", "123456-789"),
                    Form.needsCue("digits-3-3-3", "123-456-789"),
                    Form.needsCue("digits-4-2-4", "1234-56-7890"),
                    Form.needsCue("digits-2-7", "12-3456789"),
                    Form.of("florida", "A123-456-78-901"),
                    Form.of("two-letters-6-digits", "AB123456"),
                    Form.needsCue("letter-5-digits", "A12345"),
                    Form.needsCue("letter-4-digits", "A1234"),
                    Form.of("idaho", "AB123456C"),
                    Form.of("california", "A1234567"),
                    Form.of("kansas", "K12-34-5678"),
                    Form.of("massachusetts", "S123456789"),
                    Form.of("new-jersey", "A1234-56789-01234"),
                    Form.of("iowa", "123AB4567"),
                    Form.of("vermont", "1234567A"),
                    Form.of("new-hampshire", "12ABC34567"),
                    Form.of("maryland", "A-123-456-789-012"),
                    Form.of("virginia", "A12-34-5678"),
                    Form.of("north-dakota", "ABC123456"),
                    Form.of("north-dakota-hyphenated", "ABC-12-3456"),
                    Form.of("letter-8-digits", "A12345678"),
                    Form.of("maine", "1234567X"),
                    Form.of("wisconsin", "A1234567890123"),
                    Form.of("letter-9-digits", "A123456789"),
                    Form.of("kentucky", "A12-345-678"),
                    Form.needsCue("letter-6-digits", "A123456")
            )),

            new FilterSpec("ein", "ein", FilterType.EIN, "EIN", List.of(
                    Form.of("hyphenated", "12-3456789"),
                    Form.of("dotted", "12.3456789"),
                    Form.of("wrapped", "12-\n3456789"),
                    Form.of("unissued-prefix", "07-1234567"),
                    Form.notRedacted("split-without-hyphen", "12\n3456789")
            )),

            new FilterSpec("email-address", "emailAddress", FilterType.EMAIL_ADDRESS, "email", List.of(
                    Form.of("simple", "jane.doe@example.com"),
                    Form.of("plus-tag", "jane+news@example.co.uk"),
                    Form.of("subdomain", "j_doe@mail.example.org")
            )),

            new FilterSpec("financial-account", "financialAccount", FilterType.FINANCIAL_ACCOUNT, "account", List.of(
                    Form.needsCue("unseparated", "884122107"),
                    Form.needsCue("hyphenated", "8841-22107"),
                    Form.needsCue("spaced-groups", "8841 22107")
            )),

            new FilterSpec("health-plan-member-id", "healthPlanMemberId", FilterType.HEALTH_PLAN_MEMBER_ID, "member ID", List.of(
                    Form.needsCue("alphanumeric", "XQZ884512903")
            )),

            new FilterSpec("iban-code", "ibanCode", FilterType.IBAN_CODE, "IBAN", List.of(
                    Form.of("germany", "DE89370400440532013000"),
                    Form.of("germany-grouped", "DE89 3704 0044 0532 0130 00"),
                    Form.of("germany-grouped-wrapped", "DE89 3704 0044\n0532 0130 00"),
                    Form.of("united-kingdom", "GB82WEST12345698765432"),
                    Form.notRedacted("failing-checksum", "DE89370400440532013001")
            )),

            new FilterSpec("ip-address", "ipAddress", FilterType.IP_ADDRESS, "IP address", List.of(
                    Form.of("ipv4", "192.168.1.10"),
                    Form.of("ipv6-full", "2001:0db8:85a3:0000:0000:8a2e:0370:7334"),
                    Form.of("ipv6-compressed", "2001:db8::8a2e:370:7334")
            )),

            new FilterSpec("itin", "itin", FilterType.ITIN, "ITIN", List.of(
                    Form.of("hyphenated", "912-70-1234"),
                    Form.of("spaced-groups", "912 70 1234"),
                    Form.of("unseparated", "912701234"),
                    Form.of("digit-boxes", "9 1 2 7 0 1 2 3 4"),
                    Form.of("digit-boxes-en-dash", "9 1 2 \u2013 7 0 \u2013 1 2 3 4"),
                    Form.partly("digit-boxes-side-by-side", "1 2 3 4 5 6 7 8 9 9 1 2 7 0 1 2 3 4", "9 1 2 7 0 1 2 3 4"),
                    Form.of("dotted", "912.70.1234"),
                    Form.of("wrapped", "912-\n70-1234"),
                    Form.of("unissued-range", "912-45-1234"),
                    Form.notRedacted("split-without-hyphen", "912\n70 1234")
            )),

            new FilterSpec("mac-address", "macAddress", FilterType.MAC_ADDRESS, "MAC", List.of(
                    Form.of("colons", "00:1A:2B:3C:4D:5E"),
                    Form.of("hyphens", "00-1A-2B-3C-4D-5E"),
                    Form.of("eui-64", "00:1A:2B:FF:FE:3C:4D:5E"),
                    Form.needsCue("cisco", "001a.2b3c.4d5e"),
                    Form.needsCue("unseparated", "001A2B3C4D5E")
            )),

            new FilterSpec("mbi", "mbi", FilterType.MBI, "MBI", List.of(
                    Form.of("hyphenated", "1EG4-TE5-MK73"),
                    Form.of("unseparated", "1EG4TE5MK73")
            )),

            new FilterSpec("medical-record-number", "medicalRecordNumber", FilterType.MEDICAL_RECORD_NUMBER, "MRN", List.of(
                    Form.needsCue("alphanumeric", "MR4471902")
            )),

            new FilterSpec("npi", "npi", FilterType.NPI, "NPI", List.of(
                    Form.of("ten-digits", "1234567893")
            )),

            new FilterSpec("passport-number", "passportNumber", FilterType.PASSPORT_NUMBER, "passport", passportForms()),

            new FilterSpec("phone-number", "phoneNumber", FilterType.PHONE_NUMBER, "phone", List.of(
                    Form.of("parenthesized-area-code", "(555) 123-4567"),
                    Form.of("hyphenated", "555-123-4567"),
                    Form.of("dotted", "555.123.4567"),
                    Form.of("country-code-spaced", "+1 555 123 4567"),
                    Form.of("toll-free", "1-800-555-0199"),
                    Form.of("united-kingdom", "+44 20 7946 0958")
            )),

            new FilterSpec("phone-number-extension", "phoneNumberExtension", FilterType.PHONE_NUMBER_EXTENSION, "phone", List.of(
                    Form.of("x-digits", "x1234"),
                    Form.of("ext", "ext. 1234"),
                    Form.of("ext-colon", "Ext.: 1234"),
                    Form.of("ext-number-sign", "ext#1234"),
                    Form.of("extn", "extn. 1234"),
                    Form.of("extension", "extension: 1234"),
                    Form.notRedacted("dose", "2 x 500 mg")
            )),

            new FilterSpec("street-address", "streetAddress", FilterType.STREET_ADDRESS, "address", List.of(
                    Form.of("number-street", "123 Main Street"),
                    Form.of("abbreviated-suffix", "4567 Oak Ave"),
                    Form.of("directional", "1600 North Elm Road"),
                    Form.of("po-box", "PO Box 1234"),
                    Form.of("po-box-dotted", "P.O. Box 1234"),
                    Form.of("post-office-box", "Post Office Box 12")
            )),

            new FilterSpec("url", "url", FilterType.URL, "website", List.of(
                    Form.of("https", "https://www.example.com/account/settings"),
                    Form.of("www", "www.example.com"),
                    Form.of("ipv4-host", "http://192.168.1.1:8080/admin"),
                    Form.of("ipv6-host", "http://[2001:db8::1]/status"),
                    Form.notRedacted("bare-domain", "example.com")
            )),

            new FilterSpec("vin", "vin", FilterType.VIN, "VIN", List.of(
                    Form.of("seventeen-characters", "1HGCM82633A004352")
            )),

            new FilterSpec("zip-code", "zipCode", FilterType.ZIP_CODE, "ZIP", List.of(
                    Form.of("five-digit", "90210"),
                    Form.of("zip-plus-four", "10001-1234"),
                    Form.of("zip-plus-four-unseparated", "100011234"),
                    Form.of("nonexistent", "00001")
            )),

            // Variants: the same filters with options that change what they accept.

            new FilterSpec("tracking-number-spaced", "trackingNumber", FilterType.TRACKING_NUMBER, "tracking number", List.of(
                    Form.of("fedex-12", "771234567890"),
                    Form.of("fedex-15-grouped", "7712 3456 7890 123"),
                    Form.of("ups-1z-irregular", "1Z 9YF1 2803 4341 8566")
            ), "{\"allowSpaces\": true}"),

            new FilterSpec("tracking-number-no-ups", "trackingNumber", FilterType.TRACKING_NUMBER, "tracking number", List.of(
                    Form.of("fedex-12", "771234567890"),
                    Form.notRedacted("ups-1z", "1Z9YF1280343418566")
            ), "{\"ups\": false}"),

            new FilterSpec("tracking-number-no-fedex", "trackingNumber", FilterType.TRACKING_NUMBER, "tracking number", List.of(
                    Form.of("ups-1z", "1Z9YF1280343418566"),
                    Form.notRedacted("fedex-12", "771234567890")
            ), "{\"fedex\": false}"),

            new FilterSpec("tracking-number-no-usps", "trackingNumber", FilterType.TRACKING_NUMBER, "tracking number", List.of(
                    Form.of("ups-1z", "1Z9YF1280343418566"),
                    Form.notRedacted("usps-international", "EC123456789US")
            ), "{\"usps\": false}"),

            new FilterSpec("credit-card-no-luhn", "creditCard", FilterType.CREDIT_CARD, "credit card", List.of(
                    Form.of("failing-luhn", "4111111111111112"),
                    Form.of("timestamp", "1609459200000")
            ), "{\"onlyValidCreditCardNumbers\": false}"),

            new FilterSpec("credit-card-ignore-timestamps", "creditCard", FilterType.CREDIT_CARD, "credit card", List.of(
                    Form.of("failing-luhn", "4111111111111112"),
                    Form.notRedacted("timestamp", "1609459200000")
            ), "{\"onlyValidCreditCardNumbers\": false, \"ignoreWhenInUnixTimestamp\": true}"),

            new FilterSpec("credit-card-inside-tokens", "creditCard", FilterType.CREDIT_CARD, "credit card", List.of(
                    Form.of("visa-spaced", "4111 1111 1111 1111"),
                    Form.partly("inside-a-token", "ID4111111111111111", "4111111111111111")
            ), "{\"onlyWordBoundaries\": false}"),

            new FilterSpec("date-only-valid", "date", FilterType.DATE, "date", List.of(
                    Form.of("us-slashes", "02/28/2024"),
                    Form.notRedacted("impossible-day", "02/30/2024")
            ), "{\"onlyValidDates\": true}"),

            new FilterSpec("email-address-loose", "emailAddress", FilterType.EMAIL_ADDRESS, "email", List.of(
                    Form.of("simple", "jane.doe@example.com"),
                    Form.of("subdomain", "j_doe@mail.example.org")
            ), "{\"onlyStrictMatches\": false}"),

            new FilterSpec("email-address-valid-tlds", "emailAddress", FilterType.EMAIL_ADDRESS, "email", List.of(
                    Form.of("simple", "jane.doe@example.com"),
                    Form.notRedacted("unknown-tld", "jane.doe@example.notatld")
            ), "{\"onlyValidTLDs\": true}"),

            new FilterSpec("iban-code-unvalidated", "ibanCode", FilterType.IBAN_CODE, "IBAN", List.of(
                    Form.of("failing-checksum", "DE89370400440532013001")
            ), "{\"onlyValidIBANCodes\": false}"),

            new FilterSpec("iban-code-compact-only", "ibanCode", FilterType.IBAN_CODE, "IBAN", List.of(
                    Form.of("germany", "DE89370400440532013000"),
                    Form.notRedacted("germany-grouped", "DE89 3704 0044 0532 0130 00")
            ), "{\"allowSpaces\": false}"),

            new FilterSpec("ein-valid-prefixes", "ein", FilterType.EIN, "EIN", List.of(
                    Form.of("hyphenated", "12-3456789"),
                    Form.notRedacted("unissued-prefix", "07-1234567")
            ), "{\"onlyValidPrefixes\": true}"),

            new FilterSpec("canada-sin-valid-prefixes", "canadaSin", FilterType.CANADA_SIN, "SIN", List.of(
                    Form.of("hyphenated", "130-692-544"),
                    Form.notRedacted("prefix-zero", "046-454-286")
            ), "{\"onlyValidPrefixes\": true}"),

            new FilterSpec("itin-valid-ranges", "itin", FilterType.ITIN, "ITIN", List.of(
                    Form.of("hyphenated", "912-70-1234"),
                    Form.notRedacted("unissued-range", "912-45-1234")
            ), "{\"onlyValidRanges\": true}"),

            new FilterSpec("url-bare-domains", "url", FilterType.URL, "website", List.of(
                    Form.of("https", "https://www.example.com/account/settings"),
                    Form.of("bare-domain", "example.com")
            ), "{\"requireHttpWwwPrefix\": false}"),

            new FilterSpec("zip-code-delimited", "zipCode", FilterType.ZIP_CODE, "ZIP", List.of(
                    Form.of("five-digit", "90210"),
                    Form.of("zip-plus-four", "10001-1234"),
                    Form.notRedacted("zip-plus-four-unseparated", "100011234")
            ), "{\"requireDelimiter\": true}"),

            new FilterSpec("zip-code-validated", "zipCode", FilterType.ZIP_CODE, "ZIP", List.of(
                    Form.of("five-digit", "90210"),
                    Form.notRedacted("nonexistent", "00001")
            ), "{\"validate\": true}"),

            new FilterSpec("phone-number-united-kingdom", "phoneNumber", FilterType.PHONE_NUMBER, "phone", List.of(
                    Form.of("national", "020 7946 0958")
            ), "{\"region\": [\"GB\"]}")

    );

    /**
     * US passport numbers: the prefix forms, which need a cue word, the next generation form, and nine digits.
     * The prefix values have a letter, since nine digits is its own form that needs no cue word.
     */
    private static List<Form> passportForms() {

        final List<Form> forms = new java.util.ArrayList<>();
        for (final String prefix : List.of("01", "02", "03", "04", "05", "06", "07", "08", "09", "10", "11", "12",
                "13", "14", "15", "16", "17", "20", "21", "30", "40", "50", "60", "80", "90")) {
            forms.add(Form.needsCue("prefix-" + prefix, prefix + "A44719"));
        }
        forms.add(Form.needsCue("next-generation", "A12345678"));
        forms.add(Form.of("nine-digits", "123456789"));
        return forms;

    }

}
