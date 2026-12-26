# Financial Account Numbers

## Filter

This filter identifies bank, brokerage, and loan account numbers. They have no common format, so a number is detected only when it follows a cue word such as `Account`. Detected values are reported with the span type `financial-account`. [Credit card numbers](creditcards.md), [IBANs](iban-codes.md), and [bank routing numbers](bank-routing-numbers.md) have their own filters.

By default a value is 6 to 17 digits, with at most one space or hyphen between two digits, such as `884122107`, `8841-22107`, or `8841 22107`. Only the digits are counted. An account number with letters in it, or with no cue word before it, is not detected by default. Use `patterns` for other formats.

The filter finds numbers labeled as accounts. It cannot tell a bank account from another kind, so a customer or utility account number after `Account` is detected too.

The default cue words are `account`, `acct`, `a/c`, `loan no.`, `loan number`, and `loan #`. `Account No.` and `Acct. #` are covered by `account` and `acct`.

### Cue Words

A value is detected only when a cue word appears within `windowSize` tokens before it. A cue word after the value does not count. In a PDF, a cue word on a line before the value on the same page counts, and tokens are counted across lines in the order the page is read. Cue words match case-insensitively as whole words, and a cue word of several words matches as a phrase. A `#` may follow a word with no space, so the cue word `loan #` also matches `Loan#`. A cue word may be followed by punctuation, such as `Account:`, and punctuation at the end of a cue word is optional in the text. The cue word itself is not part of the detected value.

### Several Numbers in a Row

Digits joined by single spaces or hyphens after a cue word can be more than one number. The default pattern divides them:

* A credit card number, IBAN, or bank routing number is set apart when its filter is in the policy and enabled. With the bank routing number filter, `Account 111000025 884122107` is a bank routing number and an account number. A number is not set apart when that would leave 1 to 5 digits on either side of it, so `account 111000025-01` is one account number.
* When the other digits add up to more than 17, each account number is as many whole groups of digits as fit, so `account 884122107 5551234567` is two account numbers. Each needs the cue word within `windowSize` tokens before it.
* Fewer than 6 digits left at the end are part of the number before them, even when that makes it longer than 17 digits, so `account 884122107 555-123-4567` is one value. In the same way, fewer than 6 digits at the start are part of the number after them.
* A single group of more than 17 digits is not detected.
* A first or last group is left out when it is part of an amount of money, a value with letters in it, or, when it has fewer than 6 digits, a date, time, or decimal. So in `account 884122107 12/27`, the value is `884122107`.

A number next to an account number and joined to it by one space can become part of it, such as a house number, and `LAST_4` then keeps the last four digits of the whole value.

### Overlaps

A value gives way to a [credit card number](creditcards.md), [IBAN](iban-codes.md), or [bank routing number](bank-routing-numbers.md) that covers it whole, whatever the filters' `priority`. About one in ten 9-digit account numbers passes the routing number checksum and is reported as a bank routing number when that filter is in the policy.

A value also gives way to an [SSN or ITIN](ssns-and-tins.md), [EIN](ein.md), Canadian SIN, [phone number](phone-numbers.md), [date](dates.md), or [ZIP+4 code](zip-codes.md) that covers it whole, when it is written with that type's usual groups of digits. So in `Account holder SSN 123-45-6789` the value is an SSN. Written any other way, a value after a cue word is an account number, even when one of those filters or the [NPI](npi.md) filter also finds it, as in `ACCOUNT 884122107` or `Account 8032 0559 10`.

Where a value overlaps one found by another cue word filter, such as the [medical record number](medical-record-numbers.md) filter, it takes the type of the filter whose cue word is nearest before it. A value that another filter leaves unchanged, for example because it is ignored, does not take priority.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                            | Description                                                                                                                                                                 | Default Value                                            |
|--------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `financialAccountFilterStrategies` | A list of filter strategies.                                                                                                                                                | None                                                     |
| `patterns`             | A list of Java regular expressions for the value. When set, they replace the default pattern (6 to 17 digits), and their matches are not divided. Each pattern is checked when the policy is loaded and has the same match timeout as a [custom identifier's](../custom_filters/identifier.md) pattern. | The default pattern |
| `cueWords`             | A list of cue words. They are added to the default cue words unless `defaultCueWords` is `false`. | None |
| `defaultCueWords`      | Whether the default cue words are used along with `cueWords`. `false` requires at least one entry in `cueWords`; a policy that sets it to `false` with no cue words is refused when it is loaded. | `true` |
| `enabled`              | When set to false, the filter will be disabled and not applied                                                                                                              | `true`                                                   |
| `ignored`              | A list of terms to be ignored by the filter.                                                                                                                                | None                                                     |
| `windowSize`           | The number of tokens before a value in which a cue word must appear. If set, this value overrides the value of `span.window.size` in the configuration. | The value of `span.window.size` which is by default `5`. |
| `priority`             | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. It does not override the precedence of the filters listed under [Overlaps](#overlaps). | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                                                                                         |
|-----------------------|---------------------------------------------------------------------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.                                                                      |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value.                                                          |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.                                                                      |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.                                                                |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.                                                              |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac). |
| `FPE_ENCRYPT_REPLACE` | Replace the sensitive text with a value generated by [format-preserving encryption](../../filter_strategies.md#fpe) (FPE) |
| `LAST_4`              | Replace the sensitive text with just the last four letters or digits of the text.                                   |

### Conditions

Each filter strategy may have one condition. See [Conditions](#conditions) for details.

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

## Example Policy

This policy keeps the last four digits of account numbers, after the default cue words or `Escrow`, and redacts bank routing numbers:

```
{
   "identifiers": {
      "financialAccount": {
         "cueWords": [
            "Escrow"
         ],
         "financialAccountFilterStrategies": [
            {
               "strategy": "LAST_4"
            }
         ]
      },
      "bankRoutingNumber": {
         "bankRoutingNumberFilterStrategies": [
            {
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

The `financialAccount` filter requires redaction policy schema 1.4.0 as bundled with PhiSQL 1.9.0 or later.
