# Credit Cards

## Filter

This filter identifies credit cards such as `378282246310005` in text. A number may have spaces or hyphens between its digits.

With `onlyValidCreditCardNumbers`, the default, a number is identified when it passes the [Luhn](https://en.wikipedia.org/wiki/Luhn_algorithm) check and begins with the digits, and has the length, of one of these networks:

| Network          | Begins with                                                  | Digits       |
|------------------|--------------------------------------------------------------|--------------|
| American Express | 34, 37                                                       | 15           |
| Diners Club      | 300 to 305, 3095, 36, 38, 39                                 | 14 to 19     |
| Discover         | 6011, 644 to 649, 65                                         | 16 to 19     |
| JCB              | 35                                                           | 16 to 19     |
| JCB              | 1800, 2131                                                   | 15           |
| Maestro          | 5018, 5020, 5038, 5893, 6304, 6390, 67                       | 12 to 19     |
| MasterCard       | 51 to 55, 2221 to 2720                                       | 16           |
| Mir              | 2200 to 2204                                                 | 16 to 19     |
| RuPay            | 508, 60, 65, 81, 82                                          | 16           |
| UnionPay         | 62                                                           | 16 to 19     |
| Visa             | 4                                                            | 13, 16, 19   |

Some numbers that are not cards pass these checks by chance, such as order, account, or transaction numbers. About one number in ten passes the Luhn check, so the share of random numbers identified as cards depends on how many begin like a card of their length:

| Digits | Random numbers identified |
|--------|---------------------------|
| 12     | about 0.1%                |
| 13     | about 1.1%                |
| 14     | about 0.5%                |
| 15     | about 0.7%                |
| 16     | about 3.1%                |
| 17     | about 0.8%                |
| 18     | about 0.8%                |
| 19     | about 1.8%                |

A security code that follows a card after only a space is sometimes redacted with it. For example, `4111 1111 1111 1111 003` passes the checks as a 19-digit Visa number, so the whole value is identified, where `4111 1111 1111 1111 123` is identified as the card alone. A comma or other punctuation between the card and the code keeps the code out of the span.

With `onlyValidCreditCardNumbers` set to `false`, any number of 12 to 19 digits is identified as a credit card, including account numbers, order numbers, and other numbers that are not cards. Digits that follow a card after a space, such as an expiration date or a security code, can be redacted with it, in whole or in part: with `4111 1111 1111 1111 12/27`, the `12` is redacted with the card and the `/27` is left.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                    | Description                                                                                                                                                                                                                                                                                                                                                                                                 | Default Value                                            |
|------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `creditCardFilterStrategies` | A list of filter strategies.                                                                                                                                                                                                                                                                                                                                                                                | None                                                     |
| `enabled`                    | When set to false, the filter will be disabled and not applied                                                                                                                                                                                                                                                                                                                                              | `true`                                                   |
| `ignored`                    | A list of terms to be ignored by the filter.                                                                                                                                                                                                                                                                                                                                                                | None                                                     |
| `onlyValidCreditCardNumbers` | When set to true, only numbers that pass the Luhn check and match a network in the table above will be filtered.                                                                                                                                                                                                                                                                                            | `true`                                                   |
| `ignoreWhenInUnixTimestamp`  | When set to true, only credit card numbers that do not match the pattern for a Unix timestamp will be filtered.                                                                                                                                                                                                                                                                                             | `false`                                                  |
| `onlyWordBoundaries`         | When set to true, only credit card numbers at [regex word boundaries](https://www.regular-expressions.info/wordboundaries.html) are considered. If `false` then preceding and succeeding characters will be ignored for numbers of 13 to 16 digits, so such a number is also found inside a longer run of digits or next to letters. Numbers of 12 or 17 to 19 digits are found only at word boundaries either way. This can have performance impacts on large documents with many large numbers in them. The `onlyValidCreditCardNumbers` option must be set to `true` for this parameter to have effect. | `true`                                                   |
| `windowSize`                 | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                                                                                                                                                                                                                  | The value of `span.window.size` which is by default `5`. |
| `priority`                   | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical.                                                                                                                                                                                                | `0`                                                      |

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
      "creditCard": {
         "onlyValidCreditCardNumbers": false,
         "onlyWordBoundaries": false,
         "creditCardFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
