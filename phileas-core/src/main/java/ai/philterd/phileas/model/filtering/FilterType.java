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
package ai.philterd.phileas.model.filtering;

// Philter Diffuse keeps a copy of these type names (PHILTER_PII_TYPES in philterd/philter-diffuse's
// main.py) to warn about misspelled --pii-types. Add a new type there too. Keep a removed type there
// while a supported Philter release still uses a Phileas version that has it.

/**
 * A filter type.
 */
public enum FilterType {

    AGE("age", true),
    BANK_ROUTING_NUMBER("bank-routing-number", true),
    BITCOIN_ADDRESS("bitcoin-address", true),
    CANADA_SIN("canada-sin", true),
    CURRENCY("currency", true),
    CREDIT_CARD("credit-card", true),
    DRIVERS_LICENSE_NUMBER("drivers-license-number", true),
    EIN("ein", true),
    LOCATION_CITY("city", false),
    LOCATION_STATE("state", false),
    LOCATION_COUNTY("county", false),
    DATE("date", true),
    DEA_NUMBER("dea-number", true),
    DEVICE_IDENTIFIER("device-identifier", true),
    EMAIL_ADDRESS("email-address", true),
    FINANCIAL_ACCOUNT("financial-account", true),
    FIRST_NAME("first-name", false),
    HEALTH_PLAN_MEMBER_ID("health-plan-member-id", true),
    HOSPITAL("hospital", false),
    IBAN_CODE("iban-code", true),
    IDENTIFIER("id", true),
    IP_ADDRESS("ip-address", true),
    ITIN("itin", true),
    MAC_ADDRESS("mac-address", true),
    MBI("mbi", true),
    MEDICAL_RECORD_NUMBER("medical-record-number", true),
    NPI("npi", true),
    PASSPORT_NUMBER("passport-number", true),
    PH_EYE("pheye", false),
    PHONE_NUMBER("phone-number", true),
    PHONE_NUMBER_EXTENSION("phone-number-extension", true),
    SECTION("section", true),
    SSN("ssn", true),
    STREET_ADDRESS("street-address", true),
    SURNAME("surname", false),
    TRACKING_NUMBER("tracking-number", true),
    URL("url", true),
    VIN("vin", true),
    ZIP_CODE("zip-code", true),
    CUSTOM_DICTIONARY("custom-dictionary", false),

    // These are not natively identified by Phileas.
    PERSON("person", false),
    OTHER("other", false);

    private final String type;
    private final boolean deterministic;

    FilterType(String type, boolean deterministic) {
        this.type = type;
        this.deterministic = deterministic;
    }

    public String getType() {
        return type;
    }

    public boolean isDeterministic() {
        return deterministic;
    }

    @Override
    public String toString() {
        return type;
    }

}
