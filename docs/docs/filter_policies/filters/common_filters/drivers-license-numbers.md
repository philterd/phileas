# Driver's License Numbers

## Filter

This filter identifies U.S. driver's license numbers in the formats of all 50 states and the District of Columbia.

Many states issue license numbers that are only digits, such as `194784357`, which cannot be told apart from a house
number, ZIP code, or amount by their shape. A match that contains no letters is identified only when one of these
contextual terms appears within `windowSize` words of it, ignoring case and punctuation: `license`, `licence`, `lic`,
`driver`, `drivers`, or `driver's`. `DL`, `D.L.`, and `DLN` also count, but only in capitals, because lowercase `dl` or
`dL` is usually the deciliter unit. For example, `194784357` is identified in
`Driver's license 194784357` and `DL# 194784357` but not in `the number is 194784357`.

A match of one letter followed by three to six digits, such as `B204`, `A1234`, or `A123456`, also needs a contextual
term. The Nebraska, Missouri, and West Virginia formats accept that shape, but so do room, suite, model, and part
numbers, and ICD-10 diagnosis codes written without their dot, such as `E1165` for `E11.65`, as they often are in
claims and billing data. So `A1234` is identified in `Nebraska license A1234` but not in `Suite B204, Room A1234`.
Any other match that contains a letter, such as `D1234567` or `AB123456`, is identified without a contextual term.

A match must contain a digit. The Washington format accepts any 12 capital letters or digits, so this rule keeps a
word such as `CONFIDENTIAL` or `PARTICIPANTS` from being identified as a license.

A match that needs a contextual term is not identified when it follows a hyphen joined to a word with a letter in it,
since it is then the end of another identifier rather than a license number. So in
`Driver's license 1234567 and AB-1234`, only `1234567` is identified, not the `1234` of `AB-1234`. A label before the
number does not count as such a word: a contextual term (`DL-1234567`), a U.S. state or territory code (`TX-12345678`),
or `ID`, `No`, `Nr`, or `Num`. Neither does a number before the hyphen, so both ends of a range such as
`1234567-1234569` are identified, nor another match of this filter, so each group of a license printed with hyphens, as
in `Driver's license S530-4567-8901`, is identified. These labels count in any case, so `dl-1234567` is identified when
another contextual term is in its window, as in `Driver's license dl-1234567`.

A contextual term joined to the number by a hyphen counts as the contextual term a match needs, so `DL-1234567`,
`DLN-1234567`, `Lic-1234567`, and `License-1234567` are identified with no other term in the window. The terms that
count this way are the single words `DL`, `DLN`, `lic`, `license`, `licence`, `driver`, and `drivers`. `D.L.-1234567`
and `Driver's-1234567` do not count, and neither does a term joined by an en dash. `DL` counts only in capitals, as it
does in the window, so `dl-1234567` on its own is not identified, since a lowercase `dl` is usually the deciliter unit.

This applies to every match that needs a contextual term, including a short number or a letter and a few digits, so
`DL-1234` and `LIC-4520` are identified even when they are a flight number or a part number. A term inside a longer
hyphenated identifier also counts, so the `1234567` of `XY-DL-1234567` is identified.

Each group of a license printed with hyphens after a joined term is identified too, as in `DL-1234-5678-9012`. Only a
hyphen continues the number: in `Flight DL-1234 2024`, the `2024` after the space is not identified.

The `%l` variable in a `redactionFormat` is replaced with an empty string for this filter, not with a state. Many states
use the same number formats, so the state of the format that matched may not be the state that issued the license.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                        | Description                                                                                                                                                                                                  | Default Value                                            |
|----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `driversLicenseFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                        | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                        | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`                     | Sets the size of the window (in terms) surrounding a span to look for contextual terms. An all-digit match is identified only when a contextual term is in this window. If set, this value overrides the value of `span.window.size` in the configuration. | The value of `span.window.size` which is by default `5`. |
| `priority`                       | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                                                                                         |
|-----------------------|---------------------------------------------------------------------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.                                                                      |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value.                                                            |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.                                                                      |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.                                                                |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.                                                              |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac). |
| `FPE_ENCRYPT_REPLACE` | Replace the sensitive text with a value generated by [format-preserving encryption](../../filter_strategies.md#fpe) (FPE) |
| `LAST_4`              | Replace the sensitive text with just the last four letters or digits of the text; separators are not counted.                                          |

### Conditions

Each filter strategy may have one condition. See [Conditions](#conditions) for details.

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

### Limitations

* **A contextual term can belong to a different value.** The rule checks only that a contextual term is near an
  all-digit match, not that the term describes it. In `Driver's license on file. Address: 1234 Oak Street`, the house
  number `1234` is within the window of `license` and is redacted as a driver's license number. To avoid this, also
  enable the [street address](street-address.md) and [ZIP code](zip-codes.md) filters, which identify those values as
  addresses and ZIP codes instead, or add an `ignoredPatterns` entry for the shapes to skip, such as `\d{4,5}`. An
  ignored pattern must match the whole value, so `\d{4,5}` does not skip `12345678`, but it does skip a real 4 or
  5 digit license.
* **A license number after a prefix that is not a label is not identified.** The hyphen rule above cannot tell an
  unfamiliar prefix from another identifier, so the number in `License: D-1234567` or `License: WA-SMITHJ-1234567`
  is not identified. Validate the output against your own documents, and add a pattern for the forms they use if
  needed.
* **A group of fewer than four digits is not identified on its own.** A license printed in groups is identified group
  by group, so a short final group, such as the `23` of the Wisconsin form `S530-4567-8901-23`, is not redacted.
* **A label farther away than `windowSize` words is not seen.** On a form where `Driver's license` is a heading several
  lines above the number, the number has no contextual term in its window and is not identified. Increase
  `windowSize` for such documents, which also lets more unrelated numbers pick up a nearby contextual term.

## Example Policy

```
{
   "identifiers": {
      "driversLicense": {
         "driversLicenseFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
