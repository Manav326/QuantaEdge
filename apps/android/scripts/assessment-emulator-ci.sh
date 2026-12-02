#!/usr/bin/env bash
# Deterministic Android assessment instrumentation entry point.
set -euo pipefail

: "${ANDROID_HOME:?ANDROID_HOME is required}"
: "${RUNNER_TEMP:?RUNNER_TEMP is required}"

diagnostics_dir="$RUNNER_TEMP/quantaedge-android-assessment"
mkdir -p "$diagnostics_dir"
logcat_file="$diagnostics_dir/emulator-logcat.txt"

echo "[ANDROID-QA] SDK: $ANDROID_HOME"
adb version
adb devices -l | tee "$diagnostics_dir/adb-devices-before-tests.txt"

# Require exactly one online emulator; never silently target a physical device
# or an ambiguous second emulator on a shared runner.
mapfile -t online_emulators < <(adb devices | awk '$2 == "device" && $1 ~ /^emulator-[0-9]+$/ { print $1 }')
if [[ "${#online_emulators[@]}" -ne 1 ]]; then
  echo "::error::Expected exactly one online Android emulator; found ${#online_emulators[@]}."
  adb devices -l || true
  exit 1
fi

serial="${online_emulators[0]}"
export ANDROID_SERIAL="$serial"
echo "[ANDROID-QA] Selected emulator: $ANDROID_SERIAL"

# Preserve device logs when Gradle or an instrumentation test fails.
adb -s "$ANDROID_SERIAL" logcat -c || true
adb -s "$ANDROID_SERIAL" logcat -b all -v threadtime > "$logcat_file" 2>&1 &
logcat_pid=$!
cleanup() {
  kill "$logcat_pid" >/dev/null 2>&1 || true
  wait "$logcat_pid" 2>/dev/null || true
  adb devices -l > "$diagnostics_dir/adb-devices-after-tests.txt" 2>&1 || true
  adb -s "$ANDROID_SERIAL" shell dumpsys activity activities > "$diagnostics_dir/activity-after-tests.txt" 2>&1 || true
}
trap cleanup EXIT

# Re-check boot completion at the test boundary rather than assuming ADB
# readiness from a transient device-list entry.
boot_completed=""
for attempt in $(seq 1 30); do
  state="$(adb -s "$ANDROID_SERIAL" get-state 2>/dev/null || true)"
  if [[ "$state" == "device" ]]; then
    boot_completed="$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$boot_completed" == "1" ]]; then
      break
    fi
  fi
  sleep 2
done

if [[ "$boot_completed" != "1" ]]; then
  echo "::error::Android emulator did not report sys.boot_completed=1 after the runner declared it ready."
  adb devices -l || true
  adb -s "$ANDROID_SERIAL" get-state || true
  adb -s "$ANDROID_SERIAL" shell getprop || true
  exit 1
fi

echo "[ANDROID-QA] Emulator boot completed."
adb -s "$ANDROID_SERIAL" shell input keyevent KEYCODE_WAKEUP
adb -s "$ANDROID_SERIAL" shell input keyevent KEYCODE_HOME
adb -s "$ANDROID_SERIAL" shell settings put global window_animation_scale 0
adb -s "$ANDROID_SERIAL" shell settings put global transition_animation_scale 0
adb -s "$ANDROID_SERIAL" shell settings put global animator_duration_scale 0
adb -s "$ANDROID_SERIAL" shell wm size
adb -s "$ANDROID_SERIAL" shell wm density
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.release
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk

echo "[ANDROID-QA] Running connected Android assessment instrumentation tests."
gradle --no-daemon --console=plain --stacktrace --info \
  -p apps/android \
  :app:connectedDebugAndroidTest \
  --build-cache

echo "[ANDROID-QA] Instrumentation tests completed successfully."
