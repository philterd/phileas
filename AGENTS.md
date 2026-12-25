# AGENTS.md

Instructions for AI coding agents working in this repository. [CONTRIBUTING.md](CONTRIBUTING.md) has the full rules, and it wins where the two differ.

Phileas finds and redacts PII and PHI in text and documents. People run it on real records, so a small change to what is detected can leave private information visible. Treat every change to output as significant.

## Build and test

Building needs JDK 25, Maven, and `redis-server`. Every module except `phileas-pheye-onnx` (Java 25) is compiled for Java 17, so do not use newer language features or APIs in them.

```sh
# Everything, as CI runs it
mvn package

# One test class
mvn test -pl phileas-core -am -Dtest=SsnFilterTest -Dsurefire.failIfNoSpecifiedTests=false

# The conformance corpus shared with phileas-python and phileas-dotnet
mvn test -Pconformance -pl phileas-core -am

# The documentation, with strict link checks
cd docs && pip install -r requirements.txt && mkdocs build
```

## Modules

- `phileas-core`: policies, filters, and text redaction. Most changes belong here.
- `phileas-pdf`, `phileas-ooxml`, `phileas-rtf`, `phileas-email`: document formats.
- `phileas-pheye-onnx`: optional local model inference.
- `phileas`: depends on core and PDF, and holds no classes.

## Changing detection or redaction

- Do not change, delete, or rename an existing test or test resource to make a build pass. Add new tests. If an existing test has to change, say why under **Behavior changes** in the pull request.
- For a missed or wrong redaction, add the input that failed to `FilterCases.java`, or as its own test.
- List every change in output in `RELEASE_NOTES.md`, with an example before and after.
- Update `docs/docs/` in the same change when behavior or options change.
- phileas-python and phileas-dotnet are meant to give the same results. A change to a filter they share needs a case in [phileas-conformance](https://github.com/philterd/phileas-conformance), or an issue for one.
- Do not add a case to `filter-cases-known-failures.json` or `conformance-baseline.json` to get past a failure your change caused.

## Data and wording

- Never put real personal information in code, tests, documentation, issues, or logs. Use invented values.
- Do not log or put in an exception message the text being redacted or a detected value.
- Do not write that Phileas catches all PII or makes anyone compliant. Detection is probabilistic, and users validate the output on their own data.

## Pull requests

- Sign off every commit with `git commit -s`. A required check enforces it.
- Fill in every section of the pull request template. Write "None" under **Behavior changes** only after checking that no output changes.
- Keep each pull request to one change.
