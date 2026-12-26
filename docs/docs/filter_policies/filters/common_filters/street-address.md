# Street Addresses

## Filter

This filter identifies US street addresses in text, such as `123 Main Street` or `123 Main Street, Suite 100`. An address must be on one line; in a multi-line address block, the street line, such as `123 Main Street`, is found. A unit alone on the next line, such as `Apt 4B` below `123 Main Street`, is included in the street's span.

A period after the street type is in the span only when it belongs to the address. After an abbreviation, such as `St`, `Ave`, or `Rd`, the period is part of the abbreviation and is always included: in `Mail it to 4567 Oak Ave. by Friday` and in `Please use 4567 Oak Ave.`, the span is `4567 Oak Ave.`. The filter cannot tell when that period also ends the sentence, so at the end of a sentence the redaction removes the sentence's period too. After a full word, such as `Street` or `Road`, the period ends the sentence and is not included: in `Please use 123 Main Street.`, the span is `123 Main Street`. It is included when a unit with a number follows it, on the same line, as in `123 Main Street. Apt 4B`, or alone on the next line. A next sentence that begins with a unit word or a directional, as in `123 Main Street. Unit tests pass` or `123 Main Street. East of there`, is not part of the address.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                       | Description                                                                                                                                                                                                  | Default Value                                            |
|---------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `streetAddressFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                       | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `classCues`                     | Cue words that decide whether an address is residential or organizational. See [Changing the Cue Words](#changing-the-cue-words). | The default cue words |
| `classifications`               | A question for a decision model about the addresses the cue words do not settle. See [Asking a Decision Model](#asking-a-decision-model). | None |
| `ignored`                       | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`                    | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`                      | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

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
| `TOKEN`      | Whether the address is residential or organizational. See below.         | `is`, `is not`                     |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

#### Differentiating Between Home and Business Addresses

The words around an address decide its class. Each address has exactly one:

| Class | The address has | Default cue words |
|---|---|---|
| `residential` | A cue within the filter's `windowSize` words before or after it. | `resides at`, `residing at`, `lives at`, `home address` |
| `organizational` | A cue right before it, with only whitespace and punctuation between them. | `LLP`, `PLLC`, `Law Office of` or `Law Offices of` and a name, `Bar No.` and a number |
| `role-unknown` | Neither. | |

An address with both kinds of cue is `residential`. The cue words match whole words, ignoring case and punctuation, so
`L.L.P.` is the same as `LLP`. The name after `Law Offices of` is up to seven capitalized words on the same line, so
`Law Offices of Dana Cole, 200 Oak Avenue` is `organizational` and `Law Offices of Dana Cole for Pat Avery, 12 Elm Street`
is not. They are the same cue words as in [PhiSQL](https://github.com/philterd/phisql).

Most addresses have no cue word, so most are `role-unknown`. To leave business addresses in a document, redact every
address that is not `organizational`, as the following policy does, rather than only the `residential` ones:

```
{
   "identifiers": {
      "streetAddress": {
         "streetAddressFilterStrategies": [
            {
               "condition": "token is not \"organizational\"",
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

The value must be in double quotes. ZIP codes have the same classes. See [Zip Codes](zip-codes.md).

#### Changing the Cue Words

`classCues` changes the cue words of `residential` and `organizational`:

| Parameter | Description | Default Value |
|---|---|---|
| `cueWords` | A list of cue words or phrases. They are added to the class's default cue words unless `defaultCueWords` is `false`. | None |
| `defaultCueWords` | Whether the class's default cue words are used along with `cueWords`. `false` requires at least one entry in `cueWords`. | `true` |

Cue words in `cueWords` match in the same way and in the same place as the class's default ones, so one for
`organizational` counts only right before the address. To remove a default cue word, set `defaultCueWords` to `false` and
list the ones to keep. Those that need a name or a number after them, such as `Law Offices of`, cannot be listed, since
an entry in `cueWords` is only words.

The following adds a clinic's name to the cue words for business addresses:

```
{
   "identifiers": {
      "streetAddress": {
         "classCues": {
            "organizational": {
               "cueWords": ["Community Health Clinic"]
            }
         },
         "streetAddressFilterStrategies": [
            {
               "condition": "token is not \"organizational\"",
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

A policy is refused when it is loaded if `classCues` names another class, sets `defaultCueWords` to `false` with no
`cueWords`, or has a cue word with no letter or digit.

#### Asking a Decision Model

`classifications` asks a decision model whose address an address is, for the addresses the cue words leave
`role-unknown`. A decision model chooses one answer from a fixed set and returns its confidence. The model runs as a
server inside your deployment that takes [Strands Decider](https://github.com/strands-labs/strands-decider)'s
`POST /v1/systemone` requests. It is asked only when a strategy's condition tests the address's class.

The model is named in the policy's top-level `classifiers`:

| Parameter | Description | Default Value |
|---|---|---|
| `type` | `decision-model`, the only type. | None |
| `endpoint` | The server's base URL, which should be inside your deployment. | None |
| `model` | The model the server should use. | None |
| `timeoutMs` | The longest wait for an answer, in milliseconds. | None |
| `windowCharacters` | The characters of text sent on each side of the address. | `300` |
| `bearerToken` | `env:` and the name of an environment variable holding a token, sent as `Authorization: Bearer`. A token cannot be written in the policy. | None |

`classifications` is a list of one entry:

| Parameter | Description | Default Value |
|---|---|---|
| `classifier` | The name of a classifier in `classifiers`. | None |
| `question` | The question the model answers. The address is in double brackets in the text it gets. | None |
| `answers` | The model's choices, by the class each means. `role-unknown` and at least one other class are required, and no two classes can have the same answer. | None |
| `mode` | `cues-then-model` sends only the addresses the cue words leave `role-unknown`. `model` sends every address. | `cues-then-model` |
| `thresholds` | The confidence an answer for `residential` or `organizational` needs. Below it, the address is `role-unknown`. | None |

The following leaves an address unredacted only when the cue words, or the model at a confidence of at least 0.95, say
it is a business's:

```
{
   "classifiers": {
      "decider": {
         "type": "decision-model",
         "endpoint": "http://decider:8000",
         "model": "strands-decider",
         "timeoutMs": 2000
      }
   },
   "identifiers": {
      "streetAddress": {
         "classifications": [
            {
               "classifier": "decider",
               "question": "Whose address is in double brackets?",
               "answers": {
                  "residential": "a person's home",
                  "organizational": "a business or office",
                  "role-unknown": "cannot tell"
               },
               "thresholds": {
                  "organizational": 0.95
               }
            }
         ],
         "streetAddressFilterStrategies": [
            {
               "condition": "token is not \"organizational\"",
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

An answer below its threshold, a timeout, an error, or a response that is not one of the answers makes the address
`role-unknown`, never a confident class. The model never adds or removes an address; it only decides its class. Each
address's span in the explain output has a `classDecision` with the `class`, the model's `confidence`, the `classifier`,
and the `model` that answered. An address the cue words settled has the classifier `cues` and no confidence. A
`role-unknown` with a confidence was an answer below its threshold.

A policy is refused when it is loaded if a classifier or the classification is invalid, as the
[policy schema](https://github.com/philterd/phisql) describes, or if `bearerToken` names a variable that is not set. The
variable must also be listed in `policy.env.allowed`: unlike an encryption key, the token is sent to the endpoint the
policy names, so with no allowlist no variable may be used. See
[Environment variables in a policy](../../../settings.md#environment-variables-in-a-policy).

### Limitations

* **An address's class comes from nearby words, so it can be wrong.** A home address right after a firm's name is
  `organizational`, as in `Pat Avery, paralegal at Cole LLP, 12 Elm Street`. Validate the classes against your own
  documents before relying on them to leave addresses unredacted.
* **Cue words are looked for only in the text around the address.** In a PDF, that is the address's column on its
  page, across lines and paragraphs, but not another column. In a Word document it is the address's paragraph, and in a
  table or CSV file its cell.
* **A decision model's answers can be wrong too.** Its confidence is the model's own estimate. Measure it on your own
  documents before choosing a threshold that leaves addresses unredacted.

## Example Policy

```
{
   "identifiers": {
      "streetAddress": {
         "streetAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
