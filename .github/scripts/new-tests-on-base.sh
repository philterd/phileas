#!/usr/bin/env bash
#
# Runs a pull request's new and changed test classes against the base branch's code, and reports each test that
# fails there. A failing test that expects a new span is the pull request's feature. A failing test that expects
# no span, where the base code found one, means the pull request removes redaction that Phileas does today, even
# though no existing test was edited. The report is for review; this script does not fail on test failures.
#
# Usage: new-tests-on-base.sh [base]   (base defaults to HEAD^1, the base side of the pull request's merge commit)
# Run from the repository root, on the pull request's merge commit, from a copy of this folder outside the
# repository: it checks out the base commit, which may not have these scripts.

set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
PR="$(git rev-parse HEAD)"
BASE="${1:-$(git rev-parse HEAD^1)}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/stdout}"
MVN="${MVN:-./mvnw}"

. "$HERE/maven-ready.sh"

FILES="$(git diff --name-only --diff-filter=AM "$BASE" "$PR" -- 'src/test/*' '*/src/test/*')"
JAVA="$(echo "$FILES" | grep '/src/test/java/.*\.java$' || true)"

if [ -z "$JAVA" ]; then
    echo "No new or changed test class." >> "$SUMMARY"
    exit 0
fi

git checkout --quiet --detach "$BASE"
echo "$FILES" | xargs git checkout "$PR" --

TESTS="$(echo "$JAVA" | xargs -n1 basename | sed 's/\.java$//' | sort -u | paste -sd, -)"

{
    echo "### This pull request's new and changed tests, run against the base code"
    echo
    echo "Base \`$(git rev-parse --short "$BASE")\`, tests from \`$(git rev-parse --short "$PR")\`."
    echo
} >> "$SUMMARY"

maven_ready

find . -path '*/target/surefire-reports' -type d -prune -exec rm -rf {} +

if ! "$MVN" --batch-mode test -Dtest="$TESTS" -Dsurefire.failIfNoSpecifiedTests=false \
        -Dmaven.test.failure.ignore=true -Djacoco.skip=true; then
    echo "The tests do not compile against the base code, usually because they use what this pull request adds. Compare their inputs with the base code by hand." >> "$SUMMARY"
fi

python3 "$HERE/report-test-failures.py" new-on-base >> "$SUMMARY"

# Leave the working tree on the pull request, as it was.
git checkout --quiet --force "$PR"
