# Employer Identification Numbers (EIN)

## Filter

This filter identifies US Employer Identification Numbers (EIN), the federal tax ID, in the canonical form `NN-NNNNNNN` (two digits, a hyphen, then seven digits) such as `12-3456789`.

The hyphenated form, and the same form with a dot in place of the hyphen (`12.3456789`), is detected with no cue word. The separator after the second digit is what distinguishes an EIN from an SSN (whose canonical form hyphenates after the third and fifth digits), so an EIN written with a space (`82 1234567`) or with no separator (`821234567`) is detected only when a cue word is near it: `EIN`, `FEIN`, `Employer Identification Number`, `Tax ID`, or `TIN`, within the filter's window of words on either side of the number. Without a cue word those forms are ambiguous with an SSN and are not claimed as an EIN, so with both filters on the cue word decides the type: `EIN 821234567` is an EIN and `SSN 821234567` is an SSN. This is the only filter that detects the `NN-NNNNNNN` form: the [SSN filter](ssns-and-tins.md) does not, so a policy must enable `ein` to detect EINs.

### Separators

In place of the ASCII hyphen the filter also accepts the soft hyphen (U+00AD), the dashes U+2010 through U+2015 (which include the non-breaking hyphen U+2011), the minus sign (U+2212), and the small and fullwidth hyphen-minus forms (U+FE58, U+FE63, U+FF0D), the same hyphens the SSN filter accepts. The hyphen may have horizontal whitespace before it, after it, or both, as in `12 - 3456789`.

A dot may take the hyphen's place, as in `12.3456789`. A dotted EIN may not be part of a longer run of dotted numbers, such as `1.12.3456789` or `12.3456789.5`, and a period that ends a sentence is not part of the span. A decimal number with two digits before the point and exactly seven after, such as a map coordinate like `40.7127753`, has the same form and is detected as an EIN, so a dotted value has a confidence of `0.7` instead of `0.9`, and `0.75` with a contextual term such as `EIN` near it. A strategy with the condition `confidence >= 0.75` redacts a dotted value only when a term is near it. Slashes are not accepted.

An EIN wrapped across a line break is detected when the break follows the hyphen:

```
EIN: 12-
3456789
```

Indentation on the continuation line is allowed. The span covers the whole EIN, line break included, and its offsets index into the original text, since the input is not normalized before matching.

The following are not detected:

* An EIN inside a longer token joined by hyphens, such as `45-6789123` in `123-45-6789123-45-6789` or `12-1234567` in `12-1234567-8`. A hyphen next to the start or end of a match (the ASCII hyphen, the soft hyphen, U+2010 through U+2012, the minus sign, or the small or fullwidth hyphen-minus) counts as part of a longer token, as a letter or digit does. An en dash, em dash, horizontal bar, or small em dash next to an EIN is treated as punctuation, so an EIN followed directly by an em dash (U+2014), or a range of two EINs joined by an en dash (U+2013), is still detected.
* A spaced or unseparated EIN with no cue word near it, such as `82 1234567` on its own.
* A line break that no hyphen precedes, or a break inside the seven digits.
* Digits outside ASCII, such as fullwidth or Arabic-Indic digits.

When `splitting` is enabled with the `newline` method, a wrapped EIN falls across two pieces and is not detected at the default `overlap` of `0`. Set an `overlap` at least as long as the EIN to keep it detectable.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter             | Description                                                                                                                                                                                                  | Default Value                                            |
|-----------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `einFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `onlyValidPrefixes`   | When `true`, only detect EINs whose two-digit prefix is one the IRS currently issues. This reduces false positives on format-valid but non-issued numbers. A prefix added by the IRS after this release is recognized only once the engine's prefix list is updated. | `false`                                                  |
| `enabled`             | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`             | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`          | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`            | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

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
| `LAST_4`              | Replace the sensitive text with just the last four characters of the text.                                          |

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
      "ein": {
         "onlyValidPrefixes": true,
         "einFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

The `ein` filter requires redaction policy schema 1.2.0.
