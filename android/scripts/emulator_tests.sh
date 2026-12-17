#!/usr/bin/env bash
# The phone tests (src/androidTest) on the emulator GitHub has just started. Called by emulator-tests.yml.
set -uo pipefail
NAME=$1
adb wait-for-device
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell settings put secure long_press_timeout 1500
echo "::notice::$NAME: Android $(adb shell getprop ro.build.version.release | tr -d '\r'), language $(adb shell getprop persist.sys.locale | tr -d '\r'), $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
adb logcat -G 16M || true
adb shell setprop log.tag.CameraX DEBUG
echo "::notice::config $(adb shell am get-config | head -1)"
adb logcat -v time '*:D' > emulator-logcat.txt &
LOG=$!
gradle -p android connectedDebugAndroidTest -PoneAbi=x86_64 -Pandroid.testInstrumentationRunnerArguments.class=com.docscan.app.CameraTest#retakeFromTheEdgesDropsTheShot,com.docscan.app.CameraTest#savesStraightFromTheResult --console=plain 2>&1 | tee emulator.log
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
