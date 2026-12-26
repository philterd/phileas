# Tracking Numbers

## Filter

This filter identifies tracking numbers in text. FedEx, UPS, and USPS tracking number formats are supported.

UPS tracking numbers are recognized as `1Z` followed by 16 letters or digits, `T` followed by 10 digits, or 26 digits. A standalone 9-digit number is not detected as a UPS tracking number.

USPS tracking numbers are recognized as a continuous string of digits (for example, `9400100000000000000000`).

Tracking numbers are also recognized in the groups carriers print on labels, receipts, and emails, without setting `allowSpaces`:

| Carrier | Printed form                                                    | Example                       |
|---------|-----------------------------------------------------------------|-------------------------------|
| UPS     | `1Z` followed by groups of 3, 3, 2, 4, and 4 letters or digits  | `1Z 999 AA1 01 2345 6784`     |
| USPS    | 20 digits in groups of four                                     | `9400 1000 0000 0000 0000`    |
| USPS    | 22 digits in groups of four with a final group of two           | `9400 1000 0000 0000 0000 00` |
| FedEx   | 12 digits in groups of four                                     | `1234 5678 9012`              |

Because groups of digits are common in other text, a printed UPS or FedEx form is detected only when one of the filter's contextual terms (`tracking`, `shipment`, `shipping`, `mailing`, `sent`, or `delivered`) is within the window around it. A printed USPS form, which starts with `92`, `93`, `94`, or `95` and has an exact length, is detected without a contextual term. A printed form inside a longer grouped number, such as `1234 5678 9012 3456`, is not detected, so a match does not end before the last group of a number.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                        | Description                                                                                                                                                                                                  | Default Value                                            |
|----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `trackingNumberFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                        | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                        | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `allowSpaces`                    | When `true`, a tracking number written with single spaces between groups of characters (for example, `1Z 999 AA1 01 2345 6784` or `1234 5678 9012`) is also detected, for every enabled carrier. Because a space may fall between any two characters, short numeric formats are more likely to match other numbers written in groups. | `false`                                                  |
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

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

## Example Policy

```
{
   "identifiers": {
      "trackingNumber": {
         "trackingNumberFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
