#!/usr/bin/env bash
# The phone tests (src/androidTest) on the emulator GitHub has just started. Called by emulator-tests.yml.
set -uo pipefail
NAME=$1
LOCALE=${2:-en-US}
# Wait until Android has really finished starting; adb answering is not enough.
wait_boot() {
  adb wait-for-device
  for _ in $(seq 150); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return 0
    sleep 2
  done
  echo "::error::$NAME: Android did not finish starting"; exit 1
}
wait_boot
# The language is set here, once Android is fully up (needs root; google_apis images allow it), then one restart.
CUR=$(adb shell 'getprop persist.sys.locale; getprop ro.product.locale' | tr -d '\r' | grep -m1 .)
if [ "$CUR" != "$LOCALE" ]; then
  adb root >/dev/null; sleep 3; adb wait-for-device
  adb shell setprop persist.sys.locale "$LOCALE"
  adb reboot
  # Wait for the old start to end: until then sys.boot_completed still says 1.
  for _ in $(seq 60); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] || break; sleep 1
  done
  wait_boot
  adb shell input keyevent 82 || true; adb shell wm dismiss-keyguard || true # the runner unlocked only the first start
  [ "$(adb shell getprop persist.sys.locale | tr -d '\r')" = "$LOCALE" ] || { echo "::error::$NAME: could not set language $LOCALE"; exit 1; }
fi
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell settings put secure long_press_timeout 1500
echo "::notice::$NAME: Android $(adb shell getprop ro.build.version.release | tr -d '\r'), language $(adb shell getprop persist.sys.locale | tr -d '\r'), $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
adb logcat -G 16M || true
adb logcat -v time DocScan:V AndroidRuntime:E '*:S' > emulator-logcat.txt &
LOG=$!
gradle -p android connectedDebugAndroidTest -PoneAbi=x86_64 --console=plain 2>&1 | tee emulator.log
CODE=${PIPESTATUS[0]}
kill $LOG 2>/dev/null
python3 - "$NAME" "$CODE" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
name, code = sys.argv[1], int(sys.argv[2])
passed = skipped = 0
bad = []
for f in glob.glob("android/app/build/outputs/androidTest-results/connected/**/*.xml", recursive=True):
    for case in ET.parse(f).getroot().iter("testcase"):
        wrong = list(case.findall("failure")) + list(case.findall("error"))
        test = case.get("classname").split(".")[-1] + "." + case.get("name")
        if wrong:
            lines = (wrong[0].text or wrong[0].get("message") or "").strip().splitlines()
            bad.append(test + ": " + " | ".join(lines[:2] + [l.strip() for l in lines[2:] if "com.docscan" in l][:4]))
        elif case.find("skipped") is not None: skipped += 1
        else: passed += 1
for b in bad[:9]: print("::error::" + (name + " " + b).replace("%", "%25")[:900])
print(f"::{'notice' if not bad and passed else 'error'}::{name}: {passed} passed, {len(bad)} failed, {skipped} skipped")
if code and not bad:
    for l in [l for l in open("emulator.log") if l.startswith(("e: ", "   > ", "Execution failed", "* What"))][:8]: print("::error::" + l.strip().replace("%", "%25"))
PY
exit "$CODE"
