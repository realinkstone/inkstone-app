#!/bin/sh
# Regenerates the baseline profile the app ships (ADR 0008, docs/performance/benchmarks.md).
#
# Usage: scripts/update-baseline-profile.sh [--from dir] [--out dir]
#   no option   runs BaselineProfileGenerator on the connected device, then installs what it wrote. That is a heavy build
#               (design section 16.3): hold the lock, and use the Gradle prefix's JAVA_HOME.
#   --from dir  installs the profile files found under dir and runs nothing: for a run made in Android Studio or elsewhere.
#   --out dir   where the profile goes, default androidApp/src/main under the repository root.
#
# Environment: REPO_URL and SOURCE_NAME, when set, go to the journeys as the repoUrl and sourceName arguments.
#
# The generator writes one file per journey. This merges them into androidApp/src/main/baseline-prof.txt: comments, blank
# lines and anything that is not a rule are dropped, duplicates are removed and the rules are sorted, so a second run with the
# same coverage gives the same file and a diff shows only what changed. A startup profile, if the run wrote one, goes to
# startup-prof.txt beside it. Nothing is written, and the profile in place stays, when no rule is found.
#
# Exit 0 on success, 1 when there is nothing to install, 2 for a wrong option.

set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
from=
out=$root/androidApp/src/main

usage() {
  sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//' >&2
  exit "${1:-2}"
}

while [ $# -gt 0 ]; do
  case $1 in
    --from)
      [ $# -ge 2 ] || usage
      from=$2
      shift 2
      ;;
    --out)
      [ $# -ge 2 ] || usage
      out=$2
      shift 2
      ;;
    -h | --help) usage 0 ;;
    *) usage ;;
  esac
done

scratch=$(mktemp -d "${TMPDIR:-/tmp}/baseline-profile.XXXXXX")
trap 'rm -rf "$scratch"' EXIT HUP INT TERM

if [ -z "$from" ]; then
  from=$root/benchmark/build/outputs
  # A run writes its files under the same names, so those of an earlier run are cleared first and cannot be merged by mistake.
  if [ -d "$from" ]; then
    find "$from" -type f \( -name '*-baseline-prof.txt' -o -name '*-startup-prof.txt' \) -delete
  fi
  set -- :benchmark:connectedNonMinifiedReleaseAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=baselineprofile
  if [ -n "${REPO_URL:-}" ]; then
    set -- "$@" "-Pandroid.testInstrumentationRunnerArguments.repoUrl=$REPO_URL"
  fi
  if [ -n "${SOURCE_NAME:-}" ]; then
    set -- "$@" "-Pandroid.testInstrumentationRunnerArguments.sourceName=$SOURCE_NAME"
  fi
  (cd "$root" && ./gradlew "$@")
fi

if [ ! -d "$from" ]; then
  echo "update-baseline-profile: $from is not a directory" >&2
  exit 1
fi

# find_files <name pattern> <list file>
find_files() {
  find "$from" -type f -name "$1" | LC_ALL=C sort > "$2"
}

# merge <list file> <result file>: the rules of every listed file, once each, in byte order.
merge() {
  : > "$scratch/all"
  while IFS= read -r file; do
    cat "$file" >> "$scratch/all"
    echo >> "$scratch/all"
  done < "$1"
  LC_ALL=C grep -E '^[HSP]{0,3}L[^[:space:]]*;' "$scratch/all" | LC_ALL=C sort -u > "$2" || true
}

# install <result file> <destination>
install_profile() {
  mkdir -p "$out"
  cp "$1" "$2.new"
  mv "$2.new" "$2"
}

find_files '*-baseline-prof.txt' "$scratch/baseline.list"
find_files '*-startup-prof.txt' "$scratch/startup.list"
merge "$scratch/baseline.list" "$scratch/baseline"
merge "$scratch/startup.list" "$scratch/startup"

if [ ! -s "$scratch/baseline" ]; then
  echo "update-baseline-profile: no profile rules under $from, the profile in place is unchanged" >&2
  exit 1
fi

files=$(wc -l < "$scratch/baseline.list" | tr -d ' ')
rules=$(wc -l < "$scratch/baseline" | tr -d ' ')
install_profile "$scratch/baseline" "$out/baseline-prof.txt"
echo "baseline-prof.txt: $rules rules from $files files, in $out"

if [ -s "$scratch/startup" ]; then
  startup_rules=$(wc -l < "$scratch/startup" | tr -d ' ')
  install_profile "$scratch/startup" "$out/startup-prof.txt"
  echo "startup-prof.txt: $startup_rules rules"
else
  echo "startup-prof.txt: none written by this run, the file in place is unchanged"
fi
