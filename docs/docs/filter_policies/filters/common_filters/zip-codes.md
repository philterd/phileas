# Zip Codes

## Filter

This filter identifies zip codes in text.

Five digits joined by a hyphen to a letter or digit before them, as in a case number such as `2026-00847` or a reference code such as `FR-48213`, are part of a longer identifier and are not identified as a zip 
code. Both zip codes of a range such as `02116-02118` are still identified. Five digits right after a digit and a period, such as the `14159` of `3.14159`, are the decimal places of a number and are not identified as a zip code. A zip code after a period with no digit before it, as in `Ship to Apt. 90210`, is still identified. 

The extension of a ZIP+4 code may follow the ASCII hyphen, a Unicode hyphen (U+2010, U+2011, or U+2012), the minus sign, the soft hyphen, the small or fullwidth hyphen-minus, or an en dash, as in `02116–1234`. Four digits after a space, as in `02116 1234`, are not part of the zip code, since they are more often another number, such as a year or a count.

Please note that the information used to map a zip code to a population is derived from publicly available 2020 US Census data. This bundled population data is an approximation and will most likely not be exact.
Please use the `SAFE_HARBOR` strategy and the `POPULATION` conditional with this in mind.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                 | Description                                                                                                                                                                                                                                                                                  | Default Value                                            |
|---------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `zipCodeFilterStrategies` | A list of filter strategies.                                                                                                                                                                                                                                                                 | None                                                     |
| `enabled`                 | When set to false, the filter will be disabled and not applied                                                                                                                                                                                                                               | `true`                                                   |
| `ignored`                 | A list of terms to be ignored by the filter.                                                                                                                                                                                                                                                 | None                                                     |
| `requireDelimiter`        | When set to false, the filter will not require a dash in 9 digit zip codes, e.g. 12345-6789. Setting to false may increase the number of zip code false positives.                                                                                                                           | `true`                                                   |
| `windowSize`              | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                                                                                                   | The value of `span.window.size` which is by default `5`. |
| `priority`                | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical.                                                                                 | `0`                                                      |
| `validate`                | When set to true, the database of zip codes from the US census will be checked for the first 5 digits of the zip code. If not found, the span will be marked as not applied. Use this with caution as US zip codes can change frequently and the database included may not be comprehensive. | `false`                                                  |

Releases before 4.3.0 required the singular `zipCodeFilterStrategy` for this filter. That name is
still accepted, so existing policies do not have to change, but use `zipCodeFilterStrategies` in
new policies.

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                                                                                                                                                            |
|-----------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.                                                                                                                                         |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value.                                                                                                                               |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.                                                                                                                                         |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.                                                                                                                                   |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.                                                                                                                                 |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac).                                                                |
| `TRUNCATE`            | Replace the sensitive text by removing everything except `x` characters. (Set the number of characters to leave, from 1 to 4, using the `truncateLeaveCharacters` parameter of the filter strategy.) |
| `ZERO_LEADING`        | Replace the sensitive text by zeroing the first 3 digits.                                                                                                                              |
| `SAFE_HARBOR`         | Apply the HIPAA Safe Harbor zip code rule: keep the first 3 digits when the population for those 3 digits is greater than 20,000, and replace the zip code with `000` otherwise.       |

### Conditions

Each filter strategy may have one condition. See [Conditions](#conditions) for details.

Please note that the information used to map a zip code to a population is derived from publicly available 2020 US
Census data and is an approximation. Please use the `POPULATION` conditional with this in mind.

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `TOKEN`      | Whether the zip code's address is residential or organizational. See below. | `is`, `is not`                  |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |
| `POPULATION` | Compares the population of the zip code against the 2020 US Census values, with a whole number up to 2147483647. A larger number refuses the policy when it is loaded. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

#### Differentiating Between Home and Business Addresses

A zip code is `residential`, `organizational`, or `role-unknown`, as in `token is "organizational"`. It has the class of
the [street address](street-address.md#differentiating-between-home-and-business-addresses) before it, when exactly one
street address ends within the filter's `windowSize` words before the zip code. Otherwise it is `role-unknown`. Cue words
around the zip code itself are not looked for.

The street address is found whether or not the policy redacts street addresses, and its class is decided with the
`streetAddress` filter's `classCues`, `windowSize`, and
[`classifications`](street-address.md#asking-a-decision-model), even when that filter is disabled. A street address and
its zip code are sent to a decision model once, and the zip code's span in the explain output has the street address's
`classDecision`.

The street address must be in the text around the zip code. In a PDF, that is the zip code's column on its page, across
lines and paragraphs, so a zip code on the line below its street address takes the address's class.

## Example Policy

```
{
   "identifiers": {
      "zipCode": {
         "zipCodeFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
