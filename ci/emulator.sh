#!/usr/bin/env bash
set -euo pipefail
mkdir -p check
sdk_bin="$ANDROID_HOME/cmdline-tools/24.0/bin"
if [[ ! -x "$sdk_bin/sdkmanager" ]]; then
    sdk_bin=$(dirname "$(find "$ANDROID_HOME/cmdline-tools" -type f -name sdkmanager | sort -V | tail -n 1)")
fi
export PATH="$sdk_bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
command -v sdkmanager avdmanager adb
image='system-images;android-36;google_apis;x86_64'
sudo chmod a+rw /dev/kvm
timeout 540 sdkmanager --channel=0 --install 'emulator' "$image" >check/sdk-install.log || { tail -c 1500 check/sdk-install.log; exit 1; }
{
    sdkmanager --version
    adb version
    grep '^Pkg.Revision' "$ANDROID_HOME/emulator/source.properties"
} | tee check/sdk-versions.txt
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
avd="$ANDROID_AVD_HOME/p1test.avd"
timeout 45 avdmanager create avd -n p1test -k "$image" -d pixel -p "$avd" --force <<< no
test -s "$avd/config.ini"
# Command-line tools and emulator releases can use different default AVD homes.
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-36\n' "$avd" > "$ANDROID_AVD_HOME/p1test.ini"
emulator -list-avds | tee check/avds.txt
grep -Fxq p1test check/avds.txt
adb start-server
emulator -accel-check
"$ANDROID_HOME/emulator/emulator" -avd p1test -no-audio -no-window -no-boot-anim \
    -no-snapshot -gpu software -feature -Vulkan -camera-back none -memory 2560 -cores 2 >check/emulator.log 2>&1 &
pid=$!
trap 'timeout 10 adb logcat -d -b crash >check/crashes.txt || true; timeout 10 adb emu kill || true' EXIT
start=$SECONDS
until timeout 8 adb shell getprop sys.boot_completed 2>/dev/null | grep -q 1; do
    if ! kill -0 "$pid" || (( SECONDS - start > 240 )); then
        tail -n 40 check/emulator.log
        timeout 8 adb logcat -d -t 120 >check/startup.log || true
        exit 1
    fi
    sleep 3
done
echo "Booted in $((SECONDS - start)) seconds"
# Let the first-boot launcher finish before changing display metrics.
sleep 10
timeout 20 adb shell input keyevent 82
timeout 15 adb shell settings put global window_animation_scale 0
timeout 15 adb shell settings put global transition_animation_scale 0
timeout 15 adb shell settings put global animator_duration_scale 0
timeout 20 adb shell wm size 1080x2340
timeout 20 adb shell wm density 420
timeout 60 adb install -r dist/P1Pocket.apk
timeout 20 adb shell input keyevent 82
ui=0
timeout 600 python3 -u ci/smoke.py || ui=$?
timeout 45 adb install -r app/build/outputs/apk/debug/app-debug.apk
timeout 45 adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
debug=io.github.lbdslbds.p1pocket.debug
adb shell pm grant "$debug" android.permission.BLUETOOTH_CONNECT
adb shell pm grant "$debug" android.permission.POST_NOTIFICATIONS
timeout 70 adb shell am instrument -w "$debug.test/io.github.lbdslbds.p1pocket.PrintProbe" | tee check/progress.txt
grep -q "P1 progress test passed" check/progress.txt
if (( ui != 0 )); then exit "$ui"; fi
grep -h 'TOTAL PSS:' check/memory-*.txt | tee -a "$GITHUB_STEP_SUMMARY"
