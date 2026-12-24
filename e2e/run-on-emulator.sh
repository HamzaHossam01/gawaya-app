#!/usr/bin/env bash
# Runs inside reactivecircus/android-emulator-runner, on the booted emulator.
# The action executes the `script:` block line by line, each line in its own
# shell, so shell variables do NOT survive between lines. Everything therefore
# lives here, in one real script.
set -x

mkdir -p shots
rm -rf e2e/generated
mkdir -p e2e/generated

ls -l apk
APK=$(ls apk/*.apk | head -1)
echo "installing $APK"

adb shell settings put global verifier_verify_adb_installs 0 || true
# The headless swiftshader emulator occasionally ANRs the Pixel Launcher, and the
# system dialog then covers the app and blocks every flow. Hide error dialogs.
adb shell settings put global hide_error_dialogs 1 || true
adb shell settings put global anr_show_background 0 || true
adb shell settings put secure anr_show_background 0 || true
adb install -r -t "$APK"
adb shell pm list packages | grep -i gawaya || true
adb shell dumpsys package com.gawaya.app | grep -i versionName || true
# Pre-grant notifications so the runtime permission dialog does not block flows.
adb shell pm grant com.gawaya.app android.permission.POST_NOTIFICATIONS || true

# Split the single readable suite file into one flow per "# @flow <name>" block.
if [ -f e2e/flows.yaml ]; then
  awk '/^# @flow /{name=$3; f="e2e/generated/" name ".yaml"; next} {if (f!="") print >> f}' e2e/flows.yaml
fi
ls -l e2e/generated

echo "flow,status" > shots/summary.csv
for f in e2e/generated/*.yaml; do
  [ -e "$f" ] || continue
  n=$(basename "$f" .yaml)
  mkdir -p "shots/$n"
  EXTRA=""
  if maestro test --help 2>&1 | grep -q -- "--test-output-dir"; then
    EXTRA="--test-output-dir shots/$n"
  fi
  if [ "$n" = "25_vault_privacy" ]; then
    echo "===== device PIN for vault automation ====="
    adb shell locksettings set-pin 1234 || true
    adb shell wm dismiss-keyguard || true
    adb shell input keyevent 82 || true
    sleep 2
  fi
  if maestro test "$f" $EXTRA; then
    echo "$n,PASS" >> shots/summary.csv
  else
    echo "$n,FAIL" >> shots/summary.csv
  fi
  adb exec-out screencap -p > "shots/${n}-final.png" || true
  if [ "$n" = "25_vault_privacy" ]; then
    adb shell uiautomator dump /sdcard/vault_hierarchy.xml || true
    adb pull /sdcard/vault_hierarchy.xml "shots/vault_unlocked_hierarchy.xml" || true
  fi

  # Network-cut test: drop connectivity in the middle of the model download and bring it
  # back. The app must resume from the bytes it already has instead of starting over.
  if [ "$n" = "21_ai_setup" ]; then
    echo "===== cutting network for 15s to test download resume ====="
    adb shell cmd connectivity airplane-mode enable || adb shell svc wifi disable || true
    sleep 15
    adb shell cmd connectivity airplane-mode disable || adb shell svc wifi enable || true
    sleep 8
    echo "===== network restored ====="
  fi
done

echo "===== SUMMARY ====="
cat shots/summary.csv
ls -la shots
