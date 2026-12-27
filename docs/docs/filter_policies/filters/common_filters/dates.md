# Dates

## Filter

This filter identifies dates such as `May 22, 2014` in text. The supported date formats are:

| Format        | Example                   |
|---------------|---------------------------|
| yyyy-MM-d     | 2020-05-10                |
| MM-dd-yyyy    | 05-10-2020                |
| M-d-y         | 5-10-2020                 |
| MMM dd        | May 5 or May 05           |
| MMMM dd, yyyy | May 5, 2020, May 22, 1965, or May 22 1965 |
| dd MMMM, yyyy | 5 May, 2020, 22nd May, 1965, or 22 May 1965 |
| dd-MMMM-yyyy  | 22-May-1965                |

A month-first date with a day of one or two digits, such as `March 27, 1965`, `Sep 10 1950`, `March 27th, 1865`, `Mar. 27, 2150`, or `March 27-1965`, is detected with its year for any four-digit year. Forms with an ordinal, a period, or a delimiter, such as `March 27th, 65`, also take a two-digit year. Between the day and a four-digit year there may be a comma, one or two hyphens, or an en or em dash, with up to two spaces on either side, or one to three spaces, as in `March 27 - 1965` or `March 27,  1965`. The day is then not read as a two-digit year. When one or two characters separate the day and the year, as in `March 27, 2150` or `March 27--2150`, any four-digit year is taken. When three or more do, as in `March 27 - 1965`, a number is taken as the year only if it is from 1800 to 2100 and is not followed by a unit (`mg`, `mcg`, `g`, `kg`, `ml`, `L`, `IU`, `mmol`, `units`, `points`, `items`, `boxes`, `pieces`, `dollars`, `USD`, `%`, `people`, or `patients`, ignoring case except for `g` and `L`), since a number set that far apart is often a quantity: in `Dose: Mar 3 - 2000 mg daily.` and `March 2 -- 3000 boxes`, only the month and day are redacted. A year set further apart than these separators allow is not detected with the date. A month name and a four-digit year with no day, such as `March 1965`, is detected for any four-digit year.

A day-first date with a month name and a four-digit year, such as `27 March, 1965`, `3 Mar, 2020`, `27th March 1965`, or `27-Mar-1965`, is detected for a day from 1 to 31, with or without an ordinal (`st`, `nd`, `rd`, `th`), and for any four-digit year. The day and month are separated by a single space, `-`, `/`, or `.`, and the month and year by the same delimiter or, after a space, by `, `. Its span carries a day-first format, such as `dd MMMM, yyyy` or `dd-MMMM-yyyy`. Detection is pattern-based, so validate the output against your own data.

A month name may be spelled out or abbreviated to its first three letters, in any case and with or without a period after it: `Jan`, `Feb`, `Mar`, `Apr`, `May`, `Jun`, `Jul`, `Aug`, `Sep`, `Oct`, `Nov`, and `Dec`. September may also be abbreviated `Sept`, as in `Sept 3, 2020` or `3 Sept. 2020`. A word that only begins with a month's abbreviation, such as `Septic`, is not read as a month.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter              | Description                                                                                                                                                                | Default Value                                            |
|------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `dateFilterStrategies` | A list of filter strategies.                                                                                                                                               | None                                                     |
| `enabled`              | When set to false, the filter will be disabled and not applied                                                                                                             | `true`                                                   |
| `classCues`            | Cue words that decide whether a date is a birth date or a death date. See [Changing the Cue Words](#changing-the-cue-words). | The default cue words |
| `ignored`              | A list of terms to be ignored by the filter.                                                                                                                               | None                                                     |
| `onlyValidDates`       | When set to true, only valid dates will be filtered.                                                                                                                       | `false`                                                  |
| `windowSize`           | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration. | The value of `span.window.size` which is by default `5`. |
| `priority`             | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`           |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                                   |
|-----------------------|---------------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.                |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value.      |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.                |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.          |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.        |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac). |
| `TRUNCATE_TO_YEAR`    | Replace the date with just its year.                          |
| `SHIFT`               | Shift the date by a number of days, months, and/or years, or by a random amount. |
| `RELATIVE`            | Replace the date with words relative to the date.            |

### Filter Strategy Options

The following filter strategy options are available for the `RELATIVE` filter strategy.

| Option        | Description                                                                                        | Default Value |
|---------------|----------------------------------------------------------------------------------------------------|---------------|
| `futureDates` | When `true`, future dates are replaced by relative words. When `false`, future dates are redacted. | `false`       |

The following filter strategy options are available for the `SHIFT` filter strategy.

| Option        | Description                                                                                                                                                                                                                | Default Value |
|---------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| `shiftDays`   | The number of days to shift the date. Can be a negative or positive integer.                                                                                                                                              | `0`           |
| `shiftMonths` | The number of months to shift the date. Can be a negative or positive integer.                                                                                                                                            | `0`           |
| `shiftYears`  | The number of years to shift the date. Can be a negative or positive integer.                                                                                                                                             | `0`           |
| `shiftRandom` | When `true`, `shiftDays`, `shiftMonths`, and `shiftYears` are ignored and each date is instead shifted forward by 1 to 29 days and 1 to 11 months and back by 1 or 2 years, with each amount chosen at random, once for each document or context as described below. A draw that would move the date by fewer than 30 days is drawn again. | `false`       |
| `shiftKey`    | Shifts each date by an offset computed from an identifier found with it, such as a patient's SSN or medical record number, under a secret key. See [Shifting Dates by an Identifier](#shifting-dates-by-an-identifier). Cannot be combined with `shiftDays`, `shiftMonths`, `shiftYears`, or `shiftRandom`. | None |

With `shiftRandom`, the random shift is chosen once for each [replacement scope](../../filter_strategies.md#replacement-scope), for the first date it sees, and every date in it is moved by that same number of days, so dates keep their order and the number of days between them. With the default `DOCUMENT` scope, every date in one document is moved by the same number of days, and each document gets its own shift. With a `replacementScope` of `CONTEXT`, every date in every document filtered in the same context is moved by the same number of days. Because the shift is shared, anyone who knows the real value of one shifted date, such as a date of birth, can work out every other date the shift covers; when that matters more than keeping the intervals between dates, use a strategy that does not keep them, such as `REDACT` or `TRUNCATE`.

With `CONTEXT`, the shift is kept in the `ContextService` the document is filtered with, not under the context's name. When using Phileas as a library, give each subject (for example, each patient) its own `ContextService` so each gets its own shift. Filtering every subject with one `ContextService` shifts all of their dates by the same amount, so one known original date reveals the shift for all of them.

`SHIFT`, `TRUNCATE_TO_YEAR`, and `RELATIVE` transform these dates and redact any other date they cannot read:

| Date form | Examples | `TRUNCATE_TO_YEAR` | `SHIFT` | `RELATIVE` |
|---|---|---|---|---|
| Numeric, with a day | `03/27/1965`, `1965-03-27`, `25/12/1980`, `3/27/65`, `25.12.80` | Transformed | Transformed, in the same form | Transformed |
| Numeric month and year, no day | `3/1965`, `3/65` | Transformed | Redacted | Transformed, as the first of the month |
| Month name with a day and a year, in either order | `March 27, 1965`, `Mar. 5th 2020`, `27 March, 1965`, `27-Mar-1965`, `March 27 - 1965`, `March 27th, 65` | Transformed | Transformed, in the same form | Transformed |
| Month name and a four-digit year, no day | `March 1965` | Transformed | Redacted | Transformed, as the first of the month |
| Month name and one number | `March 27`, `Mar 65` | Redacted | Redacted | Redacted |
| Not a real date | `February 30, 2020`, `31/02/1980` | Redacted | Redacted | Redacted |

A numeric date with two numbers before the year is read month first when that is a real date, and day first otherwise: `05/12/1980` is May 12, and `25/12/1980` is December 25. A two-digit year is read as the most recent year ending in those digits that is not after the current year, so in 2026 `65` is 1965, `26` is 2026, and `27` is 1927. A date in the near future written with a two-digit year, such as `3/27/27`, is therefore read as a past date. `March 27` and `Mar 65` are redacted because the number could be a day or a two-digit year.

`SHIFT` writes a shifted numeric date with the original's order, delimiter, and year width. Its month and day are zero-padded when the original has a two-digit month and day and a four-digit year, or starts with the year (`03/27/1965`, `1965-03-27`), and are otherwise written with as few digits as needed. So shifted by 10 days, `25/12/1980` becomes `04/01/1981`, `03/27/65` becomes `4/6/65`, and `12/25/99` becomes `1/4/00`. It writes a shifted month-name date in the form of the original: the month as it was written when it does not change, and otherwise spelled out or abbreviated to three letters as the original was (so `Sept 25, 2020` shifted into October becomes `Oct 5, 2020`), in the same case, with the same separators and any period after the month, with an ordinal (`st`, `nd`, `rd`, `th`) recomputed for the new day, and with a leading zero if the day had one. `March 27th, 1965` shifted by 10 days and 1 year becomes `April 6th, 1966`. A month and year with no day is redacted rather than shifted, since a shift of days alone would leave it unchanged. `May` is written as a full month name, since it cannot be told apart from the abbreviation, so in a document that abbreviates months, `May 5, 2020` shifted into June becomes `June 15, 2020` rather than `Jun 15, 2020`.

#### Shifting Dates by an Identifier

With `shiftKey`, every date is moved by an offset computed from an identifier of the document's subject under a secret key. The same identifier and key always give the same offset, in every document, every filter call, and every process, so a patient's dates stay consistent with each other across documents filtered at different times, while different patients' dates move by different amounts. Knowing one patient's original date reveals that patient's offset, not anyone else's.

| Option          | Description | Default Value |
|-----------------|-------------|---------------|
| `filter`        | The filter whose values identify the subject: `ssn`, `itin`, `canadaSin`, `medicalRecordNumber`, `healthPlanMemberId`, `mbi`, `driversLicense`, or `passportNumber`. The filter must be configured in the policy's `identifiers`. | None |
| `classification`| In place of `filter`, the `classification` of a custom identifier in the policy's `identifiers`. | None |
| `key`           | The secret key. Like a `crypto` key, it can name an environment variable as `env:NAME`. | None (required) |
| `minDays`       | The fewest days a date is moved, at least 1. | None (required) |
| `maxDays`       | The most days a date is moved, at least `minDays`. | None (required) |
| `whenMissing`   | What to do with a date when no identifier is found with it. `REDACT` is the only value. | `REDACT` |
| `whenAmbiguous` | What to do with a date when two or more different identifiers are found with it: `REDACT`, or `FIRST` to use the first one found. | `REDACT` |

Exactly one of `filter` and `classification` is required. A policy that breaks any of these rules, or whose `key` is empty or names an environment variable that is not set, is refused when it is loaded.

An identifier counts for the dates of its unit of the document: the whole document, including an email's attachments and an Office document's embedded files, except that each row of a CSV document or an Excel worksheet is a unit of its own. A date in a workbook's content outside its cells, such as a comment, is in no unit and is handled as `whenMissing` says. An identifier counts wherever it is in its unit, before or after the date. An ignored identifier does not count. Identifiers are compared after they are normalized, so `123-45-6789` and `123 45 6789` are the same SSN.

Detection is probabilistic. If the identifier is not detected, or a second value is detected as an identifier, the unit's dates are redacted under the default `whenMissing` and `whenAmbiguous`, rather than shifted by the wrong offset. Validate the output against your own documents.

When the subject is known outside the document, as when a document comes from a database row, the application can pass its identifier with `FilterOptions.withShiftKeyValue(String)`. That value is used in place of any found in the document, with surrounding whitespace removed and no other normalization.

The offset can be computed outside Phileas, for example in an ETL job that shifts dates in structured data to match:

1. Normalize the identifier. Every value is first converted with Unicode NFKC. An SSN, ITIN, or Canadian SIN then keeps only its digits `0` to `9`. A medical record number, health plan member ID, MBI, driver's license number, or passport number is upper-cased, with spaces and hyphens removed. A custom identifier's value has surrounding whitespace removed, and is lowercased, with a final sigma (`ς`) written as `σ`, when every custom identifier with the `classification` has `caseSensitive` set to `false`. These are the rules of [keyed hashing](../../filter_strategies.md#normalized-values) for the same filters.
2. Compute HMAC-SHA256 of the normalized value's UTF-8 bytes, with the key's UTF-8 bytes as the HMAC key.
3. Read the first 8 bytes of the result as a big-endian unsigned integer `n`, and let `w = maxDays - minDays + 1`.
4. The offset is `minDays + (n mod w)` days, negated when `n div w` (integer division) is odd.

In Python:

```python
import hashlib
import hmac

def offset_days(normalized: str, key: str, min_days: int, max_days: int) -> int:
    digest = hmac.new(key.encode("utf-8"), normalized.encode("utf-8"), hashlib.sha256).digest()
    n = int.from_bytes(digest[:8], "big")
    w = max_days - min_days + 1
    offset = min_days + n % w
    return -offset if (n // w) % 2 else offset
```

With the key `test-key`, `minDays` 1, and `maxDays` 365, SSN `123-45-6789` (normalized `123456789`) gives an offset of 332 days, so `03/15/2020` becomes `02/10/2021`.

Keep the key secret: anyone with it and a subject's identifier can compute that subject's offset and restore their dates.

Use a different key for the policy's `hmac` section: an [`HMAC_SHA256_REPLACE`](../../filter_strategies.md#hmac) token under the same key would reveal the identifier's offset.

### Conditions

Each filter strategy may have one condition. See [Conditions](#conditions) for details.

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `TOKEN`      | Whether the date is a birth date or a death date. See below.             | `is`, `is not`                     |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

#### Differentiating Between Dates and Birth Dates

In some cases it may be necessary to redact birth dates and dates differently. Using conditions it is possible to
determine if an identified date is a birth date or a death date. The condition `token is "birthdate"` is satisfied when
the words surrounding the identified date (within the filter's `windowSize`) suggest a birth date, such as `born`,
`birth`, or `dob`. `token is "deathdate"` does the same for a death date, with words such as `died`, `death`, or
`passed away`, and `token is "birthdate or deathdate"` is satisfied by either. `is not` is satisfied when the date is
not one of these. The value must be in double quotes.

The following policy shifts birth dates and redacts every other date:

```
{
   "identifiers": {
      "date": {
         "dateFilterStrategies": [
            {
               "condition": "token is \"birthdate\"",
               "strategy": "SHIFT",
               "shiftYears": 1
            },
            {
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

#### Changing the Cue Words

The default cue words are:

| Class | Cue words |
|---|---|
| `birthdate` | `dob`, `birthday`, `birth day`, `birthdate`, `date of birth`, `birth`, `born`, `born on` |
| `deathdate` | `deathdate`, `death date`, `death anniversary`, `passed away`, `died on`, `died`, `death` |

They are matched by their letters, so `D.O.B.` is a cue, and a cue inside a longer word counts, such as `born` in
`newborn`. They are the same words as in [PhiSQL](https://github.com/philterd/phisql).

`classCues` changes the cue words of a class:

| Parameter | Description | Default Value |
|---|---|---|
| `cueWords` | A list of cue words or phrases. They are added to the class's default cue words unless `defaultCueWords` is `false`. | None |
| `defaultCueWords` | Whether the class's default cue words are used along with `cueWords`. `false` requires at least one entry in `cueWords`. | `true` |

A cue word in `cueWords` matches whole words, ignoring case and punctuation, within the filter's `windowSize` words on
either side of the date. To remove a default cue word, set `defaultCueWords` to `false` and list the words to keep.

The following adds `nac` to the cue words for birth dates and uses only `expired on` for death dates:

```
{
   "identifiers": {
      "date": {
         "classCues": {
            "birthdate": {
               "cueWords": ["nac"]
            },
            "deathdate": {
               "cueWords": ["expired on"],
               "defaultCueWords": false
            }
         },
         "dateFilterStrategies": [
            {
               "condition": "token is \"birthdate or deathdate\"",
               "strategy": "REDACT"
            }
         ]
      }
   }
}
```

A policy is refused when it is loaded if `classCues` names another class, sets `defaultCueWords` to `false` with no
`cueWords`, or has a cue word with no letter or digit.

### Limitations

* **A date's class comes from nearby words.** A birth date with no cue word near it is not a `birthdate`, and a date
  near an unrelated cue word is. Cue words are looked for only in the text around the date: in a PDF, its column on its
  page, across lines and paragraphs; in a Word document, its paragraph; in a table or CSV file, its cell, with the
  column's header when a CSV file is read with `useHeaderContext`. Validate the classes against your own documents
  before relying on them to leave dates unredacted.
* **A number close to a month and day, or followed by a word that is not a listed unit, is taken as the year.** With
  one or two characters between them, any four-digit number is taken, so in `Dose: Mar 3, 2000 mg daily.` the dose is
  redacted with the date. With three or more, a number from 1800 to 2100 is taken unless a listed unit follows it, so
  `Mar 3 - 2000 visitors` is redacted whole. A capital `L` after the year is read as liters, so in
  `March 27 - 1965 L. Smith` the year is left in the output.

## Example Policy to Redact Dates

The following policy redacts dates.

```
{
   "identifiers": {
      "date": {
         "onlyValidDates": false,
         "dateFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```

## Example Policy to Shift Dates

The following policy shifts dates forward by 2 days and 4 months.

```
{
   "identifiers": {
      "date": {
         "onlyValidDates": false,
         "dateFilterStrategies": [
            {
               "strategy": "SHIFT",
               "shiftDays": 2,
               "shiftMonths": 4,
               "shiftYears": 0
            }
         ]
      }
   }
}
```

## Example Policy to Shift Dates by a Random Amount

The following policy shifts each date by a random amount.

```
{
   "identifiers": {
      "date": {
         "dateFilterStrategies": [
            {
               "strategy": "SHIFT",
               "shiftRandom": true
            }
         ]
      }
   }
}
```

## Example Policy to Shift All Dates in a Context by the Same Random Amount

The following policy shifts every date in a context by the same random number of days, so the dates keep their order and the time between them.

```
{
   "identifiers": {
      "date": {
         "dateFilterStrategies": [
            {
               "strategy": "SHIFT",
               "shiftRandom": true,
               "replacementScope": "CONTEXT"
            }
         ]
      }
   }
}
```

## Example Policy to Shift Dates by a Patient's Medical Record Number

The following policy redacts medical record numbers and shifts every date by 30 to 365 days, forward or back, by an offset computed from the medical record number found in the same document, with a key read from the `DATE_SHIFT_KEY` environment variable. Dates in a document with no medical record number, or with more than one, are redacted.

```
{
   "identifiers": {
      "medicalRecordNumber": {
         "medicalRecordNumberFilterStrategies": [
            {
               "strategy": "REDACT"
            }
         ]
      },
      "date": {
         "dateFilterStrategies": [
            {
               "strategy": "SHIFT",
               "shiftKey": {
                  "filter": "medicalRecordNumber",
                  "key": "env:DATE_SHIFT_KEY",
                  "minDays": 30,
                  "maxDays": 365
               }
            }
         ]
      }
   }
}
```
