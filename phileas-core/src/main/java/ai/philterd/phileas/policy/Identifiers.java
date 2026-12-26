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
package ai.philterd.phileas.policy;

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.policy.filters.AbstractFilter;
import ai.philterd.phileas.policy.filters.Age;
import ai.philterd.phileas.policy.filters.BankRoutingNumber;
import ai.philterd.phileas.policy.filters.BitcoinAddress;
import ai.philterd.phileas.policy.filters.CanadaSin;
import ai.philterd.phileas.policy.filters.City;
import ai.philterd.phileas.policy.filters.County;
import ai.philterd.phileas.policy.filters.CreditCard;
import ai.philterd.phileas.policy.filters.Currency;
import ai.philterd.phileas.policy.filters.CustomDictionary;
import ai.philterd.phileas.policy.filters.Date;
import ai.philterd.phileas.policy.filters.DriversLicense;
import ai.philterd.phileas.policy.filters.Ein;
import ai.philterd.phileas.policy.filters.EmailAddress;
import ai.philterd.phileas.policy.filters.FinancialAccount;
import ai.philterd.phileas.policy.filters.FirstName;
import ai.philterd.phileas.policy.filters.Hospital;
import ai.philterd.phileas.policy.filters.IbanCode;
import ai.philterd.phileas.policy.filters.Identifier;
import ai.philterd.phileas.policy.filters.IpAddress;
import ai.philterd.phileas.policy.filters.Itin;
import ai.philterd.phileas.policy.filters.Npi;
import ai.philterd.phileas.policy.filters.DeaNumber;
import ai.philterd.phileas.policy.filters.Mbi;
import ai.philterd.phileas.policy.filters.HealthPlanMemberId;
import ai.philterd.phileas.policy.filters.MedicalRecordNumber;
import ai.philterd.phileas.policy.filters.DeviceIdentifier;
import ai.philterd.phileas.policy.filters.MacAddress;
import ai.philterd.phileas.policy.filters.PassportNumber;
import ai.philterd.phileas.policy.filters.PhEye;
import ai.philterd.phileas.policy.filters.PhoneNumber;
import ai.philterd.phileas.policy.filters.PhoneNumberExtension;
import ai.philterd.phileas.policy.filters.Section;
import ai.philterd.phileas.policy.filters.Ssn;
import ai.philterd.phileas.policy.filters.State;
import ai.philterd.phileas.policy.filters.StreetAddress;
import ai.philterd.phileas.policy.filters.Surname;
import ai.philterd.phileas.policy.filters.TrackingNumber;
import ai.philterd.phileas.policy.filters.Url;
import ai.philterd.phileas.policy.filters.Vin;
import ai.philterd.phileas.policy.filters.ZipCode;
import com.google.gson.JsonElement;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import ai.philterd.phileas.utils.CollectionUtils;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public class Identifiers {

    @SerializedName("pheyes")
    @Expose
    private List<PhEye> phEyes;

    @Deprecated
    @SerializedName("person")
    @Expose
    private PhEye person;

    @SerializedName("dictionaries")
    @Expose
    private List<CustomDictionary> customDictionaries;

    @SerializedName("age")
    @Expose
    private Age age;

    @SerializedName("bankRoutingNumber")
    @Expose
    private BankRoutingNumber bankRoutingNumber;

    @SerializedName("bitcoinAddress")
    @Expose
    private BitcoinAddress bitcoinAddress;

    @SerializedName("creditCard")
    @Expose
    private CreditCard creditCard;

    @SerializedName("currency")
    @Expose
    private Currency currency;

    @SerializedName("date")
    @Expose
    private Date date;

    @SerializedName("driversLicense")
    @Expose
    private DriversLicense driversLicense;

    @SerializedName("ein")
    @Expose
    private Ein ein;

    @SerializedName("itin")
    @Expose
    private Itin itin;

    @SerializedName("canadaSin")
    @Expose
    private CanadaSin canadaSin;

    @SerializedName("npi")
    @Expose
    private Npi npi;

    @SerializedName("deaNumber")
    @Expose
    private DeaNumber deaNumber;

    @SerializedName("mbi")
    @Expose
    private Mbi mbi;

    @SerializedName("healthPlanMemberId")
    @Expose
    private HealthPlanMemberId healthPlanMemberId;

    @SerializedName("deviceIdentifier")
    @Expose
    private DeviceIdentifier deviceIdentifier;

    @SerializedName("financialAccount")
    @Expose
    private FinancialAccount financialAccount;

    @SerializedName("medicalRecordNumber")
    @Expose
    private MedicalRecordNumber medicalRecordNumber;

    @SerializedName("emailAddress")
    @Expose
    private EmailAddress emailAddress;

    @SerializedName("ibanCode")
    @Expose
    private IbanCode ibanCode;

    @SerializedName("identifiers")
    @Expose
    private List<Identifier> identifiers;

    @SerializedName("ipAddress")
    @Expose
    private IpAddress ipAddress;

    @SerializedName("macAddress")
    @Expose
    private MacAddress macAddress;

    @SerializedName("passportNumber")
    @Expose
    private PassportNumber passportNumber;

    @SerializedName("phoneNumber")
    @Expose
    private PhoneNumber phoneNumber;

    @SerializedName("phoneNumberExtension")
    @Expose
    private PhoneNumberExtension phoneNumberExtension;

    @SerializedName("sections")
    @Expose
    private List<Section> sections;

    @SerializedName("ssn")
    @Expose
    private Ssn ssn;

    // Retired: it matched common words such as "or" and "in" as states (philterd/phisql#93). Kept only so a policy
    // that still sets it can be refused when it is loaded, rather than silently ignored.
    @SerializedName("stateAbbreviation")
    @Expose
    private JsonElement stateAbbreviation;

    @SerializedName("streetAddress")
    @Expose
    private StreetAddress streetAddress;

    @SerializedName("trackingNumber")
    @Expose
    private TrackingNumber trackingNumber;

    @SerializedName("url")
    @Expose
    private Url url;

    @SerializedName("vin")
    @Expose
    private Vin vin;

    @SerializedName("zipCode")
    @Expose
    private ZipCode zipCode;

    // Retired: no filter was ever built for it, so a policy setting it redacted nothing. Kept only so a
    // policy that still sets it can be refused when it is loaded, rather than silently ignored.
    @SerializedName("medicalCondition")
    @Expose
    private JsonElement medicalCondition;

    @SerializedName("city")
    @Expose
    private City city;

    @SerializedName("county")
    @Expose
    private County county;

    @SerializedName("firstName")
    @Expose
    private FirstName firstName;

    @SerializedName("hospital")
    @Expose
    private Hospital hospital;

    @SerializedName("state")
    @Expose
    private State state;

    @SerializedName("surname")
    @Expose
    private Surname surname;

    public Identifiers() {

    }

    /**
     * Every filter this policy declares, whether or not it is enabled.
     * @return The non-null filters, including those held in lists.
     */
    public List<AbstractFilter> getAllFilters() {

        final List<AbstractFilter> filters = new LinkedList<>();

        Stream.of(age, bankRoutingNumber, bitcoinAddress, canadaSin, city, county, creditCard, currency, date,
                        driversLicense, ein, emailAddress, firstName, hospital, ibanCode, ipAddress, itin,
                        macAddress, passportNumber, person, phoneNumber,
                        phoneNumberExtension, ssn, state, streetAddress, surname,
                        trackingNumber, url, vin, zipCode, npi, deaNumber, mbi, healthPlanMemberId,
                        deviceIdentifier, medicalRecordNumber, financialAccount)
                .filter(Objects::nonNull)
                .forEach(filters::add);

        Stream.of(customDictionaries, identifiers, phEyes, sections)
                .filter(Objects::nonNull)
                .forEach(filters::addAll);

        return filters;

    }

    /**
     * Determines if a filter exists for a policy.
     * @param filterType The {@link FilterType}.
     * @return <code>true</code> if the policy contains a strategy for the corresponding
     * {@link FilterType}; otherwise <code>false</code>.
     */
    public boolean hasFilter(FilterType filterType) {

        switch(filterType) {

            case PH_EYE:
                if(CollectionUtils.isNotEmpty(this.getPhEyes())) { return true; } break;
            case PERSON:
                if(this.getPerson() != null) {return true; } break;
            case CUSTOM_DICTIONARY:
                if(CollectionUtils.isNotEmpty(this.getCustomDictionaries())) { return true; } break;
            case AGE:
                if(this.getAge() != null) { return true; } break;
            case BANK_ROUTING_NUMBER:
                if(this.getBankRoutingNumber() != null) {return true; } break;
            case BITCOIN_ADDRESS:
                if(this.getBitcoinAddress() != null) { return true; } break;
            case CURRENCY:
                if(this.getCurrency() != null) { return true; } break;
            case LOCATION_CITY:
                if(this.getCity() != null) { return true; } break;
            case LOCATION_COUNTY:
                if(this.getCounty() != null) { return true; } break;
            case CREDIT_CARD:
                if(this.getCreditCard() != null) { return true; } break;
            case DATE:
                if(this.getDate() != null) { return true; } break;
            case DRIVERS_LICENSE_NUMBER:
                if(this.getDriversLicense() != null) { return true; } break;
            case EIN:
                if(this.getEin() != null) { return true; } break;
            case ITIN:
                if(this.getItin() != null) { return true; } break;
            case CANADA_SIN:
                if(this.getCanadaSin() != null) { return true; } break;
            case NPI:
                if(this.getNpi() != null) { return true; } break;
            case DEA_NUMBER:
                if(this.getDeaNumber() != null) { return true; } break;
            case MBI:
                if(this.getMbi() != null) { return true; } break;
            case HEALTH_PLAN_MEMBER_ID:
                if(this.getHealthPlanMemberId() != null) { return true; } break;
            case MEDICAL_RECORD_NUMBER:
                if(this.getMedicalRecordNumber() != null) { return true; } break;
            case FINANCIAL_ACCOUNT:
                if(this.getFinancialAccount() != null) { return true; } break;
            case DEVICE_IDENTIFIER:
                if(this.getDeviceIdentifier() != null) { return true; } break;
            case EMAIL_ADDRESS:
                if(this.getEmailAddress() != null) { return true; } break;
            case FIRST_NAME:
                if(this.getFirstName() != null) { return true; } break;
            case HOSPITAL:
                if(this.getHospital() != null) { return true; } break;
            case IBAN_CODE:
                if(this.getIbanCode() != null) { return true; } break;
            case IDENTIFIER:
                if(this.getIdentifiers() != null) { return true; } break;
            case IP_ADDRESS:
                if(this.getIpAddress() != null) { return true; } break;
            case MAC_ADDRESS:
                if(this.getMacAddress() != null) { return true; } break;
            case PASSPORT_NUMBER:
                if(this.getPassportNumber() != null) { return true; } break;
            case PHONE_NUMBER:
                if(this.getPhoneNumber() != null) { return true; } break;
            case PHONE_NUMBER_EXTENSION:
                if(this.getPhoneNumberExtension() != null) { return true; } break;
            case SECTION:
                if(this.getSections() != null) { return true; } break;
            case SSN:
                if(this.getSsn() != null) { return true; } break;
            case LOCATION_STATE:
                if(this.getState() != null) { return true; } break;
            case STREET_ADDRESS:
                if(this.getStreetAddress() != null) { return true; } break;
            case SURNAME:
                if(this.getSurname() != null) { return true; } break;
            case TRACKING_NUMBER:
                if(this.getTrackingNumber() != null) { return true; } break;
            case URL:
                if(this.getUrl() != null) { return true; } break;
            case VIN:
                if(this.getVin() != null) { return true; } break;
            case ZIP_CODE:
                if(this.getZipCode() != null) { return true; } break;

        }

        return false;

    }

    public ZipCode getZipCode() {
        return zipCode;
    }

    public void setZipCode(ZipCode zipCode) {
        this.zipCode = zipCode;
    }

    public Vin getVin() {
        return vin;
    }

    public void setVin(Vin vin) {
        this.vin = vin;
    }

    public Url getUrl() {
        return url;
    }

    public void setUrl(Url url) {
        this.url = url;
    }

    public Ssn getSsn() {
        return ssn;
    }

    public void setSsn(Ssn ssn) {
        this.ssn = ssn;
    }

    public Ein getEin() {
        return ein;
    }

    public void setEin(Ein ein) {
        this.ein = ein;
    }

    public Itin getItin() {
        return itin;
    }

    public void setItin(Itin itin) {
        this.itin = itin;
    }

    public Npi getNpi() {
        return npi;
    }

    public void setNpi(Npi npi) {
        this.npi = npi;
    }

    public DeaNumber getDeaNumber() {
        return deaNumber;
    }

    public void setDeaNumber(DeaNumber deaNumber) {
        this.deaNumber = deaNumber;
    }

    public Mbi getMbi() {
        return mbi;
    }

    public void setMbi(Mbi mbi) {
        this.mbi = mbi;
    }

    public HealthPlanMemberId getHealthPlanMemberId() {
        return healthPlanMemberId;
    }

    public void setHealthPlanMemberId(HealthPlanMemberId healthPlanMemberId) {
        this.healthPlanMemberId = healthPlanMemberId;
    }

    public FinancialAccount getFinancialAccount() {
        return financialAccount;
    }

    public void setFinancialAccount(FinancialAccount financialAccount) {
        this.financialAccount = financialAccount;
    }

    public MedicalRecordNumber getMedicalRecordNumber() {
        return medicalRecordNumber;
    }

    public void setMedicalRecordNumber(MedicalRecordNumber medicalRecordNumber) {
        this.medicalRecordNumber = medicalRecordNumber;
    }

    public DeviceIdentifier getDeviceIdentifier() {
        return deviceIdentifier;
    }

    public void setDeviceIdentifier(DeviceIdentifier deviceIdentifier) {
        this.deviceIdentifier = deviceIdentifier;
    }

    public CanadaSin getCanadaSin() {
        return canadaSin;
    }

    public void setCanadaSin(CanadaSin canadaSin) {
        this.canadaSin = canadaSin;
    }

    public PhoneNumber getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(PhoneNumber phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public IpAddress getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(IpAddress ipAddress) {
        this.ipAddress = ipAddress;
    }

    public List<Identifier> getIdentifiers() {
        return identifiers;
    }

    public void setIdentifiers(List<Identifier> identifiers) {
        this.identifiers = identifiers;
    }

    public EmailAddress getEmailAddress() {
        return emailAddress;
    }

    public void setEmailAddress(EmailAddress emailAddress) {
        this.emailAddress = emailAddress;
    }

    public Date getDate() {
        return date;
    }

    public void setDate(Date date) {
        this.date = date;
    }

    public CreditCard getCreditCard() {
        return creditCard;
    }

    public void setCreditCard(CreditCard creditCard) {
        this.creditCard = creditCard;
    }

    public Age getAge() {
        return age;
    }

    public void setAge(Age age) {
        this.age = age;
    }

    public City getCity() {
        return city;
    }

    public void setCity(City city) {
        this.city = city;
    }

    public County getCounty() {
        return county;
    }

    public void setCounty(County county) {
        this.county = county;
    }

    public FirstName getFirstName() {
        return firstName;
    }

    public void setFirstName(FirstName firstName) {
        this.firstName = firstName;
    }

    public Hospital getHospital() {
        return hospital;
    }

    public void setHospital(Hospital hospital) {
        this.hospital = hospital;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public Surname getSurname() {
        return surname;
    }

    public void setSurname(Surname surname) {
        this.surname = surname;
    }

    public PhoneNumberExtension getPhoneNumberExtension() {
        return phoneNumberExtension;
    }

    public void setPhoneNumberExtension(PhoneNumberExtension phoneNumberExtension) {
        this.phoneNumberExtension = phoneNumberExtension;
    }

    public List<CustomDictionary> getCustomDictionaries() {
        return customDictionaries;
    }

    public void setCustomDictionaries(List<CustomDictionary> customDictionaries) {
        this.customDictionaries = customDictionaries;
    }

    public List<Section> getSections() {
        return sections;
    }

    public void setSections(List<Section> sections) {
        this.sections = sections;
    }

    public MacAddress getMacAddress() {
        return macAddress;
    }

    public void setMacAddress(MacAddress macAddress) {
        this.macAddress = macAddress;
    }

    public IbanCode getIbanCode() {
        return ibanCode;
    }

    public void setIbanCode(IbanCode ibanCode) {
        this.ibanCode = ibanCode;
    }

    public BitcoinAddress getBitcoinAddress() {
        return bitcoinAddress;
    }

    public void setBitcoinAddress(BitcoinAddress bitcoinAddress) {
        this.bitcoinAddress = bitcoinAddress;
    }

    public DriversLicense getDriversLicense() {
        return driversLicense;
    }

    public void setDriversLicense(DriversLicense driversLicense) {
        this.driversLicense = driversLicense;
    }

    public PassportNumber getPassportNumber() {
        return passportNumber;
    }

    public void setPassportNumber(PassportNumber passportNumber) {
        this.passportNumber = passportNumber;
    }

    public TrackingNumber getTrackingNumber() {
        return trackingNumber;
    }

    public void setTrackingNumber(TrackingNumber trackingNumber) {
        this.trackingNumber = trackingNumber;
    }

    public StreetAddress getStreetAddress() {
        return streetAddress;
    }

    public void setStreetAddress(StreetAddress streetAddress) {
        this.streetAddress = streetAddress;
    }

    public BankRoutingNumber getBankRoutingNumber() {
        return bankRoutingNumber;
    }

    public void setBankRoutingNumber(BankRoutingNumber bankRoutingNumber) {
        this.bankRoutingNumber = bankRoutingNumber;
    }

    public Currency getCurrency() {
        return currency;
    }

    public void setCurrency(Currency currency) {
        this.currency = currency;
    }

    /**
     * Whether the policy sets the retired {@code stateAbbreviation} identifier.
     * @return {@code true} if it does.
     */
    public boolean hasStateAbbreviation() {
        return stateAbbreviation != null && !stateAbbreviation.isJsonNull();
    }

    /**
     * Whether the policy sets the retired {@code medicalCondition} identifier.
     * @return {@code true} if it does.
     */
    public boolean hasMedicalCondition() {
        return medicalCondition != null && !medicalCondition.isJsonNull();
    }

    public List<PhEye> getPhEyes() {
        return phEyes;
    }

    public void setPhEyes(List<PhEye> phEyes) {
        this.phEyes = phEyes;
    }

    public PhEye getPerson() {
        return person;
    }

    public void setPerson(PhEye person) {
        this.person = person;
    }

}
