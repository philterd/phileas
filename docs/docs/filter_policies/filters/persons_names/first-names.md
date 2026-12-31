# First Names

## Filter

This filter identifies common first names as identified by the US census in text.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                   | Description                                                                                                                                                                                                  | Default Value                                            |
|-----------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `firstNameFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `terms`                   | A list of terms to use instead of the bundled word list. When given, only these terms are matched. When omitted, the bundled list is used. Terms are plain text, not regular expressions, and the words of a multi-word term may be separated in the text by any whitespace, such as a line break or tab.                                        | None                                                     |
| `fuzzy` | When `true`, a word that is close to a term, such as a misspelling, is also reported, as set by `sensitivity` and `capitalized`. When `false`, only exact matches are reported, ignoring case, and `sensitivity` and `capitalized` have no effect. Either way, the Turkish `İ` and `ı` match `I` and `i`, so `ibrahim` matches `İbrahim`. A term before a possessive `'s` is also reported either way, without the `'s`, so `Robert` matches in `Robert's`. | `false` |
| `sensitivity` | How close a word must be to a term to be reported when `fuzzy` is `true`, measured in edits (a character inserted, removed, or changed). `high` reports only exact matches, `medium` allows one edit, and `low` allows up to two. `off` reports only exact matches. `auto` allows no edits for a word under five characters, one edit for a word under nine, and two for a longer word, counts two swapped neighboring letters as one edit (so `Smiht` is one edit from `Smith`), and reports a fuzzy match only when it begins with a capital letter, which helps keep common short words such as `and` and `the` from matching names and places. Words shorter than three characters, not counting punctuation around them, are not compared. Any other value refuses the policy when it is loaded, even when `fuzzy` is `false`. | `auto` |
| `enabled`                   | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                   | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `capitalized` | When `true`, a match is reported only when it begins with a capital letter. Only applies when `fuzzy` is `true`. | `false` |
| `windowSize`                | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`                  | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### First Names That Are Common Words

About 1,000 names in the bundled list are also common English words, such as `Will`, `May`, `Bill`, `Grant`, and `Any`. One of
these is reported only when it begins with a capital letter and at least one of these is true:

* It is not the first word of a sentence, as in `We met Grant yesterday.`
* It comes before another capitalized word, an initial, or a number, as in `Will Quill signed.` or `Will T. Quill signed.`
* It comes before a comma and a name in the bundled lists, as in `Grant, Robert`.
* It follows a title or an initial, as in `Dr. Given called.` or `J. Grant called.`
* It is alone on its line, as in a list of names or a spreadsheet cell.
* It is usually a name when it is capitalized, such as `Rose`, `Mark`, `Frank`, or `Smith`.

In all capitals, it is reported when it is next to another word in all capitals, as in `WILL QUILL`, follows a title or a
colon, is alone on its line, or is usually a name. `AB`, `ACE`, `ASA`, and `MI` are common abbreviations, so in all capitals they are reported
only after a title or next to a name in the bundled lists.

So `She may pay the bill.`, `Will you sign the form?`, and `Hx of CA, MI, PE and DVT.` have no first names.

A name that is one of these words and begins a sentence on its own is not reported, such as `Grant` in `Grant called.` If you
need it reported, give the name in `terms` of a [custom dictionary](../custom_filters/dictionary.md). An ordinary word can still
be reported where a name could be, such as `Grant` in `The Grant Program`.

Other names in the list, such as `Robert`, `John`, and `Peter`, are reported wherever they appear, in any case. This applies to
exact and fuzzy matches of the bundled list, not to `terms` a policy gives.

With `fuzzy` on and `sensitivity` `auto`, the default, a common English word is not taken as a misspelling of a name in the
bundled list, so `Please` is not reported, although it is one edit from the first name `Elease`. A misspelling that is itself a
common word is therefore missed, such as `Brain` for `Brian`. With `sensitivity` `medium` or `low`, common words close to a name
are reported.

### Names Joined to Other Text

With `fuzzy` off, a name in the bundled list is found when a colon, comma, semicolon, or slash joins it to other text with no
space between, as in `Name:John`, `John/Robert`, or a CSV row such as `John,Smith,01/02/1980`. Only the name is redacted.
A possessive `'s` can follow the name, as in `Name:John's`.

The list has many ordinary words, so these are not reported:

* A name beside other punctuation, such as the hyphen in `Mary-John` or the period in `John.pdf`.
* A name in text that looks like a web address or file path, such as `example.com/john` or `/home/john`. Each value in a CSV row
  or JSON object is checked for this alone.
* A month beside a slash or comma and a number or another month, such as `12/May/2026` or `June/July`.
* A common word without the context described above, such as `will` in `will/may`.

These limits do not apply to `terms` a policy gives, which are found beside any punctuation, as in a
[custom dictionary](../custom_filters/dictionary.md#terms-joined-to-other-text).

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                              |
|-----------------------|----------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.           |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `ABBREVIATE`          | Replace the name with its initials (for example, `George Washington` becomes `GW`).                                 |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value. |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.           |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.     |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.   |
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
      "firstName": {
         "firstNameFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
