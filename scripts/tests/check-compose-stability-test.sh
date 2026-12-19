#!/bin/sh
# Runs scripts/check-compose-stability.sh over the fixtures in scripts/tests/fixtures/compose-stability and stops at the
# first wrong result. Run it from anywhere: scripts/tests/check-compose-stability-test.sh
#
# The fixtures are copies of real Compose compiler reports. Each case copies one into a scratch folder first, so the file
# times can be set: a report must be newer than the sources it describes, and a stale one must fail.

set -u

here=$(cd "$(dirname "$0")" && pwd)
gate=$here/../check-compose-stability.sh
fixtures=$here/fixtures/compose-stability
scratch=$(mktemp -d "${TMPDIR:-/tmp}/compose-stability-test.XXXXXX") || exit 1
trap 'rm -rf "$scratch"' EXIT HUP INT TERM

out=
status=0

die() {
  echo "FAIL: $1" >&2
  echo "exit status: $status" >&2
  echo "output:" >&2
  echo "$out" >&2
  exit 1
}

# run <args>: runs the gate, keeps its output (both streams) in $out and its exit status in $status.
run() {
  out=$("$gate" "$@" 2>&1)
  status=$?
}

expect_pass() {
  label=$1
  shift
  run "$@"
  [ "$status" -eq 0 ] || die "$label should pass"
}

expect_fail() {
  label=$1
  shift
  run "$@"
  [ "$status" -eq 1 ] || die "$label should exit 1"
}

expect_output() {
  label=$1
  pattern=$2
  printf '%s\n' "$out" | grep -q -F -e "$pattern" || die "$label: the output should contain: $pattern"
}

expect_no_output() {
  label=$1
  pattern=$2
  if printf '%s\n' "$out" | grep -q -F -e "$pattern"; then
    die "$label: the output should not contain: $pattern"
  fi
}

# A source folder with one .kt file dated in the year 2001, older than anything a fixture copy is given.
sources=$scratch/src
mkdir -p "$sources"
echo "fun main() = Unit" > "$sources/Main.kt"
touch -t 200101010000 "$sources/Main.kt"

# fresh <fixture>: copies the fixture folder to a new scratch folder with its files dated now, and prints the path.
fresh() {
  copy=$scratch/reports-$1
  rm -rf "$copy"
  cp -R "$fixtures/$1" "$copy"
  touch "$copy"/*
  printf '%s' "$copy"
}

# A clean report passes, and the summary counts the composables of the fixture (28 signatures).
clean=$(fresh clean)
expect_pass "a clean report" "$clean" "$sources"
expect_output "a clean report" "28 composables checked, none unstable"

# The classes report and the csv next to it are not read: neither holds a stability word at the start of a line.
expect_no_output "a clean report" "unstable parameter"

# A report with unstable parameters fails and names each composable and parameter.
unstable=$(fresh unstable)
expect_fail "a report with unstable parameters" "$unstable" "$sources"
expect_output "a report with unstable parameters" "moe.boundless.kmp.sources.SourcesScreen"
expect_output "a report with unstable parameters" "unstable state: SourcesUiState"
expect_output "a report with unstable parameters" "moe.boundless.kmp.ui.components.ErrorState"
expect_output "a report with unstable parameters" "unstable onRetry: Function0<Unit>"
expect_output "a report with unstable parameters" "2 unstable parameters"

# A stable parameter of the same composable is not named.
expect_no_output "a report with unstable parameters" "onEvent"

# Every *-composables.txt of the folder is read, not only the first.
second=$(fresh second-file)
expect_fail "an unstable parameter in the second report" "$second" "$sources"
expect_output "an unstable parameter in the second report" "moe.boundless.kmp.library.ShelfRow"
expect_output "an unstable parameter in the second report" "unstable books: List<Book>"

# A folder that does not exist fails.
expect_fail "a missing directory" "$scratch/does-not-exist" "$sources"
expect_output "a missing directory" "no report directory"

# A folder with no composables report fails, even with the other compiler reports in it.
none=$(fresh no-report)
expect_fail "a folder with no composables report" "$none" "$sources"
expect_output "a folder with no composables report" "no *-composables.txt"

# A composables report that lists nothing checked nothing, so it fails instead of passing.
empty=$(fresh empty-report)
expect_fail "an empty composables report" "$empty" "$sources"
expect_output "an empty composables report" "no composable"

# A stale report fails: dated before the newest source file.
stale=$(fresh clean)
touch -t 200001010000 "$stale"/*
expect_fail "a stale report" "$stale" "$sources"
expect_output "a stale report" "stale"
expect_output "a stale report" "Main.kt"

# The same report passes once it is newer than the sources.
touch "$stale"/*
expect_pass "a report newer than the sources" "$stale" "$sources"

# One stale file among fresh ones does not matter: the newest report decides.
mixed=$(fresh clean)
touch -t 200001010000 "$mixed/androidApp-classes.txt"
expect_pass "a stale classes report beside a fresh composables report" "$mixed" "$sources"

# A source file edited after the report makes it stale, wherever it sits under the source folder.
mkdir -p "$sources/deep/er"
echo "fun later() = Unit" > "$sources/deep/er/Later.kt"
touch -t 200201010000 "$sources/deep/er/Later.kt"
older=$(fresh clean)
touch -t 200101020000 "$older"/*
expect_fail "a source file in a nested folder newer than the report" "$older" "$sources"
expect_output "a source file in a nested folder newer than the report" "Later.kt"

# A source folder that does not exist cannot be compared with, so it fails.
expect_fail "a missing source directory" "$clean" "$scratch/no-sources"
expect_output "a missing source directory" "no source directory"

# With no arguments the gate reads androidApp/build/compose/reports and androidApp/src/main under its repository root.
mkdir -p "$scratch/repo/scripts" "$scratch/repo/androidApp/src/main/kotlin" "$scratch/repo/androidApp/build/compose"
cp "$gate" "$scratch/repo/scripts/check-compose-stability.sh"
echo "fun main() = Unit" > "$scratch/repo/androidApp/src/main/kotlin/Main.kt"
touch -t 200101010000 "$scratch/repo/androidApp/src/main/kotlin/Main.kt"
cp -R "$(fresh clean)" "$scratch/repo/androidApp/build/compose/reports"
touch "$scratch/repo/androidApp/build/compose/reports"/*
out=$("$scratch/repo/scripts/check-compose-stability.sh" 2>&1)
status=$?
[ "$status" -eq 0 ] || die "the default directories should be used"
expect_output "the default directories" "28 composables checked, none unstable"
rm -rf "$scratch/repo/androidApp/build"
out=$("$scratch/repo/scripts/check-compose-stability.sh" 2>&1)
status=$?
[ "$status" -eq 1 ] || die "the default run without a build should fail"
expect_output "the default run without a build" "androidApp/build/compose/reports"

echo "check-compose-stability-test: all checks passed"
