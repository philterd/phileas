# Passport Numbers

## Filter

This filter identifies US passport numbers in text: nine-digit numbers, numbers that start with one of the two-digit prefixes of older passport books, and the number of the next generation passport book, issued since 2021, which is [a letter followed by eight digits](https://travel.state.gov/en/passports/apply/help/security-design.html), such as `A12345678`. A value that matches one of the filter's two-digit prefix patterns or the next generation pattern needs a passport cue word within `windowSize` tokens before it: `passport` or `passports`, or a joined form such as a key in JSON, CSV, or a log: `passport-number`, `passport-no`, `passport_number`, `passport_no`, `passportnumber`, or `passportno`, in any case, so `passportNumber` counts. A nine-digit number is identified without one, and so is a value that is the whole text filtered, such as a CSV field or an Excel cell, which is detected on its own, without its column's header.

Spans from this filter have the classification `US`, which is also the `%l` of a redaction format. It means the value has the shape of a US passport number, not that the US issued it: other countries' nine-digit passport numbers are labelled `US` too.

A letter followed by eight digits is also a driver's license number format in some states. When the [driver's license filter](drivers-license-numbers.md) is enabled too, a value after a passport cue word, or that is the whole text filtered, is identified as a passport number, and any other as a driver's license number.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                        | Description                                                                                                                                                                                                  | Default Value                                            |
|----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `passportNumberFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                        | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                        | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`                     | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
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

| Conditional      | Description                                                              | Operators                          |
|------------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`          | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `CONTEXT`        | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE`     | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

## Example Policy

```
{
   "identifiers": {
      "passportNumber": {
         "passportNumberFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
