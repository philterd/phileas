# Currency

## Filter

This filter identifies monetary amounts in text written with a currency symbol (`$`, `€`, `£`, `¥`, `₹`), an ISO 4217 currency code before or after the amount with an optional `k`, `M`, or `bn` suffix, or a currency name after the amount with an optional nationality adjective (such as `5,000 euros`, `100 dollars`, `$100 dollars`, `.50 dollars`, `20 British pounds`, `20 pounds sterling`, `235,000 Swedish crowns`, `50,000 Austrian schillings`, or `10,000 French francs`).

Some codes and names are also words, abbreviations, or names, so they are identified only in these forms:

* `USD`, `EUR`, `GBP`, `JPY`, `CAD`, `AUD`, and `INR` are identified in any case.
* `SEK`, `NOK`, `CZK`, `HUF`, `NZD`, `HKD`, `SGD`, `KRW`, `MXN`, `BRL`, `ZAR`, `BGN`, `ISK`, `UAH`, and `HRK` must be uppercase, so `500 sek` is not identified.
* `DKK`, `PLN`, and `CNY` must be uppercase. Before the amount, they follow the same rules as `CHF`, `RUB`, `TRY`, and `RON` below, so `PLN 3,000` is identified, while `PLN 2 weeks`, `CNY 2026`, `PLN 250.5`, and `PLN 3,000 years` are not. After the amount, as in `500 DKK` or `2.5 PLN`, any number is identified.
* `CHF`, `RUB`, `TRY`, and `RON` must be uppercase and require a comma or period in the number with two or three digits after the last one, as in `CHF 3,000`, `3,000 CHF`, or `TRY 250.50`, so `CHF 500` and `CHF 2.5 years` are not identified. Any decimal is identified before a `k`, `M`, or `bn` suffix, as in `CHF 1.5M`. A code before the amount is not identified when the amount is followed by a unit of dosage, length, or time (`TRY 2.5 MG`, `RUB 0.5 TSP`, `TRY 3,000 steps`) or by a word in capitals (`TRY 2,000 STEPS DAILY`). A code after the amount is not identified when it is followed by a word in capitals or when the amount follows a word in capitals, as a lab value does (`BNP 1,200 CHF exacerbation`). The pronoun `I` does not count as a word in capitals, so `Paid 3,000 CHF I think` is identified.
* A nationality adjective must be capitalized (`Polish` or `POLISH`), so `2 polish crowns` is not identified.
* `pounds` requires a nationality adjective or `sterling`, `crowns` requires a nationality adjective, and neither is identified after `US`, `U.S.`, or `American`, so `200 US pounds` is not identified. `marks` requires `German`, `Deutsche`, or `Finnish`.
* Without a nationality adjective, `Cent` and `Rand` in title case are read as names, as in `50 Cent` or `3 Rand`, and are not identified. Other currency names are identified in title case too, as in `100 Euros` or `20 Pounds Sterling`.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                  | Description                                                                                                                                                                                                  | Default Value                                            |
|----------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `currencyFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                  | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                  | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`               | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`                 | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                              |
|-----------------------|----------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.           |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value. |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.           |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.     |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.   |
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
      "currency": {
         "currencyFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
