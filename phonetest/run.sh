#!/usr/bin/env bash
# Starts a virtual phone and runs the tests on it. Usage: phonetest/run.sh <api> <wcmp.apk> <phonetest.apk> <output folder>
set -uo pipefail
API=$1; WCMP_APK=$2; TEST_APK=$3; OUT=$4
TEST=com.numan.wcmp.phonetest
mkdir -p "$OUT"
BIN="$ANDROID_HOME/cmdline-tools/latest/bin"
export PATH="$BIN:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
# Both tools have to look in the same place, and on GitHub they otherwise don't
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
IMAGE="system-images;android-$API;google_apis;x86_64"

yes | sdkmanager --install "$IMAGE" emulator platform-tools > "$OUT/sdk.log" 2>&1
echo no | avdmanager create avd --force --name phone --package "$IMAGE" --device pixel_5 >> "$OUT/sdk.log" 2>&1
emulator -list-avds | grep -qx phone || { echo "The virtual phone was not made"; tail -20 "$OUT/sdk.log"; exit 2; }
emulator -avd phone -no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim \
  -camera-front emulated -camera-back emulated -memory 4096 > "$OUT/emulator.log" 2>&1 &

wait_for_phone() {
  timeout 300 adb wait-for-device || return 1
  for _ in $(seq 1 150); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
  done
  # Android goes on settling for a while after it says that it is ready
  adb shell 'while ! pm path android > /dev/null 2>&1; do sleep 1; done'
  sleep 20
}

# The way a person does it. "adb reboot" pulls the plug, and then no app hears that the phone goes off.
# Android 10 leaves no other way, because its shell may not restart the phone
restart_phone() {
  if [ "$API" -lt 30 ]; then adb reboot; sleep 5; return; fi
  # Gone once the phone has started again
  adb shell setprop debug.wcmp.before yes
  adb shell svc power reboot
  for _ in $(seq 1 60); do
    sleep 2
    [ "$(timeout 10 adb shell 'echo is-$(getprop debug.wcmp.before)' 2>/dev/null | tr -d '\r')" = "is-" ] && return 0
  done
  echo "The phone did not restart by itself"; adb reboot; sleep 5
}

# Until the PIN is entered after a restart, Android keeps every app's files locked
unlock_phone() {
  for _ in 1 2 3 4 5; do
    adb shell input keyevent KEYCODE_WAKEUP; sleep 2
    adb shell wm dismiss-keyguard; sleep 3
    adb shell input text 1234; adb shell input keyevent KEYCODE_ENTER; sleep 6
    adb shell dumpsys user | grep -q RUNNING_UNLOCKED && { echo "The phone is unlocked"; return 0; }
  done
  echo "The phone did not unlock after the restart"; adb shell dumpsys user | grep -i state | head -3
}

# Somebody tries PINs right after the restart. No test can run yet, so this presses the phone's own keys
wrong_pins_before_unlock() {
  local keys=/data/local/tmp/keys.xml early=no seen="" try=0
  # The lock screen can take a moment to be there after a restart
  for _ in 1 2 3 4 5; do
    adb shell input keyevent KEYCODE_WAKEUP; sleep 2
    adb shell wm dismiss-keyguard; sleep 3
    adb shell uiautomator dump $keys > /dev/null 2>&1
    adb shell cat $keys > "$OUT/keys.xml" 2> /dev/null
    grep -q 'id/key_enter' "$OUT/keys.xml" && break
  done
  adb shell dumpsys user | grep -q RUNNING_LOCKED && early=yes
  for pin in 9999 8888 7777; do
    try=$((try + 1))
    # After a photo the phone shows its lock screen again, without the keys
    adb shell wm dismiss-keyguard; sleep 2
    # Where the keys are. A phone without them hears a keyboard
    local taps
    taps=$(python3 - "$OUT/keys.xml" "$pin" <<'PY'
import re, sys
text = open(sys.argv[1], errors="replace").read()
def middle(key):
    found = re.search(r'resource-id="com\.android\.systemui:id/key%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % key, text)
    left, top, right, bottom = map(int, found.groups())
    return f"input tap {(left + right) // 2} {(top + bottom) // 2}"
try:
    print("; ".join(middle(key) for key in [*sys.argv[2], "_enter"]))
except AttributeError:
    print(f"input text {sys.argv[2]}; input keyevent KEYCODE_ENTER")
PY
)
    adb shell "$taps"
    for _ in $(seq 1 12); do
      if adb shell dumpsys activity activities | grep -q "PhoneLockPhotoActivity"; then seen="$seen$try"; break; fi
      sleep 0.5
    done
    sleep 7
  done
  adb shell setprop debug.wcmp.early $early
  adb shell setprop debug.wcmp.early.screens "${seen:-none}"
  echo "Before the first unlock: $early. The photo screen was seen after try: ${seen:-none}"
  # The lock hears a keyboard again once the screen has been off
  adb shell input keyevent KEYCODE_SLEEP; sleep 2
}

run() { # name, test class
  echo "== $1"
  timeout 900 adb shell am instrument -w -e class "$TEST.$2" "$TEST/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$1.txt" 2>&1
  tail -n 4 "$OUT/$1.txt"
}

if ! wait_for_phone; then echo "The virtual phone did not start"; tail -20 "$OUT/emulator.log"; exit 2; fi
adb shell getprop ro.build.version.release
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb shell settings put global $scale 0
done
adb shell settings put system screen_off_timeout 1800000
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell locksettings set-pin 1234
adb install -g "$TEST_APK" && adb install "$WCMP_APK" || exit 3
adb logcat -G 16M; adb logcat -c

run 1-first-use FirstUseTest
run 2-lock LockTest
run 6-health HealthTest
run 7-coming-back ComingBackTest
run 8-search SearchTest
run 9-pause PauseTest
run 10-phone-lock PhoneLockTest
run 11-changes ChangesTest
run 3-force-stop StopTest
run 14-allow-wrong-pins FirstUnlockTest#before
run 12-before-restart RestartTest#before
adb logcat -d > "$OUT/logcat-1.txt"
adb pull /data/local/tmp/pictures "$OUT/pictures" > /dev/null 2>&1

echo "== restart"
restart_phone; wait_for_phone; adb logcat -G 16M
wrong_pins_before_unlock
unlock_phone
run 15-before-first-unlock FirstUnlockTest#after
run 16-after-first-unlock FirstUnlockTest#later
run 4-after-restart AfterRestartTest
run 13-restart-report RestartTest#after

echo "== update"
adb install -r "$WCMP_APK"; sleep 5
run 5-after-update AfterRestartTest
adb logcat -d > "$OUT/logcat-2.txt"
adb emu kill > /dev/null 2>&1

python3 "$(dirname "$0")/report.py" "$API" "$OUT"
