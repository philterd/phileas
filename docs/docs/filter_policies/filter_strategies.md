# Filter Strategies

A filter strategy defines how sensitive information identified by Phileas should be manipulated, whether it is redacted, replaced, encrypted, or manipulated in some other fashion.

In a policy, you list the types of sensitive information that should be filtered. How Phileas replaces each type of sensitive information is specific to each type. For instance, zip codes can be truncated based on the leading digits or zip code population while phone numbers are redacted. These replacements are performed by "filter strategies."

> Each filter can have one or more filter strategies and conditions can be used to determine when to apply each filter strategy.


A sample policy containing a filter strategy is shown below. In this example, email addresses will be redacted.

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

> Most of the filter strategies apply to all types of data, however, some filter strategies only apply to a few types. For example, the `ZERO_LEADING` filter strategy only applies to the zip code filter.


## Filter Strategies

The filter strategies are described below. Each filter type can specify zero or more filter strategies. When no filter strategies are given, Phileas will default to `REDACT` for that filter type. When multiple filter strategies are given for a single filter type, the filter strategies will be applied in order as they are listed in the policy, top to bottom.

* [`REDACT`](filter_strategies.md#the-redact-filter-strategy)
* [`MASK`](filter_strategies.md#mask)
* [`CRYPTO_REPLACE`](filter_strategies.md#crypto)(AES-GCM authenticated encryption)
* [`HASH_SHA256_REPLACE`](filter_strategies.md#hash)(SHA-256 hash)
* [`HMAC_SHA256_REPLACE`](filter_strategies.md#hmac)(Keyed hash)
* [`FPE_ENCRYPT_REPLACE`](filter_strategies.md#fpe)(Format-preserving encryption)
* [`RANDOM_REPLACE`](filter_strategies.md#random)
* [`STATIC_REPLACE`](filter_strategies.md#static)
* [`MAP_REPLACE`](filter_strategies.md#map)
* [`TRUNCATE`](filter_strategies.md#truncate)
* [`LAST_4`](filter_strategies.md#last_4)
* [`ZERO_LEADING`](filter_strategies.md#zero_leading)
* [`SAFE_HARBOR`](filter_strategies.md#safe_harbor)
* [`ABBREVIATE`](filter_strategies.md#abbreviate)

### Which Filters Accept Which Strategies

Most filters accept the same set of strategies. The date, ZIP code, and Ph-Eye filters differ: each
adds strategies of its own and leaves out some of the common ones.

| Filter | Accepted strategies |
| ------ | ------------------- |
| Every filter except those below | `REDACT`, `RANDOM_REPLACE`, `STATIC_REPLACE`, `MAP_REPLACE`, `CRYPTO_REPLACE`, `FPE_ENCRYPT_REPLACE`, `HASH_SHA256_REPLACE`, `HMAC_SHA256_REPLACE`, `LAST_4`, `MASK`, `TRUNCATE`, `ABBREVIATE` |
| `date` | `REDACT`, `RANDOM_REPLACE`, `STATIC_REPLACE`, `CRYPTO_REPLACE`, `HASH_SHA256_REPLACE`, `HMAC_SHA256_REPLACE`, `MASK`, `TRUNCATE`, `TRUNCATE_TO_YEAR`, `SHIFT`, `RELATIVE` |
| `zipCode` | `REDACT`, `RANDOM_REPLACE`, `STATIC_REPLACE`, `CRYPTO_REPLACE`, `HASH_SHA256_REPLACE`, `HMAC_SHA256_REPLACE`, `MASK`, `TRUNCATE`, `ZERO_LEADING`, `SAFE_HARBOR` |
| `pheyes` | `REDACT`, `RANDOM_REPLACE`, `STATIC_REPLACE`, `CRYPTO_REPLACE`, `FPE_ENCRYPT_REPLACE`, `HASH_SHA256_REPLACE`, `HMAC_SHA256_REPLACE`, `MASK`, `TRUNCATE`, `ABBREVIATE` |

Strategy names are not case-sensitive.

A strategy a filter does not accept is not an error: the filter falls back to `REDACT`, so a policy
whose strategy name is misspelled still removes the sensitive value rather than leaving it in the
clear. Phileas logs a warning at `WARN` when it loads such a policy, naming the strategy and the
filter, because the fallback is otherwise invisible: a misspelled `CRYPTO_REPLACE` or
`FPE_ENCRYPT_REPLACE` produces irreversible redaction, and re-identification then fails against data
that can no longer be recovered.

### The `REDACT` Filter Strategy

The REDACT filter strategy replaces sensitive information with a given redaction format. You can put variables in the redaction format that Phileas will replace when performing the redaction.

The available redaction variables are:

| Redaction Variable | Description                                                                                                                                               |
| ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `%t`               | Will be replaced with the type of sensitive information. This is to allow you to know the type of sensitive information that was identified and redacted. |
| `%l`               | Will be replaced by the classification of the filter that found the information: the `classification` of a custom identifier or custom dictionary filter, the carrier of a tracking number (such as `ups`), the country of a passport number (`US`), or the label of a PhEye span. Other filters, including the [driver's license filter](filters/common_filters/drivers-license-numbers.md), replace it with an empty string. |
| `%v`               | Will be replaced by the original value of the sensitive text. With `%v` you can annotate sensitive information instead of masking or removing it.         |

To redact sensitive information by replacing it with the type of sensitive information, the redaction format would be `REDACTED-%t`.

An example filter using the `REDACT` filter strategy:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

### The `CRYPTO_REPLACE` Filter Strategy {id="crypto"}

The `CRYPTO_REPLACE` filter strategy replaces each identified piece of sensitive information with its encrypted value, so an authorized party holding the key can recover the original later. Phileas uses **AES in GCM mode** (authenticated encryption). To use this filter strategy, the policy must include the encryption `key`:

```
{
   "crypto": {
     "key": "...."
   },
   ...
```

The `key` is a hex-encoded AES key (for example, 64 hex characters for a 256-bit key). You can generate one with:

```
openssl rand -hex 32
```

> **Keep the key out of the policy file.** Because policies are configuration files that are often kept in version control, prefix the value with `env:` to read the key from an environment variable at runtime instead of storing it inline. For example, `"key": "env:CRYPTO_KEY"` reads the key from the `CRYPTO_KEY` environment variable. This is the recommended way to supply the key. An application can limit which variables a policy may name; see [Environment variables in a policy](../settings.md#environment-variables-in-a-policy).

> A fresh random nonce is generated for every value, so encrypting the same value twice produces different output (identical values do not produce identical redactions across the corpus), and each value carries an authentication tag that detects tampering. Because the nonce is random, no initialization vector (`iv`) is required; an `iv` in an existing policy is ignored.

The encrypted replacement has the form `{{<base64>}}`, where the Base64 content is `nonce || ciphertext || tag` (a 12-byte nonce, the ciphertext, and a 16-byte authentication tag).

#### Decrypting a value

Because GCM is an authenticated mode, a value cannot be decrypted with the `openssl enc` command line, which does not support GCM. Decrypt it with a GCM-capable library instead, for example with Python:

```
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
import base64

key  = bytes.fromhex("<the hex key from the policy>")
blob = base64.b64decode("<the base64 inside the {{ }}>")
nonce, ciphertext_and_tag = blob[:12], blob[12:]
plaintext = AESGCM(key).decrypt(nonce, ciphertext_and_tag, None)
print(plaintext.decode())
```

An example policy using the `CRYPTO_REPLACE` filter strategy:

```
{
   "crypto": {
     "key": "...."
   },
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "CRYPTO_REPLACE"
            }
         ]
      }
   }
}
```

### The `HASH_SHA256_REPLACE` Filter Strategy {id="hash"}

The `HASH_SHA256_REPLACE` filter strategy replaces sensitive information with the SHA256 hash value of the sensitive information. To append a random salt value to each value prior to hashing, set the `salt` property to `true`. The salt value used is returned in the redaction explanation that Phileas produces.

Without `salt`, the same value always gets the same hash, but anyone can hash every possible SSN, phone number, or date and look a hash up. With `salt`, the same value gets a different hash each time. For a token that is the same everywhere and cannot be looked up without a key, use [`HMAC_SHA256_REPLACE`](#hmac).

An example policy using the `HASH_SHA256_REPLACE` filter strategy:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "HASH_SHA256_REPLACE"
            }
         ]
      }
   }
}
```

### The `HMAC_SHA256_REPLACE` Filter Strategy {id="hmac"}

The `HMAC_SHA256_REPLACE` filter strategy replaces sensitive information with the HMAC-SHA256 of it under a secret key set in the policy's `hmac` section. The same value and key give the same token in every document, filter call, and process, without storing a mapping, so records stay joinable across documents and data releases. Without the key, a token cannot be looked up by hashing candidate values. A token cannot be decrypted.

| Setting | Default | Description |
| ------- | ------- | ----------- |
| `hmacLength` | `64` | The number of hex characters of the HMAC kept, from 16 to 64. Shorter tokens are more likely to collide: two different values can get the same token. |
| `hmacFormat` | `%h` | The template of the replacement. `%h` is the token, `%t` the filter type, and `%l` the label. It must contain `%h` and must not contain `%v`. See [Typed tokens](#typed-tokens). |

`HMAC_SHA256_REPLACE` can also be the `fallbackStrategy` of [`MAP_REPLACE`](#map).

```
{
   "hmac": {
      "key": "env:HMAC_KEY"
   },
   "identifiers": {
      "ssn": {
         "ssnFilterStrategies": [
            {
               "strategy": "HMAC_SHA256_REPLACE"
            }
         ]
      }
   }
}
```

In PhiSQL:

```
CONFIGURE HMAC KEY FROM ENV 'HMAC_KEY';
REDACT SSN WITH HMAC_SHA256;
REDACT MEDICAL_RECORD_NUMBER WITH HMAC_SHA256(length=16);
```

The key is used as the UTF-8 bytes of its text, and can name an environment variable as `env:NAME`. A policy that uses `HMAC_SHA256_REPLACE` without an `hmac` key, or whose variable is not set or is empty, is refused when it is loaded, as is an `hmacLength` outside 16 to 64 and an `hmacFormat` without `%h` or with `%v`.

The replacement is computed in four steps, so it can be reproduced outside Phileas:

1. The value is normalized, so the common ways of writing it get the same token. See [Normalized values](#normalized-values). A cell replaced by a `tabular` column rule is normalized as a value found by the filter its [`filterType`](../word_and_excel.md#column-filter-type) names, or, without one, has surrounding whitespace removed.
2. HMAC-SHA256 is computed over the normalized value's UTF-8 bytes, with the key's UTF-8 bytes as the HMAC key.
3. The result is written as lowercase hex, and its first `hmacLength` characters are the token.
4. `hmacFormat` is written with its placeholders replaced, as described in [Typed tokens](#typed-tokens).

With the key `test-key`, the SSN `123-45-6789` becomes `e14a1195aad4a72f97667b742568d0ee633965278be016a958608e486e3dc662`, or `e14a1195aad4a72f` with `hmacLength` 16. In Python:

```
import hmac, hashlib
hmac.new(b"test-key", b"123456789", hashlib.sha256).hexdigest()
```

Use a long random key and keep it secret: anyone with it can compute the token of a value they know. Do not use the key of a date filter's `shiftKey`: that offset is computed from the first 8 bytes of the same HMAC, so a token made under the same key reveals the identifier's date offset.

#### Normalized values {id="normalized-values"}

A value is converted with Unicode NFKC, and then changed by the rule for the filter that found it:

| Filters | Rule | One token for |
|---|---|---|
| `ssn`, `itin`, `canadaSin`, `creditCard`, `ein`, `zipCode`, `bankRoutingNumber`, `npi` | Only the digits `0` to `9` are kept. | `4111 1111 1111 1111`, `4111-1111-1111-1111` |
| `ibanCode`, `vin`, `trackingNumber`, `deaNumber` | Only the letters `A` to `Z` and digits are kept, upper-cased. | `GB82 WEST 1234 5698 7654 32`, `gb82west12345698765432` |
| `macAddress` | Only the hexadecimal digits are kept, lowercased. | `00:1A:2B:3C:4D:5E`, `001a.2b3c.4d5e` |
| `medicalRecordNumber`, `healthPlanMemberId`, `mbi`, `driversLicense`, `passportNumber`, `financialAccount` | Upper-cased, with spaces and hyphens removed. | `ab-12345`, `AB 12345` |
| `emailAddress` | Surrounding whitespace is removed, and the rest lowercased. | `Jane.Doe@example.com`, `jane.doe@example.com` |
| `firstName`, `surname`, `city`, `county`, `state`, `hospital`, `dictionaries`, and `pheyes` and `person` values the model labels `name` or `Person` | Lowercased, with each run of whitespace as one space and surrounding whitespace removed. | `John Smith`, `JOHN  SMITH` |
| Every other filter | Surrounding whitespace is removed. A custom identifier's value is then lowercased when every custom identifier with its classification has `caseSensitive` set to `false`. | |

* The first three rules apply only to a value that has at least one of the characters they keep, and nothing else but separators: whitespace, hyphens and dashes, periods, and colons. Any other value only has surrounding whitespace removed. So in a table column, `N/A`, `unknown`, and the masked card `XXXX-XXXX-XXXX-1111` each keep a token of their own, and `card 4111 1111 1111 1111` does not get the token of that card.
* Names are not matched in any other way. `Smith, John` and `John Smith` get different tokens, as do initials, nicknames, and a state and its abbreviation. A fuzzy dictionary match is hashed as the text found, not as the term it is close to.
* Two ways of writing one phone number, IP address, or street address get different tokens.
* Lowercasing writes a final sigma, `ς`, as `σ`.

These are the rules of redaction policy schema 1.5.0, whose `hmac` description defines them exactly and gives example tokens. There is no option to turn them off, since two pipelines with different settings would make tokens that do not join. **Phileas 4.6.0 has different rules**: it keeps only the digits of `ssn`, `itin`, and `canadaSin` values, whatever else they contain, upper-cases the values in the fourth row and removes their spaces and hyphens (`financialAccount` is new in 4.7.0), and only removes surrounding whitespace from the rest, lowercasing case-insensitive custom identifiers. Regenerate stored tokens made with it.

Which strategy to use:

| Strategy | Same value, same replacement | Reversible | Needs a key |
| -------- | ---------------------------- | ---------- | ----------- |
| `HASH_SHA256_REPLACE` | Without `salt`, but anyone can look a token up by hashing candidate values | No | No |
| `HMAC_SHA256_REPLACE` | Yes, in every document and process | No | Yes |
| `CRYPTO_REPLACE` | No: each encryption differs | Yes, with the key | Yes |
| `FPE_ENCRYPT_REPLACE` | Yes, and keeps the value's format | Yes, with the key and tweak | Yes |

#### Typed tokens {id="typed-tokens"}

By default the replacement is the token alone, so a reader cannot tell a token that replaced a name from one that replaced an SSN. `hmacFormat` writes the token in a template that can carry the type:

```
{
   "hmac": {
      "key": "env:HMAC_KEY"
   },
   "identifiers": {
      "ssn": {
         "ssnFilterStrategies": [
            {
               "strategy": "HMAC_SHA256_REPLACE",
               "hmacLength": 16,
               "hmacFormat": "[%t-%h]"
            }
         ]
      }
   }
}
```

With the key `test-key`, `123-45-6789` becomes `[ssn-e14a1195aad4a72f]`. In PhiSQL:

```
REDACT SSN WITH HMAC_SHA256(length=16, format='[%t-%h]');
```

`%t` and `%l` are replaced as in `redactionFormat`: `%t` with the filter type, such as `ssn`, `email-address`, or `person`, and `%l` with the label, such as a custom identifier's classification, or with nothing when there is none. For a PhEye span both are its label, lowercased, and for a `tabular` column rule `%t` is `full-column`, or the type of the filter its [`filterType`](../word_and_excel.md#column-filter-type) names. The placeholders are replaced in one pass, from left to right, so a label containing `%h` is written as it is. Any other character, including a `%` not followed by `h`, `t`, or `l`, is written as it is. `%v`, which would write the original value, is refused.

### The FPE\_ENCRYPT\_REPLACE Filter Strategy {id="fpe"}

The `FPE_ENCRYPT_REPLACE` filter strategy uses format-preserving encryption (FPE) to encrypt the sensitive information. Phileas uses FF3 for format-preserving encryption, as FF3-1 when the `tweak` is 56 bits (14 hexadecimal characters) and as the original FF3 when it is 64 bits (16 hexadecimal characters). Use a 56-bit tweak: FF3-1 revised FF3's tweak after a published attack on it. NIST's 2025 draft revision of SP 800-38G specifies only FF1, citing a later weakness that affects both FF3 and FF3-1. Changing the tweak changes every replacement, and a value decrypts only with the key and tweak that encrypted it. The FPE\_ENCRYPT\_REPLACE filter strategy requires a `key` and a `tweak` value. These values control the format-preserving encryption. For more information on these values and format-preserving encryption, refer to the resources below:

* [https://nvlpubs.nist.gov/nistpubs/SpecialPublications/NIST.SP.800-38Gr1-draft.pdf](https://nvlpubs.nist.gov/nistpubs/SpecialPublications/NIST.SP.800-38Gr1-draft.pdf)
* [https://csrc.nist.gov/pubs/sp/800/38/g/r1/2pd](https://csrc.nist.gov/pubs/sp/800/38/g/r1/2pd)
* [https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-38g.pdf](https://nvlpubs.nist.gov/nistpubs/specialpublications/nist.sp.800-38g.pdf)

> **Keep these secrets out of the policy file.** As with the [crypto key](#crypto), prefix either value with `env:` to read it from an environment variable at runtime, for example `"key": "env:FPE_KEY"` and `"tweak": "env:FPE_TWEAK"`. This is the recommended way to supply the `key` and `tweak`. As with the crypto key, an application can limit which variables a policy may name.

**How values are encrypted.** Each digit is replaced by a digit and each ASCII letter by a letter of the same case. Every other character, such as a hyphen, space, or period, is kept in its place, so `AB-1234567` encrypts to two letters, a hyphen, and seven digits. Values that differ in any letter or digit get different replacements, and each replacement decrypts to its original. The value's letters and digits are encrypted together with FF3 in radix 10: they are read as one number, in base 10 at each digit and base 26 at each letter (ignoring case, which is kept separately), and encrypted until the result is again a number of that form. A value of digits and separators only is encrypted with FF3 on its digits.

> FF3 needs at least a million possible values and accepts at most 10^56. A value can be encrypted when its letters and digits allow that many: for example 6 to 56 digits, 5 to 39 letters, or 2 letters with at least 4 digits. A value outside that range (for example a 5-digit ZIP code or a 4-letter name), or one with a letter or digit outside ASCII (for example `é` or `ß`), cannot be format-preserving encrypted. In that case Phileas falls back to redacting that value (using the `REDACT` placeholder) instead, so the value is still redacted and a single such value does not affect the rest of the document. Its span's `getStrategy()` is `REDACT`, so a caller can tell it from an encrypted value. Consider applying `FPE_ENCRYPT_REPLACE` to types whose values fall within the supported range.

> **Which filters support FPE.** Every filter supports the `FPE_ENCRYPT_REPLACE` strategy except the **date** and **zip code** filters, which do not offer it. (A ZIP code is shorter than the 6-character minimum noted above; date values use the date-specific strategies such as `SHIFT` instead.) Each filter's own documentation page lists the strategies it supports.

An example policy using the FPE\_ENCRYPT\_REPLACE filter strategy:

```
{
   "fpe": {
      "key": "...",
      "tweak": "..."
   },
   "identifiers": {
      "creditCard": {
         "creditCardFilterStrategies": [
            {
               "strategy": "FPE_ENCRYPT_REPLACE"
            }
         ]
      }
   }
}
```

### The `RANDOM_REPLACE` Filter Strategy {id="random"}

Replaces the identified text with one of the following:

* A fake value but of the same type. For example, an SSN will be replaced by a random text having the format `###-##-####`, such as 123-45-6789. An email address will be replaced with a randomly generated email address. Available to all filter types. Set `anonymizationMethod` to `REALISTIC`.
* A random value from a list of candidate replacement values. For example, an SSN could be replaced with a random value from a list of known fake SSNs. Available to all filter types. Set `anonymizationMethod` to `FROM_LIST`, and set `anonymizationCandidates` to a list of candidate replacement values.
* A random UUID. Set `anonymizationMethod` to `UUID`.

If `anonymizationMethod` is not specified, the default is `REALISTIC`. If an invalid value is given for `anonymizationMethod`, `UUID` will be used as the default.

With `REALISTIC`, the replacement depends on the filter type:

| Filter types | Replacement |
|---|---|
| `firstName`, `surname`, `city`, `county`, `state`, `hospital` | A value from a list of names or places. First names and surnames follow the case of the identified text. |
| `creditCard` | A card number that passes the Luhn check, of the same card brand, length, and layout (spaces or hyphens) as the identified number. The leading digits that identify the brand (one to four, or just the first digit for a number of no known brand) are kept and the rest are random. |
| `bitcoinAddress` | An address of the same form as the identified address, with a valid checksum: a legacy address beginning with the same `1` or `3`, or a segregated witness address beginning with the same `bc1q` or `bc1p` and of the same length. Its hash or witness program is random. |
| `vin` | 17 characters from the VIN character set with a valid check digit in position 9. |
| `emailAddress`, `url`, `date`, `ipAddress`, `macAddress`, `streetAddress`, `zipCode`, `age`, `currency` | A generated value of that type. A date keeps the format of the identified date when it is one of the common formats the date filter detects, and is otherwise written as `yyyy-MM-dd`. An age or currency amount keeps its format with its digits replaced. |
| `ibanCode` | An IBAN with the same country code and spacing, the account number replaced character for character, and valid check digits. |
| `passportNumber` | A value with the same shape, with a US passport prefix where the identified number has one, so the passport filter detects it. |
| `phoneNumber` | The same format with each digit replaced, keeping parentheses, spaces, hyphens, dots, and a leading plus sign. |
| `itin`, `canadaSin` | A value of that type in the same format. An ITIN begins with 9 and has fourth and fifth digits in an IRS-issued range, and a SIN passes the Luhn check. |
| All other types, including `ssn`, `bankRoutingNumber`, `driversLicense`, `ein`, `phoneNumberExtension`, `trackingNumber`, `pheyes`, custom `identifiers`, custom `dictionaries`, and `sections` | A random value with the same shape: each digit is replaced with a digit and each letter with a letter of the same case, and other characters are kept. The value is not checked against the type's rules, so for example an SSN may begin with 9, and a bank routing number's checksum or a tracking number's carrier prefix may not be valid. |

If a value that differs from the identified text cannot be generated, a random UUID is used instead.

When `anonymizationCandidates` is a non-empty list, its values are used unless `anonymizationMethod` is `UUID`, so a policy that sets `anonymizationCandidates` without an `anonymizationMethod` draws from the list. A candidate equal to the identified text, ignoring case, is never chosen; each other entry in the list is equally likely, so a candidate listed twice is chosen twice as often. When `anonymizationMethod` is `FROM_LIST` and `anonymizationCandidates` is empty or not set, or when every candidate equals the identified text, a random UUID is used instead.

An example policy using the `REALISTIC` filter strategy:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "RANDOM_REPLACE",
               "anonymizationMethod": "REALISTIC"
            }
         ]
      }
   }
}
```

An example policy using the `RANDOM_REPLACE` filter strategy with a list of candidate replacement values:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "RANDOM_REPLACE",
               "anonymizationMethod": "FROM_LIST",
               "anonymizationCandidates": [
                  "jane.doe@example.com",
                  "john.roe@example.com",
                  "alex.poe@example.com"
               ]
            }
         ]
      }
   }
}
```

An example policy using the `RANDOM_REPLACE` filter strategy with a UUID:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "RANDOM_REPLACE",
               "anonymizationMethod": "UUID"
            }
         ]
      }
   }
}
```

#### Replacement scope {id="replacement-scope"}

A strategy's `replacementScope` sets how long Phileas keeps a replacement. It applies to `RANDOM_REPLACE`, `MAP_REPLACE`, and random date `SHIFT`.

| Value | Behavior |
|---|---|
| `DOCUMENT` (default) | Occurrences of a value handled by the same replacement rule in one document get the same replacement. A document is one filter call: the pages of a PDF, the parts of a Word, Excel, or RTF document, a message's body and attachments, and the cells of a CSV document share the replacements for each rule. Random date `SHIFT` uses one offset across all document-scoped random `SHIFT` strategies. The next document gets new ones, even when it is filtered in the same context. These replacements are kept only for the call and are never stored in the `ContextService`. |
| `CONTEXT` | Every occurrence of a value in every document filtered with the same `ContextService` gets the same replacement, so the same subject keeps one replacement across documents. The replacements are kept in the `ContextService`. |

A replacement rule is a strategy's settings, wherever the strategy is in the policy, such as under a filter or a column rule. Strategies with the same settings are one rule, so a value keeps one replacement across them, as when a column's `filter` rule and an unlisted column both use the policy's email strategy; a strategy's `id` and `color` do not count, since they do not change a replacement. A column rule's [`filterType`](../word_and_excel.md#column-filter-type) counts for `MAP_REPLACE` but not for `RANDOM_REPLACE`. Strategies with different settings are different rules and can produce different replacements, so a stricter column never receives a weaker column's replacement. Two filter types that find the same value with one strategy can also produce different replacements.

An `apply` call on spans from an earlier `filter` call is a document of its own. The spans keep the replacements `filter` gave them, but content that `apply` redacts again with the policy, such as a Word chart or an email attachment, gets new replacements, which can differ from the ones the same value got in the spans.

Values are matched exactly, so `John Smith` and `J. Smith` get different replacements. A value two filters find, such as `Paris` as a city and as a first name, gets a replacement from each filter, in both scopes. A consistent replacement links the occurrences of a value: a reader can tell that two mentions are the same person or number, which is the purpose of the scope, but which also means that what is learned about one occurrence applies to all of them. A filter used on its own, rather than through a filter service, has no document, so under `DOCUMENT` each of its matches gets its own replacement.

### The `STATIC_REPLACE` Filter Strategy {id="static"}

Replaces the identified text with a given static value. Available to all filter types.

An example policy using the `STATIC_REPLACE` filter strategy:

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "STATIC_REPLACE",
               "staticReplacement": "some new value"
            }
         ]
      }
   }
}
```

### The `MAP_REPLACE` Filter Strategy {id="map"}

Replaces a detected value with a replacement from a lookup table you provide. When the value is absent from the table, an optional generator produces a replacement, and a fallback strategy is applied when the table and generator do not yield one. A detected value is never left in the clear. Available to all filter types. See [Mapped Replacement](../deidentification/mapped-replacement.md) for full details, including generators.

An example policy using the `MAP_REPLACE` filter strategy:

```
{
   "identifiers": {
      "identifiers": [
         {
            "pattern": "Acme Corp|Globex",
            "identifierFilterStrategies": [
               {
                  "strategy": "MAP_REPLACE",
                  "mappings": { "Acme Corp": "Widget Co" },
                  "mappingFiles": [ "/etc/philter/vendors.tsv" ],
                  "caseSensitive": false,
                  "fallbackStrategy": "REDACT"
               }
            ]
         }
      ]
   }
}
```

### The `MASK` Filter Strategy {id="mask"}

This strategy replaces each character of the identified text with a mask character. By default the mask character
is `*` and the masked value is the same length as the original text. Set `maskCharacter` to change the character
used. Set `maskLength` to a number to force a fixed length, or leave it as the default `SAME` to preserve the
original length. Available to all filter types.

An example policy using the `MASK` filter strategy:

```
{
   "identifiers": {
      "creditCard": {
         "creditCardFilterStrategies": [
            {
               "strategy": "MASK",
               "maskCharacter": "#",
               "maskLength": "SAME"
            }
         ]
      }
   }
}
```

### The `TRUNCATE` Filter Strategy {id="truncate"}

This strategy keeps a set number of characters of the value and replaces each of the others with
`truncateCharacter`.

| Setting | Default | Description |
| ------- | ------- | ----------- |
| `truncateLeaveCharacters` | `4` | The number of characters to keep. A value below 1 is treated as 1. |
| `truncateDirection` | `LEADING` | `LEADING` keeps the first characters; `TRAILING` keeps the last ones. |
| `truncateCharacter` | `*` | The character put in place of each removed character. |

For example, with the defaults `4111111111111111` becomes `4111************`, and with `TRAILING` it
becomes `************1111`.

Except for zip codes (below), at least one character is always replaced, so a value is never returned
unchanged: a value no longer than `truncateLeaveCharacters` keeps all but one of its characters. With the defaults, `ABCD` becomes
`ABC*` and `AB` becomes `A*` (`*BCD` and `*B` with `TRAILING`), and a single character becomes `*`.

The `TRUNCATE` filter has special behavior for the zip code filter. For zip codes the Zip will always be truncated
to 5 digits long. For example, `truncateLeaveCharacters=2` and a token of `90210-0110` will result in `90***`.
For zip codes, `truncateLeaveCharacters` is kept between 1 and 4: a value below 1 is treated as 1 and a value
above 4 is treated as 4, so at least one digit is always replaced. For example, `truncateLeaveCharacters=5` and a
token of `90210` will result in `9021*` (`*0210` with `TRAILING`).

```
{
   "identifiers": {
      "zipCode": {
         "zipCodeFilterStrategies": [
            {
               "strategy": "TRUNCATE",
               "truncateLeaveCharacters": 3
            }
         ]
      }
   }
}
```

### The `LAST_4` Filter Strategy {id="last_4"}

This strategy replaces the value with its last four letters or digits. Spaces, hyphens, dots, and other characters
are not counted and are left out, so a value gives the same result however it is grouped: both
`DE89 3704 0044 0532 0130 00` and `DE89370400440532013000` become `3000`.

A value with four or fewer digits, such as `$5.00`, could be left readable, so it is redacted as with `REDACT`, using
the strategy's `redactionFormat`. Letters are not counted when the value has a digit, since they can be a word the
filter matched with the value: `USD 12.50`, `ages 39-41`, and the phone extension `x1234` are redacted, and `x12345`
becomes `2345`. This also redacts an identifier with few digits, such as `ABCDEF12`, and an email address with one to
four digits. A value with no digits is redacted when it has four or fewer letters.

### The `ZERO_LEADING` Filter Strategy {id="zero_leading"}

Available only to zip codes, this strategy changes the first 3 digits of a zip code to be 0. For example, the zip code 90210 will be changed to 00010.

The `ZERO_LEADING` filter strategy is only available to zip code filters. An example zip code filter using the `ZERO_LEADING` filter strategy:

```
{
   "identifiers": {
      "zipCode": {
         "zipCodeFilterStrategies": [
            {
               "strategy": "ZERO_LEADING"
            }
         ]
      }
   }
}
```

### The `SAFE_HARBOR` Filter Strategy {id="safe_harbor"}

Available only to zip codes, this strategy applies the HIPAA Safe Harbor zip code rule (45 CFR 164.514(b)(2)(i)(B)). It keeps the first 3 digits when the combined population of all zip codes starting with those 3 digits is greater than 20,000 (for example, `90210` and `90210-0110` become `902`), and replaces the zip code with `000` when the population is 20,000 or fewer or when the prefix is not in the bundled data (for example, `03602` and `03602-1234` become `000`).

Populations come from the bundled 2020 US Census dataset, which is an approximation of USPS zip code populations.

The `SAFE_HARBOR` filter strategy is only available to zip code filters. An example zip code filter using the `SAFE_HARBOR` filter strategy:

```
{
   "identifiers": {
      "zipCode": {
         "zipCodeFilterStrategies": [
            {
               "strategy": "SAFE_HARBOR"
            }
         ]
      }
   }
}
```

### The `ABBREVIATE` Filter Strategy {id="abbreviate"}

This strategy replaces a detected value with the uppercase initials of its whitespace-separated words. For example, `George Washington` becomes `GW`, and `john smith` becomes `JS`. It is most useful for names (for example reducing a person's name to initials) and is available to any filter type.

An example person's names filter using the `ABBREVIATE` filter strategy:

```
{
   "identifiers": {
      "pheyes": [
         {
            "phEyeFilterStrategies": [
               {
                  "strategy": "ABBREVIATE"
               }
            ]
         }
      ]
   }
}
```

## Filter Strategy Conditions

A replacement strategy can be applied based on the sensitive information meeting one or more conditions. For example, you can create a condition such that only dates of `11/05/2010` are replaced by using the condition `token == "11/05/2010"`. The conditions that can be applied vary based on the type of sensitive information. For instance, zip codes can have conditions based on their population. Refer to each specific [filter type](filters.md) for the conditions available.

A condition compares a field to a value. The values compared with the identified text (`token`) and the context (`context`) must be in double quotes. The `token` condition supports these operators on every filter type:

| Operator | Satisfied when | Example |
|---|---|---|
| `==` | The identified text equals the value, ignoring case. | `token == "123-45-6789"` |
| `!=` | The identified text does not equal the value, ignoring case. | `token != "127.0.0.1"` |
| `startswith` | The identified text begins with the value. This comparison is case-sensitive. | `token startswith "3000"` |

The date filter also supports the `is` and `is not` operators for `token`, to tell birth and death dates apart, as in `token is "birthdate"`. See [Dates](filters/common_filters/dates.md). The street address and zip code filters support them to tell home and business addresses apart, as in `token is "residential"`. See [Street Addresses](filters/common_filters/street-address.md#differentiating-between-home-and-business-addresses).

The age filter also compares the age in years with a number written without quotes, with `<`, `<=`, `>`, `>=`, `==`, and `!=`, as in `token > 89`. See [Ages](filters/common_filters/ages.md#comparing-the-age).

The conditions of every enabled filter are checked when the policy is loaded. (A filter with `enabled` set to `false` is not loaded, so its conditions are neither checked nor evaluated.) A condition that cannot be parsed, such as one with a value that is not in double quotes (abc where `"abc"` belongs), a misspelled field, or a word where a number belongs, refuses the policy with an `InvalidPolicyConditionException` before any document is filtered with it. The message names the filter, the position of the strategy in its list, and the character where the condition stops making sense. It does not repeat the condition, since a condition can contain a sensitive value.

A condition is also refused when no strategy evaluates it, even though it parses. The grammar accepts any field with any operator, but only these are evaluated:

| Field | Operators |
|---|---|
| `token` | `==`, `!=`, and `startswith`; `is` and `is not` with `"birthdate"`, `"deathdate"`, or `"birthdate or deathdate"` on the date filter, and with `"residential"`, `"organizational"`, or `"role-unknown"` on the street address and zip code filters; `<`, `<=`, `>`, `>=`, `==`, and `!=` with a number, on the age filter only |
| `context` | `==` and `!=` |
| `confidence` | `<`, `<=`, `>`, `>=`, `==`, and `!=` |
| `population` | `<`, `<=`, `>`, `>=`, `==`, and `!=` with a whole number up to 2147483647, on the zip code filter only |

Any other condition, such as `context startswith "a"`, `token is "x"`, `token is "birthdate"` on a filter other than dates, `population > 4500` on a filter other than zip codes, `token > 89` on a filter other than ages, or any condition on `type`, refuses the policy when it is loaded, with a message naming the field and operator. Previously such a condition was never satisfied on its own, so its strategy was skipped, and after a satisfied clause joined with `and` it was ignored, so its strategy applied more widely than written.

The following is an example policy for credit cards that contains a condition to only redact credit card numbers that start with the digits `3000`:

```
{
  "identifiers": {
    "creditCard": {
      "creditCardFilterStrategies": [
        {
          "condition": "token startswith \"3000\"",
          "strategy": "REDACT",
          "redactionFormat": "{{{REDACTED-%t}}}"
        }
      ]
    }
  }
}
```

#### Evaluation Order

A filter's strategies are evaluated in the order they are listed. The first strategy that has no condition, or whose condition is satisfied, is applied, and the remaining strategies are not evaluated.

If every strategy has a condition and none is satisfied, the identified text is left unchanged. It is reported in the explanation's identified spans but not in its applied spans (`getExplanation().appliedSpans()`). In the example above, a credit card number that does not start with `3000` is left in the text as is. To transform every value a filter identifies, end the list with a strategy that has no condition:

```
"creditCardFilterStrategies": [
  {
    "condition": "token startswith \"3000\"",
    "strategy": "REDACT",
    "redactionFormat": "{{{REDACTED-%t}}}"
  },
  {
    "strategy": "MASK"
  }
]
```

A filter with no strategies defaults to `REDACT` with the redaction format `{{{REDACTED-%t}}}`.

#### Combining Conditions

Conditions can be joined through the use of the `and` keyword. When conditions are joined, each condition must be satisfied for the identified text to be filtered. If any of the conditions are not satisfied the identified text will not be filtered. Below is an example joined condition:

```
token != "123-45-6789" and context == "my-context"
```

This condition requires that the identified text (the token) not be equal to `123-45-6789` and the context be equal to `my-context`. Both of these conditions must be satisfied for the identified text to be filtered.

Conversely, conditions can be `OR`'d through the use of multiple filter strategies. For example, if we want to `OR` a condition on the token and a condition on the context, we would use two filter strategies:

```
"ssnFilterStrategies": [
  {
    "condition": "token != \"123-45-6789\"",
    "strategy": "REDACT",
    "redactionFormat": "{{{REDACTED-%t}}}"
  },
  {
    "condition": "context == \"my-context\"",
    "strategy": "REDACT",
    "redactionFormat": "{{{REDACTED-%t}}}"
  }        
]
```
