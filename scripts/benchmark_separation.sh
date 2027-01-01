#!/bin/sh
# Installs the separation benchmark on the connected device, runs it and removes it again.
#
#   scripts/benchmark_separation.sh [model ...]
#
# THREADS lists the thread counts to try, LOW_MEMORY the runtime settings (false, true) and
# SECONDS_EXTRA keeps each model running that long. Each run waits for the device to cool down.
set -eu

cd "$(dirname "$0")/.."
. scripts/env.sh
package=com.tranchihieu.offlinesing.separation.test

./gradlew :separation:assembleDebugAndroidTest -q
adb install -r -t separation/build/outputs/apk/androidTest/debug/separation-debug-androidTest.apk
trap 'adb uninstall "$package" >/dev/null' EXIT

# Rests, then waits up to five minutes for throttling to drop to THERMAL_LIMIT. Some devices
# report light throttling (1) even when idle, for example while charging.
cool_down() {
    sleep "${REST_SECONDS:-45}"
    for _ in $(seq 30); do
        status=$(adb shell dumpsys thermalservice | grep -m1 'Thermal Status:' | tr -dc 0-9)
        [ "$status" -le "${THERMAL_LIMIT:-1}" ] && return
        sleep 10
    done
    echo "still warm, measuring anyway"
}

[ $# -gt 0 ] || set -- spleeter mdx_9482 mdx_voc_ft
for model in "$@"; do
    for threads in ${THREADS:-4}; do
        for low in ${LOW_MEMORY:-false}; do
            cool_down
            adb shell am instrument -w -e model "$model" -e threads "$threads" -e lowMemory "$low" \
                -e seconds "${SECONDS_EXTRA:-0}" "$package/androidx.test.runner.AndroidJUnitRunner" |
                grep --line-buffered -E 'BENCH|FAIL|Error|Exception|^OK' || true
        done
    done
done
