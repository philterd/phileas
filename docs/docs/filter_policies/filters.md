# Filters

A "filter" corresponds to a type of sensitive information. Phileas has filters for sensitive information such as names,
addresses, ages, and lots of others.

These are predefined filters that are ready to be used as well as custom filters that let you define your own Phileas to
identify sensitive information outside what the predefined filters can identify. An example of a custom filter is a
filter to identify your patient account numbers, where the structure of an account number is specific to your
organization.

Each filter is capable of identifying and redacting a specific type of sensitive information. For example, there is a
filter for phone numbers and a filter for US social security numbers. You can enable any combination of these filters
based on the types of sensitive information you need to redact.

This section of the documentation describes the filters available in Phileas. The configuration options for each filter
can vary due to the type of the sensitive information. For instance, only the zip code filter has a configuration to
truncate the zip code.

A selection of filters and their configurations is called a [policy](filter_policies.md). A policy describes how to
de-identify a document.

## Predefined Filters

### Person's Names

Phileas uses several methods to identify person's names.

| Type                                                             | Description                                                           |
|------------------------------------------------------------------|-----------------------------------------------------------------------|
| [First Names](filters/persons_names/first-names.md)              | Identifies common first names                                         |
| [Surnames](filters/persons_names/surnames.md)                    | Identifies common surnames                                            |
| [Person's Names (NER)](filters/persons_names/ph-eye.md)             | Identifies full names using natural language processing analysis      |

### Other Filters

| Type                                                                          | Description                                                                     |
|-------------------------------------------------------------------------------|---------------------------------------------------------------------------------|
| [Ages](filters/common_filters/ages.md)                                        | Identifies ages such as `3.5 years old`                                         |
| [Bank Routing Numbers](filters/common_filters/bank-routing-numbers.md)     | Identifies bank routing numbers                                                 |
| [Bitcoin Addresses](filters/common_filters/bitcoin-addresses.md)              | Identifies Bitcoin addresses such as `127NVqnjf8gB9BFAW2dnQeM6wqmy1gbGtv`       |
| [Canadian Social Insurance Numbers (SIN)](filters/common_filters/canada-sin.md) | Identifies Canadian Social Insurance Numbers such as `046-454-286` |
| [Cities](filters/locations/cities.md)                                    | Identifies common cities                                                        |
| [Counties](filters/locations/counties.md)                                | Identifies common counties                                                      |
| [Credit Card Numbers](filters/common_filters/creditcards.md)                 | Identifies VISA, American Express, MasterCard, Discover, Diners Club, JCB, UnionPay, Maestro, Mir, and RuPay credit card numbers |
| [Currency](filters/common_filters/currency.md)                                | Identifies monetary amounts such as `$100.00`                                    |
| [Dates](filters/common_filters/dates.md)                                      | Identifies dates in many formats such as May 22, 1999                           |
| [DEA Registration Numbers](filters/common_filters/dea-numbers.md)                | Identifies DEA registration numbers such as `AB1234563`                         |
| [Device Identifiers](filters/common_filters/device-identifiers.md)               | Identifies GS1 and HIBCC device UDIs, and serial numbers after a cue word such as `S/N` |
| [Driver's License Numbers](filters/common_filters/drivers-license-numbers.md) | Identifies driver's license numbers for all 50 US states                        |
| [Email Addresses](filters/common_filters/email-addresses.md)                  | Identifies email addresses                                                      |
| [Employer Identification Numbers (EIN)](filters/common_filters/ein.md)        | Identifies US Employer Identification Numbers such as `12-3456789`              |
| [Financial Account Numbers](filters/common_filters/financial-accounts.md)       | Identifies bank, brokerage, and loan account numbers after a cue word such as `Account` |
| [Health Plan Member IDs](filters/common_filters/health-plan-member-ids.md)       | Identifies health plan member IDs after a cue word such as `Member ID`          |
| [Medical Record Numbers](filters/common_filters/medical-record-numbers.md)       | Identifies medical record numbers after a cue word such as `MRN`                |
| [Hospitals](filters/locations/hospitals.md)                                   | Identifies common hospital names                                                |
| [IBAN Codes](filters/common_filters/iban-codes.md)                            | Identifies international bank account numbers                                   |
| [IP Addresses](filters/common_filters/ip-addresses.md)                        | Identifies IPv4 and IPv6 addresses                                              |
| [Individual Taxpayer Identification Numbers (ITIN)](filters/common_filters/itin.md) | Identifies US Individual Taxpayer Identification Numbers such as `912-70-1234` |
| [MAC Addresses](filters/common_filters/mac-addresses.md)                      | Identifies network MAC addresses                                                |
| [Medicare Beneficiary Identifiers (MBI)](filters/common_filters/mbi.md)          | Identifies Medicare Beneficiary Identifiers such as `1EG4-TE5-MK73`             |
| [National Provider Identifiers (NPI)](filters/common_filters/npi.md)             | Identifies US National Provider Identifiers such as `1234567893`                |
| [Passport Numbers](filters/common_filters/passport-numbers.md)                | Identifies US passport numbers                                                  |
| [Phone Numbers](filters/common_filters/phone-numbers.md)                      | Identifies phone numbers                                                        |
| [Phone Number Extensions](filters/common_filters/phone-number-extensions.md)  | Identifies phone numbers                                                        |
| [Sections](filters/common_filters/sections.md)                                | Identifies sections in text denoted by                                          |
| [Social Security Numbers (SSN)](filters/common_filters/ssns-and-tins.md)      | Identifies US Social Security Numbers such as `123-45-6789`                     |
| [States](filters/locations/states.md)                                         | Identifies US state names                                                       |
| [Street Addresses](filters/common_filters/street-address.md)                  | Identifies US street addresses such as `123 Main Street`                         |
| [Tracking Numbers](filters/common_filters/tracking-numbers.md)                | Identifies UPS, FedEx, and USPS tracking numbers                                |
| [URLs](filters/common_filters/urls.md)                                        | Identifies URLs                                                                 |
| [VINs](filters/common_filters/vins.md)                                        | Identifies vehicle identification numbers                                       |
| [Zip Codes](filters/common_filters/zip-codes.md)                              | Identifies US zip codes                                                         |

## Custom Filter Types of Sensitive Information

In addition to the predefined types of sensitive information listed in the table above, you can also define your own
types of sensitive information. Through custom identifiers and dictionaries, Phileas can identify many other types of
information that may be sensitive in your use-case. For example, if you have patient identifiers that follow a pattern
of `AA-00000` you can define a custom identifier for this sensitive information.

Phileas can be configured to look identify sensitive information based on custom dictionaries. When a term in the
dictionary is found in the text, Phileas will treat the term as sensitive information and apply the given filter
strategy.

Custom dictionaries, like the dictionary-backed filters for names and places, can also match misspellings. Set the
dictionary's `fuzzy` to `true`, and its `sensitivity` to control how close a word must be to a term. See
[Custom Dictionaries](filters/custom_filters/dictionary.md).

| Type                                                        | Description                                                                                                                                                |
|-------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------|
| [Custom Dictionaries](filters/custom_filters/dictionary.md) | Identifies sensitive information based on dictionary values.                                                                                               |
| [Custom Identifiers](filters/custom_filters/identifier.md)  | Identifies custom alphanumeric identifiers that may be used for patient identifiers, account numbers, or other specific identifiers. |

## Filter Properties

Each filter has properties for customizing how the filter operates. While the properties vary between each filter, at a
minimum each filter includes properties to enable or disable the filter, a list of terms to ignore, one or more filter
strategies, and a priority.

The priority is an integer value that is used as a tie-breaker when Phileas finds identical PII that fits the criteria
of more than one filter. For example, you may want to filter SSNs and 9-digit numbers as patient identifiers. If both
filters identify the same text, the filter with the highest priority will determine how the text is labeled.

When spans from different filters overlap in part, the earlier span stays whole and the later span is trimmed to the
text the earlier one does not cover, so none of the text they cover is left in the output. For example,
`DOB 1/2/20 CAD` gives a date span for `1/2/20` and a currency span for `CAD`. The trimmed span's replacement is made
from the text it covers, so with `CRYPTO_REPLACE` the currency span decrypts to `CAD`. When one span is fully inside another,
or the spans come from the same filter, one span is kept: the longest, then the one with the highest confidence, then
the one with the highest priority.

Most rules-based filters have contextual terms, words that often label their values, such as `ssn` for the SSN filter
and `sin` for the Canadian SIN filter. When one of a filter's terms appears within its window (`windowSize`, by default
`5` words) before or after a value, the span's confidence is raised by `0.05`, up to `1.0`, so where two filters find
the same text, the one whose term is near it is kept. A term of several words, such as `social security`, matches those words in a row. Terms are matched without regard to case, and punctuation at
either end of a word is ignored, so `SSN:` matches `ssn`. The raised confidence is the span's confidence everywhere,
including in strategy conditions. A term is a hint, not a rule: a label can be missing, abbreviated, or belong to a
different value.

A span that is ignored, or whose condition is not met, changes no text, so it does not hide a span from another filter
that overlaps it. With `ignored` set to `90210 USD` on the currency filter, a zip code filter still redacts `90210` in
`Zip 90210 USD`. It does hide a shorter span from its own filter.

The policy's top-level `ignored` terms and `ignoredPatterns` apply to spans from every filter, and are compared with the
whole text of each span before overlaps are resolved, so a span they ignore does not hide a span from another filter
either. With the pattern `https://intranet\.example\.com/.*` in `ignoredPatterns` and the `url` and `ssn` filters
enabled, `https://intranet.example.com/?ssn=123-45-6789` becomes
`https://intranet.example.com/?ssn={{{REDACTED-ssn}}}`. To keep the inner value, ignore it too. A span trimmed where it
overlapped another is also compared by the text it has left, so in `DOB 1/2/20 CAD` either `CAD` or `20 CAD` ignores the
currency span.