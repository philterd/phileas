# Dictionary

## Filter

This filter identifies custom text based on a given dictionary.

### Required Parameters

At least one of `terms` or `files` must be provided.

| Parameter | Description                                    | Default Value |
|-----------|------------------------------------------------|---------------|
| `terms`   | A list of terms in the dictionary. Terms are plain text, not regular expressions, and the words of a multi-word term may be separated in the text by any whitespace, such as a line break or tab. | None          |
| `files`   | A list of files containing terms one per line. Subject to the `policy.files` [settings](../../../settings.md). | None          |

### Optional Parameters

| Parameter        | Description                                                                                                                                                                                                                      | Default Value                                            |
|------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `enabled`        | When set to false, the filter will be disabled and not applied                                                                                                                                                                   | `true`                                                   |
| `ignored`        | A list of terms to be ignored by the filter.                                                                                                                                                                                     | None                                                     |
| `fuzzy` | When `true`, a word that is close to a term, such as a misspelling, is also reported, as set by `sensitivity` and `capitalized`. When `false`, only exact matches are reported, ignoring case, and `sensitivity` and `capitalized` have no effect. Either way, the Turkish `İ` and `ı` match `I` and `i`, so `ibrahim` matches `İbrahim`. A term before a possessive `'s` is also reported either way, without the `'s`, so `Smith` matches in `Smith's`. | `false` |
| `capitalized` | When `true`, a match is reported only when it begins with a capital letter. Only applies when `fuzzy` is `true`. | `false` |
| `sensitivity` | How close a word must be to a term to be reported when `fuzzy` is `true`, measured in edits (a character inserted, removed, or changed). `high` reports only exact matches, `medium` allows one edit, and `low` allows up to two. `off` reports only exact matches. `auto` allows no edits for a word under five characters, one edit for a word under nine, and two for a longer word, counts two swapped neighboring letters as one edit (so `Smiht` is one edit from `Smith`), and reports a fuzzy match only when it begins with a capital letter, which helps keep common short words such as `and` and `the` from matching names and places. Words shorter than three characters, not counting punctuation around them, are not compared. Any other value refuses the policy when it is loaded, even when `fuzzy` is `false`. | `off` |
| `classification` | Used to apply an arbitrary label to the identifier, such as "patient-id", or "account-number."                                                                                                                                   | `"custom-identifier"`                                    |
| `windowSize`     | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                                       | The value of `span.window.size` which is by default `5`. |
| `priority`       | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical.                     | `0`                                                      |

### Terms Joined to Other Text

A term is found when punctuation joins it to other text with no space between, and only the term is redacted. With the term
`Smith`, the `Smith` in `Name:Smith`, `Smith/Lee`, `Smith-Lee`, `Smith,Lee`, and `memo.Smith` is redacted. The same applies to
the first and last words of a term of several words, as in `Name:John Smith`.

* A letter, digit, or underscore beside the term prevents a match, so `Smith` is not found in `Smithson` or `Smith_2`.
* An apostrophe and a letter after the term prevent a match, as in `Smith'd`, except for a possessive `'s`.
* A term that contains punctuation, such as `O'Brien` or `Smith-Jones`, is matched whole. When several terms start at the same
  place, the longest is used.
* A term is also found in a web address, email address, or file name, such as `smith` in `example.com/smith`.
* An ignored term or pattern is compared with the term alone, so ignoring `Smith-Lee` does not keep the `Smith` in it.

With `fuzzy` on, an exact match is found in the same places, but a misspelling joined to other text is not.

The bundled name and location lists are more limited. See
[First Names](../persons_names/first-names.md#names-joined-to-other-text).

### Terms That Are Common Words

Every term is reported wherever it appears, in any case, including a term that is a common English word: the term `Brown`
also matches `brown` in `the brown fence`. To report a term only when it begins with a capital letter, set `fuzzy` and
`capitalized` to `true`. With `sensitivity` at its default of `off`, misspellings are still not reported.

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in as they are listed.
See [Filter Strategies ](../../filter_strategies.md)for details.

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
      "dictionaries": [
         {
            "terms": ["john", "jane", "doe"],
            "files": ["/tmp/dictionary.txt"],
            "fuzzy": true,
            "sensitivity": "medium",
            "customFilterStrategies": [
               {
                  "strategy": "REDACT",
                  "redactionFormat": "{{{REDACTED-%t}}}"
               }
            ]
         }
      ]
   }   
}
```
