# States

## Filter

This filter identifies US states in text.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter               | Description                                                                                                                                                                                                  | Default Value                                            |
|-------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `stateFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `terms`                   | A list of terms to use instead of the bundled word list. When given, only these terms are matched. When omitted, the bundled list is used. Terms are plain text, not regular expressions, and the words of a multi-word term may be separated in the text by any whitespace, such as a line break or tab.                                        | None                                                     |
| `fuzzy` | When `true`, a word that is close to a term, such as a misspelling, is also reported, as set by `sensitivity` and `capitalized`. When `false`, only exact matches are reported, ignoring case, and `sensitivity` and `capitalized` have no effect. Either way, the Turkish `İ` and `ı` match `I` and `i`, so `ibrahim` matches `İbrahim`. A term before a possessive `'s` is also reported either way, without the `'s`, so `Texas` matches in `Texas's`. | `false` |
| `sensitivity` | How close a word must be to a term to be reported when `fuzzy` is `true`, measured in edits (a character inserted, removed, or changed). `high` reports only exact matches, `medium` allows one edit, and `low` allows up to two. `off` reports only exact matches. `auto` allows no edits for a word under five characters, one edit for a word under nine, and two for a longer word, counts two swapped neighboring letters as one edit (so `Smiht` is one edit from `Smith`), and reports a fuzzy match only when it begins with a capital letter, which helps keep common short words such as `and` and `the` from matching names and places. Words shorter than three characters, not counting punctuation around them, are not compared. Any other value refuses the policy when it is loaded, even when `fuzzy` is `false`. | `auto` |
| `enabled`               | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`               | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `capitalized` | When `true`, a match is reported only when it begins with a capital letter. Only applies when `fuzzy` is `true`. | `false` |
| `windowSize`            | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`              | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### States That Are Common Words

No state name in the bundled list is a common English word, so every match is reported, in any case and in any sentence.
Some are also names of people, so `Georgia signed it.` and `Washington signed it.` are reported as states.

The bundled list has no abbreviations, so `OR`, `IN`, `ME`, and `OK` are not reported. To report an abbreviation, give it
in `terms` along with the state names. Terms are matched in any case, so `OK` also matches `ok`.

### Common Words and Fuzzy Matching

With `fuzzy` on and `sensitivity` `auto`, the default, a common English word is not taken as a misspelling of a name in the
bundled list, so `Texts` is not reported, although it is close to the state `Texas`. A misspelling that is itself a common word is
therefore missed. With `sensitivity` `medium` or `low`, common words close to a name are reported.

### Names Joined to Other Text

With `fuzzy` off, a state in the bundled list is found when a colon, comma, semicolon, or slash joins it to other text with no
space between, as in `State:Texas`. Other punctuation does not separate words, and web addresses and file paths are not
searched. The limits are the same as for [first names](../persons_names/first-names.md#names-joined-to-other-text). They do not apply to
`terms` a policy gives, which are found beside any punctuation.

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in as they are listed.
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
      "state": {
         "stateFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
