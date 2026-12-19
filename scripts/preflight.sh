#!/bin/bash
# The gate of CONTRIBUTING.md, run for what you changed. Usage: scripts/preflight.sh [--fix] [--apple] [--android] [--dry] [--since REF]
#   --fix      spotlessApply instead of spotlessCheck
#   --apple    also build the iPhone app (CI's command) and test-compile, when Swift or a Swift-facing type changed
#   --android  also assembleDebug and lintDebug
#   --dry      print the plan, run nothing
#   --since    compare against REF (default HEAD, so staged, unstaged and new files)
# Every check ends as PASS, FAIL or NOT RUN. A NOT RUN is yours to say out loud in the commit.
set -uo pipefail
cd "$(dirname "$0")/.."
FIX=0 APPLE=0 ANDROID=0 DRY=0 SINCE=HEAD
while [ $# -gt 0 ]; do
  case "$1" in
    --fix) FIX=1 ;; --apple) APPLE=1 ;; --android) ANDROID=1 ;; --dry) DRY=1 ;;
    --since) shift; SINCE="${1:?--since needs a ref}" ;;
    *) echo "unknown option $1"; exit 2 ;;
  esac
  shift
done

RESULTS=""
FAILED=0
record() { RESULTS="$RESULTS$1  $2"$'\n'; [ "$1" = FAIL ] && FAILED=1; return 0; }
step() { # $1 label, rest: command
  local label="$1"; shift
  if [ "$DRY" -eq 1 ]; then record PLAN "$label: $*"; return; fi
  echo "== $label"
  if "$@"; then record PASS "$label"; else record FAIL "$label"; fi
}

CHANGED=$( { git diff --name-only "$SINCE"; git ls-files --others --exclude-standard; } | sort -u)
if [ -z "$CHANGED" ]; then echo "nothing changed against $SINCE"; exit 0; fi
echo "changed files:"; echo "$CHANGED" | sed 's/^/  /'

has() { echo "$CHANGED" | grep -Eq "$1"; }
ADDED_LINES() {
  { git diff "$SINCE" -U0 -- "$@" | grep -E '^\+[^+]'
    # A new file is all added lines, which git diff does not show.
    git ls-files --others --exclude-standard -- "$@" | while IFS= read -r f; do sed 's/^/+/' "$f"; done
  } || true
}

# Rule 15: disk. A build that dies half way costs more than the check.
FREE_KB=$(df -k /System/Volumes/Data 2>/dev/null | awk 'NR==2{print $4}')
if [ -n "${FREE_KB:-}" ] && [ "$FREE_KB" -lt 6291456 ] && [ "$DRY" -eq 0 ]; then
  record FAIL "disk: $((FREE_KB / 1048576)) GB free, builds need 6 GB"
fi

# Rule 10: the index. git commit takes all of it, and other sessions pre stage files.
STAGED=$(git diff --cached --name-only)
if [ -n "$STAGED" ]; then
  OUTSIDE=$(comm -23 <(echo "$STAGED" | sort) <(echo "$CHANGED" | sort))
  [ -n "$OUTSIDE" ] && record FAIL "staged but not in your change: $(echo $OUTSIDE)" || record PASS "index holds only this change"
  echo "staged: $(echo "$STAGED" | wc -l | tr -d ' ') files (git diff --cached --name-only before you commit)"
fi

# Text rules, on added lines only.
BAD=$(ADDED_LINES '*.kt' '*.swift' '*.md' | grep -E $'\xe2\x80\x94|\xe2\x80\x93' || true)
[ -n "$BAD" ] && { record FAIL "em or en dash in added lines (rule 6)"; echo "$BAD" | head -5; } || record PASS "no dashes in prose"
BAD=$(ADDED_LINES '*/commonTest/*.kt' | grep -E 'fun `[^`]*[,.:;()][^`]*`' || true)
[ -n "$BAD" ] && { record FAIL "commonTest name has , . : ; or parentheses (Kotlin/Native rejects it)"; echo "$BAD" | head -5; } || record PASS "test names are plain words"
BAD=$(ADDED_LINES '*/commonMain/*.kt' '*/androidMain/*.kt' '*/jvmMain/*.kt' | grep -E '\.(removeFirst|removeLast|getFirst|getLast)\(' || true)
[ -n "$BAD" ] && { record FAIL "JDK 21 list API in added lines (rule 7)"; echo "$BAD" | head -5; } || record PASS "no JDK 21 only APIs"

# Swift files: Xcode Cloud lists them explicitly.
if has '\.swift$|project\.yml$'; then
  step "ios and macos projects list every Swift file" ./scripts/check-ios-project.sh
fi
# Swift naming a Kotlin type the framework does not export fails only late in a device build.
if has '\.swift$|\.kt$|shared/build\.gradle\.kts$'; then
  step "Swift uses only exported Kotlin types" python3 ./scripts/check-swift-kotlin-types.py
fi
if has 'scripts/check-swift-kotlin-types'; then
  step "check-swift-kotlin-types fixtures" ./scripts/tests/check-swift-kotlin-types-test.sh
fi

# Kotlin: modules touched.
MODS=$(echo "$CHANGED" | sed -nE 's#^(core|data|feature|ui)/([^/]+)/.*#:\1:\2#p; s#^(integration|shared|androidApp|desktopApp)/.*#:\1#p' | sort -u)
LAYERED=$(echo "$MODS" | grep -E '^:(core|data|feature):' || true)
if has '\.(kt|kts)$'; then
  for m in $MODS; do
    if [ "$FIX" -eq 1 ]; then step "spotlessApply $m" ./gradlew -q "$m:spotlessApply"; fi
    step "spotlessCheck $m" ./gradlew -q "$m:spotlessCheck"
  done
  for m in $LAYERED; do step "jvmTest $m" ./gradlew -q "$m:jvmTest"; done
  if [ -n "$LAYERED" ]; then step "jvmTest :integration" ./gradlew -q :integration:jvmTest; fi
  # :shared builds only Apple targets, so it has no jvmTest: --apple compiles it.
  if [ -n "$(echo "$MODS" | grep -E '^:shared$')" ] && [ "$APPLE" -eq 0 ]; then
    record "NOT RUN" ":shared compile (Apple only, pass --apple)"
  fi
  # The Mint pages every platform draws: their offscreen UI tests.
  for m in $(echo "$MODS" | grep -E '^:ui:' || true); do step "jvmTest $m" ./gradlew -q "$m:jvmTest"; done
else
  record "NOT RUN" "Kotlin checks (no Kotlin changed)"
fi

# Android.
if [ "$ANDROID" -eq 1 ]; then
  step "androidApp assembleDebug and lintDebug" ./gradlew -q :androidApp:assembleDebug :androidApp:lintDebug
elif has '^androidApp/|^core/images/|^feature/.*/src/androidMain'; then
  record "NOT RUN" "androidApp assembleDebug and lintDebug (Android touched, pass --android)"
fi

# Apple. Swift constructs Kotlin types: a Kotlin change to feature or shared can break Swift fixtures (rule 5).
if has '^apple/|^shared/src/appleMain|\.swift$' || [ -n "$LAYERED" ]; then
  if [ "$APPLE" -eq 1 ]; then
    step "xcodegen" bash -c 'cd apple && xcodegen generate'
    step "iPhone build (CI command)" bash -c 'cd apple && xcodebuild -scheme BoundlessiOS -destination "generic/platform=iOS Simulator" CODE_SIGNING_ALLOWED=NO build'
    step "Swift test compile" bash -c 'cd apple && xcodebuild -scheme BoundlessiOS -destination "generic/platform=iOS Simulator" CODE_SIGNING_ALLOWED=NO build-for-testing'
  else
    record "NOT RUN" "iPhone build and test compile (Swift or a Swift facing type changed, pass --apple)"
  fi
fi

record "NOT RUN" "device look: visible UI is judged on a device or an offscreen render, not by this script"
echo; echo "---- preflight"; printf '%s' "$RESULTS"
[ "$FAILED" -eq 0 ] && echo "gate: open" || echo "gate: CLOSED"
exit "$FAILED"
