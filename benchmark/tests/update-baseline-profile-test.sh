#!/bin/sh
# Runs scripts/update-baseline-profile.sh over profile files it builds in a scratch folder and stops at the first wrong
# result. It uses the --from route, so it needs no device and no build. Run it from anywhere:
# benchmark/tests/update-baseline-profile-test.sh

set -u

here=$(cd "$(dirname "$0")" && pwd)
tool=$here/../../scripts/update-baseline-profile.sh
scratch=$(mktemp -d "${TMPDIR:-/tmp}/baseline-profile-test.XXXXXX") || exit 1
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

# run <args>: runs the tool, keeps both output streams in $out and the exit status in $status.
run() {
  out=$("$tool" "$@" 2>&1)
  status=$?
}

expect_status() {
  label=$1
  want=$2
  [ "$status" -eq "$want" ] || die "$label should exit $want"
}

expect_output() {
  label=$1
  pattern=$2
  printf '%s\n' "$out" | grep -q -e "$pattern" || die "$label: the output should contain: $pattern"
}

# expect_file <label> <file> <expected text>: the file holds exactly this text.
expect_file() {
  label=$1
  file=$2
  want=$3
  [ -f "$file" ] || die "$label: $file should exist"
  [ "$(cat "$file")" = "$want" ] || die "$label: $file holds: $(cat "$file")"
}

# fresh <name>: an empty source folder and an empty destination folder for one case.
fresh() {
  src=$scratch/$1/src
  dst=$scratch/$1/dst
  mkdir -p "$src" "$dst"
}

# Two journeys that share rules: the result holds each rule once, in byte order, and no comment or blank line.
fresh merge
cat > "$src/startup-baseline-prof.txt" <<'EOF'
# a comment
HSPLmoe/boundless/kmp/MainActivity;->onCreate(Landroid/os/Bundle;)V

Lmoe/boundless/kmp/MainActivity;
EOF
cat > "$src/browse-scroll-baseline-prof.txt" <<'EOF'
Lmoe/boundless/kmp/MainActivity;
PLmoe/boundless/kmp/browse/BrowseRoute;->render()V
HSPLmoe/boundless/kmp/MainActivity;->onCreate(Landroid/os/Bundle;)V
EOF
run --from "$src" --out "$dst"
expect_status "a merge of two files" 0
expect_output "a merge of two files" "baseline-prof.txt: 3 rules from 2 files"
expect_file "a merge of two files" "$dst/baseline-prof.txt" "HSPLmoe/boundless/kmp/MainActivity;->onCreate(Landroid/os/Bundle;)V
Lmoe/boundless/kmp/MainActivity;
PLmoe/boundless/kmp/browse/BrowseRoute;->render()V"

# Running it again over the same files gives the same file, so a diff shows only real changes.
run --from "$src" --out "$dst"
expect_status "a second run" 0
expect_file "a second run" "$dst/baseline-prof.txt" "HSPLmoe/boundless/kmp/MainActivity;->onCreate(Landroid/os/Bundle;)V
Lmoe/boundless/kmp/MainActivity;
PLmoe/boundless/kmp/browse/BrowseRoute;->render()V"

# Files in nested folders count, other files do not, and a line that is not a rule is dropped.
fresh nested
mkdir -p "$src/connected/honor"
cat > "$src/connected/honor/series-open-baseline-prof.txt" <<'EOF'
HSPLmoe/boundless/kmp/series/SeriesRoute;->open()V
this line is not a rule
EOF
echo '{"benchmarks": []}' > "$src/connected/honor/ScrollBenchmark-benchmarkData.json"
echo 'Lmoe/boundless/kmp/Other;' > "$src/connected/honor/notes.txt"
run --from "$src" --out "$dst"
expect_status "nested files" 0
expect_file "nested files" "$dst/baseline-prof.txt" "HSPLmoe/boundless/kmp/series/SeriesRoute;->open()V"
[ ! -e "$dst/startup-prof.txt" ] || die "nested files: no startup profile was written, so none should exist"

# A startup profile goes beside the baseline profile.
fresh startup
echo 'HSPLmoe/boundless/kmp/BoundlessApplication;->onCreate()V' > "$src/startup-baseline-prof.txt"
printf 'Lmoe/boundless/kmp/MainActivity;\nLmoe/boundless/kmp/BoundlessApplication;\n' > "$src/startup-startup-prof.txt"
run --from "$src" --out "$dst"
expect_status "a startup profile" 0
expect_output "a startup profile" "startup-prof.txt: 2 rules"
expect_file "a startup profile" "$dst/startup-prof.txt" "Lmoe/boundless/kmp/BoundlessApplication;
Lmoe/boundless/kmp/MainActivity;"

# A run with no startup file leaves the startup profile in place and says so.
echo 'old startup rule' > "$dst/startup-prof.txt"
rm "$src/startup-startup-prof.txt"
run --from "$src" --out "$dst"
expect_status "a run without a startup file" 0
expect_output "a run without a startup file" "the file in place is unchanged"
expect_file "a run without a startup file" "$dst/startup-prof.txt" "old startup rule"

# Nothing to install: the profile in place stays and the exit status is 1.
fresh empty
echo 'Lmoe/boundless/kmp/Keep;' > "$dst/baseline-prof.txt"
run --from "$src" --out "$dst"
expect_status "an empty folder" 1
expect_output "an empty folder" "no profile rules"
expect_file "an empty folder" "$dst/baseline-prof.txt" "Lmoe/boundless/kmp/Keep;"

# A file with no rule in it counts as nothing too.
printf '# only a comment\n\n' > "$src/startup-baseline-prof.txt"
run --from "$src" --out "$dst"
expect_status "a file without rules" 1
expect_file "a file without rules" "$dst/baseline-prof.txt" "Lmoe/boundless/kmp/Keep;"

# A folder that does not exist.
run --from "$scratch/missing" --out "$dst"
expect_status "a missing folder" 1
expect_output "a missing folder" "is not a directory"
expect_file "a missing folder" "$dst/baseline-prof.txt" "Lmoe/boundless/kmp/Keep;"

# The destination folder is made when it is missing.
fresh made
echo 'Lmoe/boundless/kmp/A;' > "$src/a-baseline-prof.txt"
run --from "$src" --out "$dst/deeper/still"
expect_status "a new destination" 0
expect_file "a new destination" "$dst/deeper/still/baseline-prof.txt" "Lmoe/boundless/kmp/A;"

# Wrong options exit 2 and print the usage.
run --unknown
expect_status "an unknown option" 2
expect_output "an unknown option" "Usage: scripts/update-baseline-profile.sh"
run --from
expect_status "an option without a value" 2

# Help exits 0.
run --help
expect_status "help" 0
expect_output "help" "Usage: scripts/update-baseline-profile.sh"

echo "update-baseline-profile: all cases passed"
