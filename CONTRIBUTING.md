# Contributing to Phileas

## Licensing and sign-off

This project is licensed under [Apache 2.0](LICENSE), and contributions are accepted under the same license. Sign off every commit with `git commit -s` to certify the [Developer Certificate of Origin](https://developercertificate.org/); a required check enforces it. See the [Philterd contributing guide](https://github.com/philterd/.github/blob/main/CONTRIBUTING.md#licensing-and-sign-off) for how to sign off commits you have already made.

Before your pull request can be merged, you also need to sign the [Philterd Individual Contributor License Agreement](https://github.com/philterd/.github/blob/cla-v1/CLA.md). A bot comments on your first pull request with how to sign; one signature covers every Philterd repository.

## Code of Conduct 

In the interest of fostering an open and welcoming environment, we as contributors and maintainers pledge to making participation in our project and our community a harassment-free experience for everyone, regardless of age, body size, disability, ethnicity, gender identity and expression, level of experience, nationality, personal appearance, race, religion, or sexual identity and orientation.

Please read and understand the [Code of Conduct](https://github.com/philterd/phileas/blob/main/CODE_OF_CONDUCT.md).

## GitHub Workflow

We prefer to take contributions as GitHub pull requests. This workflow allows you to create your own copy of Phileas, try out some changes, and then share your changes back to the community, with proper review and feedback from other Phileas contributors.

1. Create a fork of philterd/phileas
2. Create a feature branch
3. Build and test local changes
4. Commit changes to your feature branch
5. Open a pull request
6. Participate in code review
7. Celebrate your accomplishment

## Building and Testing Changes

### Required Tools

* Java 25+
* maven

### Building on Linux

Ubuntu is our daily driver, but any Linux distribution should work.

## Changing detection or redaction

Phileas is used to redact real documents, and users expect the same input and policy to give the same output after
an upgrade. A change to what is detected, or to how it is redacted, needs a stated reason, even when it is an
improvement. Describe every such change under **Behavior changes** in the pull request, with an input and the output
before and after, and list it in `RELEASE_NOTES.md`.

Add tests for new behavior rather than changing existing tests. An edit to an existing test can hide a change that
nobody intended. If an existing test has to change, explain why under **Behavior changes**. A maintainer then adds the
`changes-existing-tests` label (contributors without triage access cannot add labels).

Each pull request runs these checks:

| Check | What it does |
|---|---|
| `existing-tests-changed` | Fails when an existing test or test resource is modified, deleted, or renamed, until the pull request has the `changes-existing-tests` label. |
| `existing tests on PR code` | Runs the base branch's version of each test class the pull request changes against the pull request's code. A failure is a behavior change that the edit to the test would otherwise hide. Only the changed classes run, so a change to a shared test helper is not covered. It passes, still listing every failure, once a maintainer adds the `behavior-change-approved` label. |
| `new tests on base code` | Runs the pull request's new and changed test classes against the base branch's code and lists, in the job summary, each test that fails there. A test that expects no span where the base code finds one is marked **LESS REDACTION**: the pull request stops redacting something Phileas redacts today. This check reports and does not fail. |
| `conformance` | Runs the [phileas-conformance](https://github.com/philterd/phileas-conformance) corpus, shared with phileas-python and phileas-dotnet, at the commit pinned in `pom.xml` (`conformance.ref`). |

When `existing tests on PR code` fails because of a change the pull request intends, a maintainer reads the
failures in its job summary and, if the pull request states why each is wanted, lists it in `RELEASE_NOTES.md`,
updates the documentation, and causes no other failure, adds the `behavior-change-approved` label. Only people
with triage access can add labels, so a contributor cannot approve their own change. The label does not affect the
other checks.

The scripts behind the first three are in `.github/scripts`. To run one locally, start from the pull request's
merge commit (`git merge --no-ff` your branch into a detached `main`), because each takes the merge commit's first
parent as the base.

### Filter cases

`FilterCaseTest` (in `phileas-core/src/test/java/ai/philterd/phileas/filters/cases/`) runs a value for every form
each filter accepts through a set of sentences: with and without a contextual term, at the start, middle, and end of
a sentence, beside punctuation, on its own line, and next to another identifier. Each case checks that exactly the
value is redacted, with the filter's type, through a policy that turns on only that filter. The values are in
`FilterCases.java` and the sentences in `Contexts.java`. Most missed redactions come from the text around a value
rather than the value itself, which is why each value is tried in every sentence. A form that needs a contextual
term is also tried with the term a few words back, at the edge of the default window of five words, and with it too
far back to count, where nothing is expected to be redacted. A value split across a line
break is a form of the filters that accept one (SSN, EIN, ITIN, Canadian SIN, and IBAN), and a form made with
`Form.notRedacted`, such as digits split without the hyphen a wrapped value needs, is expected to be left alone in
every sentence.

- **A fix for a missed or wrong redaction** adds the input that failed: a value in `FilterCases.java` in the form
  that broke, or a test of its own when the problem is not a form of a value.
- **A change that lets a filter accept a new form** adds a value in that form. `PatternCoverageTest` fails when a
  pattern of a covered filter matches no value, so a new pattern cannot be added without one.
- **A new regex filter** goes in `PatternCoverageTest.REGEX_FILTERS`, which a test checks against the policy's
  identifiers, and then needs values in `FilterCases.java` or a place in `PatternCoverageTest.NOT_YET_COVERED`.
- **A case Phileas gets wrong today** goes in `phileas-core/src/test/resources/filter-cases-known-failures.json`
  with a reason and the number of its issue (`"issue"`), rather than out of `FilterCases.java`. A listed case that starts passing fails the
  build until it is removed from the file. Both files are existing test files, so changing either needs the
  `changes-existing-tests` label.

- **A filter option that changes what it accepts**, such as ZIP code's `validate`, gets a variant: a
  `FilterSpec` with the option set in its `options`, listing the values the option accepts and, with
  `Form.notRedacted`, the ones it rejects. `PatternCoverageTest` checks the patterns each variant's options load,
  and fails when a boolean option of a covered filter is not set to its non-default value in some spec.
- **A look-alike**, text that no reading makes an identifier (a decimal, a version, a fiscal quarter), goes in
  `FilterCases.LOOK_ALIKES`, and every filter is run against it expecting nothing redacted. A value with the exact
  shape of an identifier, such as nine digits for an SSN or five for a ZIP code, is redacted on purpose and is not
  a look-alike: a filter cannot tell an invoice number from an SSN by its digits alone.

The phone number filter has cases too. It finds numbers with libphonenumber rather than patterns, so it is listed
in `PatternCoverageTest.NOT_REGEX` and has no pattern check.

`DictionaryCaseTest` does the same for the dictionary filters (city, county, state, hospital, first name, and surname) and
custom dictionaries, with the values in `DictionaryCases.java`. A name that is also a common word, such as `Will` or
`Brown`, goes in `DictionaryCases.SENTENCES` with what each sentence should redact, following the rules in that filter's
documentation. These tests read the word lists that ship. Other tests in `phileas-core` read the copies in
`src/test/resources`, where the surname and hospital lists are different.

`CleanTextTest` runs prose with no PII through every regex filter and the phone number filter at once and fails if
anything is redacted.

### The conformance corpus

The corpus is a set of cases, each an input, a policy, and the spans and output expected, with the reason each
expectation is right. `ConformanceTest` runs it only in the `conformance` profile:

```sh
# The corpus at the pinned commit, downloaded once to phileas-core/target/conformance
mvn test -Pconformance -pl phileas-core -am

# A local checkout of the corpus, relative to this directory
mvn test -Pconformance -pl phileas-core -am -Dconformance.dir=../phileas-conformance
```

`phileas-core/src/test/resources/conformance-baseline.json` lists the cases Phileas does not pass yet, each with an
issue. A case that fails and is not listed fails the build, and so does a listed case that passes, so the baseline
cannot go stale. To move the pin, update `conformance.ref` in `pom.xml` and `corpus_version` in the baseline
together, and fix or list (with an issue) each case that then fails.

