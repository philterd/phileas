# Social Security Numbers (SSN)

## Filter

This filter identifies US Social Security Numbers (SSN) such as `123-45-6789` and `123456789` in text.

A value in the form `NN-NNNNNNN` (two digits, a hyphen, then seven digits) is an Employer Identification Number and is not reported by this filter; use the [EIN filter](ein.md) to detect it. When both filters are enabled, nine digits with no separator are reported as an EIN when a cue word such as `EIN` or `Tax ID` is directly before them. See [Cue Words](ein.md#cue-words).

An SSN-shaped value beginning with 9 is never reported by this filter. Those values are Individual Taxpayer Identification Numbers; use the [ITIN filter](itin.md) to detect them.

The filter's contextual terms are `ssn`, `social security`, and `ssid`. A value with one of them nearby has a confidence `0.05` higher (see [Filters](../../filters.md)). For how a value that the [Canadian SIN filter](canada-sin.md) also matches is reported, see that page.

### Separators

Between the digit groups of an SSN the filter accepts a hyphen, a dot, a single horizontal
whitespace character (a space, a tab, or a non-breaking space), or nothing at all. In place of the
ASCII hyphen it also accepts the soft hyphen (U+00AD), the dashes U+2010 through U+2015 (which
include the non-breaking hyphen U+2011), the minus sign (U+2212), and the small and fullwidth
hyphen-minus forms (U+FE58, U+FE63, U+FF0D). A hyphen may have horizontal whitespace before it, after
it, or both, as in `123 - 45 - 6789`, which OCR output often gives.

Both separators must be the same kind: both hyphens, both dots, both single whitespace characters,
or both absent. So `123-45-6789`, `123 - 45 - 6789`, `123.45.6789`, `123 45 6789`, and `123456789`
are detected, but `123-456789`, `12345-6789`, `123 45-6789`, and `123.45-6789` are not. This keeps a
ZIP+4 code such as `52168-1208` from being reported as an SSN. The two hyphens may be different
hyphen characters, such as an ASCII hyphen and a non-breaking hyphen. The [ITIN](itin.md) and
[Canadian SIN](canada-sin.md) filters follow the same rule.

A dotted identifier may not be part of a longer run of dotted numbers, such as an IP address or a
version string: `123.45.6789` in `10.123.45.6789` or `123.45.6789.1` is not detected. A period that
ends a sentence is not part of the span. Slashes are not accepted between groups, because digit
groups joined by slashes are far more often dates, fractions, or case and reference numbers.

Ordinary numbers can take a dotted identifier's shape, so a dotted value has a confidence of `0.7`
instead of the `0.9` of the forms with hyphens, with a single space, or with nothing between the
groups. A contextual term near it, such as an `SSN` label, raises it by `0.05` to `0.75`. The lower
confidence does not stop a dotted value from being redacted: a strategy without a condition applies
whatever the confidence (see [Filter Strategy Conditions](../../filter_strategies.md#filter-strategy-conditions)).
A strategy with the condition `confidence >= 0.75` redacts a dotted value only when a term is near it,
and still redacts the other forms.

An identifier wrapped across a line break is detected when the break follows a hyphen:

```
SSN: 078-05-
1120
```

Indentation on the continuation line is allowed. The span covers the whole identifier, line break
included, and its offsets index into the original text, since the input is not normalized before
matching.

The following are not detected:

* A line break that no hyphen precedes, so digits on separate lines are not joined into an
  identifier.
* A break inside a digit group, such as `078-05-11` followed by `20` on the next line.
* Digits outside ASCII, such as fullwidth or Arabic-Indic digits.
* More than one whitespace character between groups.

When `splitting` is enabled with the `newline` method, a wrapped identifier falls across two pieces
and is not detected at the default `overlap` of `0`. Set an `overlap` at least as long as the
identifier to keep it detectable.

### SSNs written together

Two or more SSNs written with nothing between them, such as `123-45-6789123-45-6789`,
`123456789456789012`, or `123-45-6789456789012`, are each reported as their own span, so the text
becomes `{{{REDACTED-ssn}}}{{{REDACTED-ssn}}}`. A strategy that derives the replacement from the value,
such as `HMAC_SHA256_REPLACE`, gives each SSN its own replacement, the same one it gets when written on
its own. Up to eight SSNs in a row are detected this way. A longer run, or one that does not divide
into whole SSNs, such as `123-45-67891`, is not detected, so no fragment of it is reported as an SSN.

### One digit to a box

The SSN fields on Form 1040 are combs, one digit to a box, so the text of a filled form reads
`5 1 2 4 8 7 3 2 9`. Nine digits with one horizontal whitespace character (a space, a tab, or a
non-breaking space) between each are detected, with the same exclusions: an area of `0 0 0` or
`6 6 6` or one beginning with `9`, a group of `0 0`, and a serial of `0 0 0 0`. The span covers the
nine digits and the spaces between them. A match may not be part of a longer run of digits written
this way, so eight or ten such digits produce no span. A form may print the boxes in groups of 3, 2,
and 4, so the two gaps between the groups may instead be two or three spaces, or a hyphen with or
without a space on each side, as in `5 1 2  4 8  7 3 2 9` or `5 1 2 - 4 8 - 7 3 2 9`, as long as both
gaps are the same. In place of the ASCII hyphen the form may print any of the substitutes listed in
[Separators](#separators), such as the en dash on Form W-7, but here both must be the same character.
Digits with a wider gap anywhere else are not joined. So an SSN whose text runs into another single
digit, such as a box number that follows it on a Form W-2 (`5 1 2 4 8 7 3 2 9 1 Wages`), is not detected. The [ITIN filter](itin.md)
detects nine such digits beginning with 9 the same way.

In a PDF, the digits of a comb are read as one line of spaced digits when the space between each digit and the next is
no more than 1.5 em, 1.5 times the digits' font size, so the SSN is detected and redacted across all nine boxes. Where
the space is wider, as with small digits in wide boxes or extra space between groups of boxes, the digits are read as
separate pieces (see [How a PDF's Text Is Read](../../pdf.md#how-a-pdfs-text-is-read)), so the SSN may not be detected.

Any nine single digits written this way match, such as a row of scores in a table, so these spans
have a confidence of `0.75` instead of the `0.9` of the forms with hyphens, with a single space, or
with nothing between the groups. A strategy condition can tell them apart: a strategy with the
condition `confidence >= 0.9` applies only to those forms. A contextual term near a value, such as an
`SSN` label, raises its confidence by `0.05` (see [Filters](../../filters.md)), to `0.8` for this
form, so such a condition still leaves an SSN written one digit to a box in a form field unredacted.

Fields side by side, as in the dependents table on Form 1040, can read as one run with a single space between every
digit: `5 1 2 4 8 7 3 2 9 2 1 7 4 5 6 8 0 3`. A run of 18, 27, or 36 digits is detected as two, three, or four values,
each with its own span, when every nine digits in it are a valid SSN or an ITIN. The `ssn` filter reports the SSNs and the
[`itin` filter](itin.md) the ITINs, so enable both to redact a run that has both. A run of any other length, or with a
value that fails the checks, is not detected. Most rows of exactly 18, 27, or 36 single digits, such as scores in a
table, also divide this way, so these spans have a confidence of `0.7`, or `0.75` with a contextual term near the value.
A strategy condition such as `confidence >= 0.75` leaves out those with no term near them.

`TRUNCATE` counts the spaces as characters, so it leaves fewer digits of a spaced value visible.
`LAST_4` does not count them, so it keeps the last four digits.

### Unevenly spaced digits from OCR

OCR often reads every digit of a number written one digit to a box but puts spaces in only some of the gaps, such as
`51248732 9` or `5124873 2 9`. When the policy says its text came from OCR, with
[`config.ocr.textSource`](../../filter_policies.md#text-from-ocr) set to `ocr`, this filter and the [ITIN filter](itin.md)
also detect nine digits with one space, or none, in each gap. By default they do not.

Unrelated numbers side by side take the same shape, such as `8812 19 236` from a form number, a line number, and an
amount. So the number needs a label: `SSN`, `ITIN`, `SS#`, `SS No.`, or `social security` or `Soc. Sec.` followed by
`number`, `no.`, or `#`, in any case. The label must be in one of these places:

* Before the number on its line, with no more than 60 characters between them.
* In a PDF, on a line above and directly over the number, with no other line between them: the number starts from 70
  points left to 40 points right of where the label starts, and no more than 36 points below it.

Plain text has no positions, so there a label on the line above does not count. The digits may not be part of a longer
run of digits, or touch a letter or any of `-`, `.`, `,`, `/`, and `$`, so a number that ends a sentence, as in
`SSN 51248732 9.`, is not detected this way. The same area, group, and serial exclusions apply.

These spans have a confidence of `0.65`, which a contextual term does not raise, since they always have a label. That is
below the other forms, so a strategy condition such as `confidence >= 0.7` leaves them out. Where OCR reads a digit wrong,
the span can still cover the number, but its text is not the true value.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter             | Description                                                                                                                                                                                                  | Default Value                                            |
|-----------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `ssnFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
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
| `LAST_4`              | Replace the sensitive text with just the last four letters or digits of the text.                                   |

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
      "ssn": {
         "ssnFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
