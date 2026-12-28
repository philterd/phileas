# Ignoring Sensitive Information

Phileas can optionally ignore a list of terms and prevent those terms from being redacted. For example, if the name `John Smith` is being redacted and you do not want it to be redacted, you can add `John Smith` to an ignore list. Each time Phileas identifies sensitive information it will check the ignore lists to see if the sensitive information is to be ignored.

> Phileas can ignore terms and patterns per-policy, meaning each policy can have its own unique list of terms or patterns to ignore.


## Ignore Lists

Ignore lists can be specified at the policy level and/or for each filter in the policy. When set for the policy, the list of ignored terms will be applied to _all_ filter types. When set for a filter, the list of ignored terms will be applied _only_ to that filter.

An ignored value is left in the text, but a value another filter finds inside it, or partly overlapping it, is still redacted. To keep that value, ignore it too. See [Filters](filters.md) for how overlapping values are resolved.

### Ignore List for a Policy

In the policy shown below, an ignore list is set at the level of the policy. The terms specified in the list will be ignored for _all_ filter types enabled in the policy. Only the terms property is required. The `name` and `caseSensitive` properties are optional. Runs of whitespace are compared as a single space, so `john smith` also ignores `john` and `smith` separated by a line break.

```
{
   "ignored": [
     {
       "name": "names to ignore",
       "terms": ["john smith", "jane doe"],
       "caseSensitive": false
     }
   ],
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

Terms to be ignored at the policy level can also be read from one or more files located on the local file system. The file must be formatted as one term per line. Which files a policy may name, and how large, is governed by the `policy.files` [settings](../settings.md).

```
{
   "ignored": [
     {
       "name": "names to ignore",
       "terms": ["john smith", "jane doe"],
       "files": ["/tmp/names.txt"],
       "caseSensitive": false
     }
   ],   
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

### Ignore List for a Filter

In the policy shown below, an ignore list is set at the level of a filter. The terms specified in the list will be ignored _only_ for that filter type. Each filter in a policy can have its own list of ignored terms. Terms are compared case-insensitively, so `john` in the list also ignores `John` and `JOHN`. The comparison does not depend on the JVM's default locale, so it is the same on a JVM set to Turkish or Azerbaijani. The Turkish `İ` and `ı` do not match `I` and `i` here, as they do in the dictionary-based filters, so to ignore `İzmir`, list it as written. Runs of whitespace are compared as a single space, so `UCLA Medical Center` also ignores the same words separated by a line break or tab. For the dictionary-based filters (`firstName`, `surname`, `city`, `county`, `state`, `hospital`, and custom `dictionaries`), ignored terms and ignored patterns apply whether `fuzzy` is enabled or not. An ignored pattern must match the whole detected value. For these filters, a possessive `'s` is not part of the detected value, so ignoring `Smith` also ignores the `Smith` in `Smith's`.

```
{
   "identifiers": {
      "emailAddress": {
         "ignored": ["john smith", "jane doe"],
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

## Ignoring Patterns

Phileas can ignore information based on a regular expression pattern. An example use of this feature is to ignore terms that are present in your text but are dynamic, such as logged timestamps. When using the date filter these timestamps may be identified as being sensitive but you do not want them redacted. With an ignore pattern we can ignore the logged timestamps.

## Ignore Patterns

Ignore patterns can be specified at the policy level and/or at the level of each type of filter. When set at the policy level, the list of ignored patterns will be applied to _all_ filter types. When set for an individual filter, the list of ignored patterns will be applied _only_ to that filter.

> A `pattern` must match the whole of a span's text, not part of it, so `court` ignores a span that is exactly
> `court`, and `(?i).*\bcourt\b.*` ignores any span that contains the word.
>
> Because a `pattern` is a user-supplied regular expression, it is checked when the policy is loaded: it is compiled,
> then matched against the whole of each canary input, as it is against a span's text, under the `regex.timeout.ms`
> [setting](../settings.md#advanced-settings) (default `1000` ms). A pattern that does not compile, exhausts the
> budget, or exhausts the stack is rejected with an error naming the filter and the pattern, so the policy fails
> rather than whichever document first produces a token that reaches the pattern. The check is not exhaustive: a
> pattern that misbehaves only on text unlike a canary passes it. Matching an ignored pattern while filtering is
> bounded by the same budget: a match that runs out of time counts as not matching, so the token is not ignored
> and stays redacted, and a warning is logged. The warning gives the budget and the token's length, and identifies
> the ignored pattern by its `name`, or by its position in its list and where the list is set, such as
> `Ignored pattern #2 of the ssn filter`, with a custom identifier's or dictionary's `classification`, as in
> `Ignored pattern #1 of the id filter 'subject'`. It quotes neither the pattern, which can list the values it exempts, nor
> the token. Give an ignored pattern a `name` to identify it in the warning. A pattern that exhausts the stack fails
> the document.

### Ignore Patterns for a Policy

In the policy shown below, ignore patterns are set at the level of the policy. The patterns specified in the list will be ignored for _all_ filter types enabled in the policy.

```
{
   "ignoredPatterns": [
     {
       "name": "ignore-room-numbers",
       "pattern": "Room [A-Z0-4]{4}"
     }
   ],
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

### Ignore Patterns for a Filter

In the policy shown below, ignore patterns are set at the level of a filter. The patterns specified in the list will be ignored _only_ for that filter type. Each filter in a policy can have its own list of ignored patterns.

```
{
   "identifiers": {
      "emailAddress": {
         "ignoredPatterns": [
           {
             "name": "ignore-room-numbers",
             "pattern": "Room [A-Z0-4]{4}"
           }
         ],
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
