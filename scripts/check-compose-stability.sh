#!/bin/sh
# The Compose stability gate of design section 12 (ADR 0008): no composable of the app takes an unstable parameter.
#
# Usage: scripts/check-compose-stability.sh [report-dir [source-dir]]
#   report-dir  where the Compose compiler wrote its reports, default androidApp/build/compose/reports under the
#               repository root. Write them with: ./gradlew :androidApp:compileDebugKotlin -PcomposeReports=true
#   source-dir  the sources the reports must be newer than, default androidApp/src/main under the repository root.
#
# Reads every *-composables.txt in the report directory. A parameter line that starts with unstable inside a composable's
# parameter list fails the gate; this covers a domain type missing from androidApp/compose-stability.conf and a lambda
# parameter the compiler cannot prove stable. A parameter with no stability word (a type parameter such as NavRequest<D>)
# is decided at run time and is not reported.
#
# Exit 0 and a one line summary when no parameter is unstable. Exit 1, printing the composable and the parameter, for each
# unstable one. Exit 1 too when the directory has no composables report, when the reports list no composable at all (a
# format change would otherwise pass silently), and when the newest report is older than the newest .kt file in the source
# directory, because a stale report says nothing about the code as it is. There is no allow list: an unstable parameter is
# fixed in the code or in the conf, and a case that cannot be fixed goes to the orchestrator.
#
# This proves parameter stability and nothing more. That an item lambda allocates nothing stays a review item.

set -u

root=$(cd "$(dirname "$0")/.." && pwd)
dir=${1:-$root/androidApp/build/compose/reports}
src=${2:-$root/androidApp/src/main}
hint="compile with -PcomposeReports=true"

if [ ! -d "$dir" ]; then
  echo "check-compose-stability: no report directory $dir ($hint)" >&2
  exit 1
fi

list=$(mktemp "${TMPDIR:-/tmp}/compose-stability.XXXXXX") || exit 1
trap 'rm -f "$list"' EXIT HUP INT TERM

for report in "$dir"/*-composables.txt; do
  if [ -e "$report" ]; then
    printf '%s\n' "$report"
  fi
done > "$list"
if [ ! -s "$list" ]; then
  echo "check-compose-stability: no *-composables.txt in $dir ($hint)" >&2
  exit 1
fi

if [ ! -d "$src" ]; then
  echo "check-compose-stability: no source directory $src to compare the reports with" >&2
  exit 1
fi

# The newest report decides: a stale classes report beside a fresh composables report is fine.
newest=
while IFS= read -r report; do
  if [ -z "$newest" ] || [ -n "$(find "$report" -newer "$newest")" ]; then
    newest=$report
  fi
done < "$list"
newer=$(find "$src" -type f -name '*.kt' -newer "$newest" | head -n 1)
if [ -n "$newer" ]; then
  echo "check-compose-stability: $newest is older than $newer, so it is stale ($hint)" >&2
  exit 1
fi

# A signature starts in column 0 and holds "fun name(". When it ends with an opening parenthesis the parameter lines follow,
# indented, up to a line that starts in column 0 again.
awk -v list="$list" '
function trim(s) {
  sub(/^[ \t]+/, "", s)
  return s
}

function scan(path,    line, param) {
  inparams = 0
  while ((getline line < path) > 0) {
    if (line ~ /^[ \t]/) {
      if (inparams) {
        param = trim(line)
        if (param ~ /^unstable[ \t]/) {
          printf "unstable parameter in %s: %s\n", composable, param > "/dev/stderr"
          unstable++
        }
      }
      continue
    }
    inparams = 0
    if (match(line, /(^| )fun /)) {
      composable = substr(line, RSTART + RLENGTH)
      sub(/\(.*/, "", composable)
      composables++
      if (line ~ /\($/) inparams = 1
    }
  }
  close(path)
}

BEGIN {
  while ((getline path < list) > 0) scan(path)
  close(list)
  if (unstable > 0) {
    printf "check-compose-stability: %d unstable parameters in %d composables checked\n", unstable, composables > "/dev/stderr"
    exit 1
  }
  if (composables == 0) {
    print "check-compose-stability: the reports list no composable, so nothing was checked" > "/dev/stderr"
    exit 1
  }
  printf "check-compose-stability: %d composables checked, none unstable\n", composables
  exit 0
}
' /dev/null
