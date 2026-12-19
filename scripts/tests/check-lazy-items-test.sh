#!/bin/sh
# Runs scripts/check-lazy-items.sh over the fixtures in scripts/tests/fixtures/lazy-items and stops at the first wrong
# result. Run it from anywhere: scripts/tests/check-lazy-items-test.sh

set -u

here=$(cd "$(dirname "$0")" && pwd)
gate=$here/../check-lazy-items.sh
fixtures=$here/fixtures/lazy-items
scratch=$(mktemp -d "${TMPDIR:-/tmp}/lazy-items-test.XXXXXX") || exit 1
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
  printf '%s\n' "$out" | grep -q -e "$pattern" || die "$label: the output should contain: $pattern"
}

expect_no_output() {
  label=$1
  pattern=$2
  if printf '%s\n' "$out" | grep -q -e "$pattern"; then
    die "$label: the output should not contain: $pattern"
  fi
}

# Calls that pass key and contentType: one on a single line, one over four lines, an itemsIndexed. All three are counted.
expect_pass "calls with a key and a content type" "$fixtures/pass"
expect_output "the passing tree" "3 lazy item calls checked"

# Names that only look like a call, a variable called items, comments and strings: nothing is checked and nothing fails.
expect_pass "words that are not calls" "$fixtures/not-calls"
expect_output "the tree of non calls" "0 lazy item calls checked"

# items(list) { } fails and names the file and the line of the call.
expect_fail "items with no arguments" "$fixtures/items-no-arguments"
expect_output "items with no arguments" "Plain.kt:9:"
expect_output "items with no arguments" "items(rows) { row -> RowView(row) }"
expect_output "items with no arguments" "missing key, contentType"

# A call with only a key fails, and says what is missing.
expect_fail "a call with only a key" "$fixtures/only-key"
expect_output "a call with only a key" "OnlyKey.kt:9:"
expect_output "a call with only a key" "missing contentType"
expect_no_output "a call with only a key" "missing key"

# A call with only a content type fails. The call starts on line 9 and spreads over four lines.
expect_fail "a call with only a content type" "$fixtures/only-content-type"
expect_output "a call with only a content type" "OnlyContentType.kt:9:"
expect_output "a call with only a content type" "missing key"
expect_no_output "a call with only a content type" "missing contentType"

# item { } has no parenthesis, so it cannot pass anything.
expect_fail "item with only a brace" "$fixtures/item-brace"
expect_output "item with only a brace" "ItemBrace.kt:9:"
expect_output "item with only a brace" "no parenthesis"

# A key and a content type inside another call do not count: they must be arguments of the lazy call itself.
expect_fail "a key hidden in a nested call" "$fixtures/key-in-nested-call"
expect_output "a key hidden in a nested call" "Nested.kt:9:"

# Parentheses and quotes inside strings, char literals and comments do not end or hide the call.
expect_pass "a call with awkward text inside" "$fixtures/edge"
expect_output "a call with awkward text inside" "1 lazy item calls checked"

# A key that is only in a comment does not count.
expect_fail "a key in a comment" "$fixtures/comment-key"
expect_output "a key in a comment" "Commented.kt:9:"
expect_output "a key in a comment" "missing key"

# A bad file anywhere in a tree fails the whole run, and the good files next to it are still counted.
mkdir -p "$scratch/mixed"
cp "$fixtures/pass/Single.kt" "$fixtures/items-no-arguments/Plain.kt" "$scratch/mixed/"
expect_fail "a tree with one bad file" "$scratch/mixed"
expect_output "a tree with one bad file" "Plain.kt:9:"
expect_output "a tree with one bad file" "1 of 2 lazy item calls"

# Files in nested folders are read.
mkdir -p "$scratch/deep/a/b"
cp "$fixtures/items-no-arguments/Plain.kt" "$scratch/deep/a/b/"
expect_fail "a bad file in a nested folder" "$scratch/deep"
expect_output "a bad file in a nested folder" "Plain.kt:9:"

# A directory that does not exist fails.
expect_fail "a missing directory" "$scratch/does-not-exist"
expect_output "a missing directory" "is not a directory"

# A directory with no .kt file fails: a gate that checked nothing must not pass.
mkdir -p "$scratch/empty"
echo "not kotlin" > "$scratch/empty/notes.txt"
expect_fail "a directory with no kotlin" "$scratch/empty"
expect_output "a directory with no kotlin" "no .kt file"

# With no argument the gate reads androidApp/src/main/kotlin under its repository root.
mkdir -p "$scratch/repo/scripts" "$scratch/repo/androidApp/src/main/kotlin/moe"
cp "$gate" "$scratch/repo/scripts/check-lazy-items.sh"
cp "$fixtures/pass/Single.kt" "$scratch/repo/androidApp/src/main/kotlin/moe/"
out=$("$scratch/repo/scripts/check-lazy-items.sh" 2>&1)
status=$?
[ "$status" -eq 0 ] || die "the default directory should pass when its calls do"
expect_output "the default directory" "1 lazy item calls checked"
cp "$fixtures/items-no-arguments/Plain.kt" "$scratch/repo/androidApp/src/main/kotlin/moe/"
out=$("$scratch/repo/scripts/check-lazy-items.sh" 2>&1)
status=$?
[ "$status" -eq 1 ] || die "the default directory should fail on a bad call"
expect_output "the default directory" "Plain.kt:9:"

echo "check-lazy-items-test: all checks passed"
