#!/usr/bin/env bash
set -euo pipefail
mkdir -p check
sdk_bin=$(dirname "$(find "$ANDROID_HOME/cmdline-tools" -type f -name sdkmanager | sort -V | tail -n 1)")
export PATH="$sdk_bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
command -v sdkmanager avdmanager adb
image='system-images;android-36;google_apis;x86_64'
sudo chmod a+rw /dev/kvm
sdkmanager --install 'emulator' "$image" >check/sdk-install.log || { tail -c 1500 check/sdk-install.log; exit 1; }
avdmanager create avd -n p1test -k "$image" -d pixel --force <<< no
"$ANDROID_HOME/emulator/emulator" -avd p1test -no-audio -no-window -no-boot-anim \
    -no-snapshot -gpu swiftshader -memory 2048 -cores 2 >check/emulator.log 2>&1 &
trap 'adb logcat -d -b crash >check/crashes.txt || true; adb emu kill || true' EXIT
sleep 3
kill -0 $! || { tail -n 25 check/emulator.log; exit 1; }
timeout 320 bash -c 'adb wait-for-device; until adb shell getprop sys.boot_completed | grep -q 1; do sleep 3; done'
adb shell input keyevent 82
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell wm size 1080x2340
adb shell wm density 420
adb install -r dist/P1Pocket.apk
adb shell input keyevent 82
python3 ci/smoke.py
grep -h 'TOTAL PSS:' check/memory-*.txt | tee -a "$GITHUB_STEP_SUMMARY"
