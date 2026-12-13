"""Writes a Markdown table of the failed tests in the surefire reports under the current directory.

Usage: report-test-failures.py base-on-pr|new-on-base

The mode says which code ran which tests, so that a failure can be read as less redaction:

- base-on-pr: base tests on the pull request's code. A test that expected spans and got none, or expected a count
  and got zero, means the pull request no longer finds what the base code found.
- new-on-base: the pull request's tests on the base code. A test that expected no spans or a count of zero, where
  the base code found some, means the pull request stops finding what the base code found.

This reads assertion messages in the form JUnit's assertEquals writes them. A failure it cannot classify is listed
as "differs" and needs reading.
"""

import glob
import re
import sys
import xml.etree.ElementTree as ET

# assertEquals(List.of(), spans) or assertEquals(0, spans.size()) failing: something was found where nothing was expected.
EXPECTED_NOTHING = re.compile(r"expected: <(\[\]|0)> but was: <(\[.+\]|[1-9]\d*)>")
# assertEquals(spans, ...) or assertEquals(n, spans.size()) failing with nothing found.
FOUND_NOTHING = re.compile(r"expected: <(\[.+\]|[1-9]\d*)> but was: <(\[\]|0)>")

HEADINGS = {
    "base-on-pr": (
        "Base tests that fail on this pull request's code",
        "Each is a behavior change. **LESS REDACTION** means the base code found a value this pull request no longer finds.",
    ),
    "new-on-base": (
        "New tests that fail on the base code",
        "A failure expecting a new span is this pull request's feature. **LESS REDACTION** means the base code "
        "redacted something that this pull request's tests now expect to be left alone: it needs a stated reason.",
    ),
}


def failures():
    for report in sorted(glob.glob("**/target/surefire-reports/TEST-*.xml", recursive=True)):
        for case in ET.parse(report).getroot().iter("testcase"):
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is not None:
                yield case.get("classname", "").rsplit(".", 1)[-1], case.get("name", ""), problem.get("message") or problem.get("type") or ""


def main():
    mode = sys.argv[1]
    less = FOUND_NOTHING if mode == "base-on-pr" else EXPECTED_NOTHING
    rows = []
    for cls, name, message in failures():
        message = " ".join(message.split())
        kind = "**LESS REDACTION**" if less.search(message) else "differs"
        rows.append((kind != "**LESS REDACTION**", cls, name, kind, message[:300]))

    title, legend = HEADINGS[mode]
    if not rows:
        print("No test failed.\n")
        return
    print(f"#### {title}\n\n{legend}\n")
    print("| | Class | Test | Result |\n|---|---|---|---|")
    for _, cls, name, kind, message in sorted(rows):
        cells = [kind, cls, name, message]
        print("| " + " | ".join(c.replace("|", "\\|") for c in cells) + " |")
    print()


if __name__ == "__main__":
    main()
