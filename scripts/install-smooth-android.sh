#!/bin/bash
# Builds the non-minified release variant (fast to build, not debuggable), installs it over the debug app and compiles it to
# native code, which Android refuses for a debuggable app. Use it to judge smoothness; use the debug build to debug.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}"
ADB="${ADB:-adb}"
./gradlew :androidApp:assembleNonMinifiedRelease
"$ADB" install -r -d androidApp/build/outputs/apk/nonMinifiedRelease/androidApp-nonMinifiedRelease.apk
"$ADB" shell cmd package compile -m speed -f moe.boundless
"$ADB" shell dumpsys package dexopt | grep -A2 "\[moe.boundless\]" | grep status
