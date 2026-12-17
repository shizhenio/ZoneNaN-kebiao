#!/bin/bash
# Run from any directory on a Mac with Xcode and an iOS simulator runtime.
set -euo pipefail
cd "$(dirname "$0")/../.."
project="$PWD/ios/ZoneNaN.xcodeproj"
out="$PWD/build/ios"
temp="$(mktemp -d)"
mkdir -p "$out"
device=""
phase="${1:-all}"
case "$phase" in
    all|verify|full|standalone|simulator) ;;
    *) echo "Expected all, verify, full, standalone or simulator" >&2; exit 2 ;;
esac
cleanup() {
    if [[ -n "$device" ]]; then
        xcrun simctl shutdown "$device" >/dev/null 2>&1 || true
        xcrun simctl delete "$device" >/dev/null 2>&1 || true
    fi
    if [[ -n "$temp" && "$temp" != / && -d "$temp" ]]; then rm -rf -- "$temp"; fi
}
trap cleanup EXIT

if [[ "$phase" == all || "$phase" == verify ]]; then
    xcodebuild -version
    xcrun --sdk iphoneos --show-sdk-version
    for file in ios/Support/{*plist,*.entitlements,*.xcprivacy} "$project/project.pbxproj"; do
        plutil -lint "$file"
    done
    xcrun --sdk macosx swiftc -sdk "$(xcrun --sdk macosx --show-sdk-path)" ios/Core/*.swift ios/Tests/main.swift -o "$temp/offline"
    "$temp/offline" | tee "$out/offline.txt"
fi

build() {
    local scheme="$1" destination="$2" config="$3" dd="$4"
    shift 4
    local log="$temp/$scheme-$config.log"
    echo "Building $scheme $config"
    if ! xcodebuild -project "$project" -scheme "$scheme" -configuration "$config" \
        -destination "$destination" -derivedDataPath "$dd" \
        COMPILER_INDEX_STORE_ENABLE=NO "$@" build >"$log" 2>&1; then
        grep -E -B 2 -A 4 'error:|fatal error|exception:|error building|unable to|failed with' "$log" | head -n 150 || true
        tail -n 26 "$log"
        return 1
    fi
    grep -E 'warning:|BUILD SUCCEEDED' "$log" | head -n 50 || true
}

package() {
    local scheme="$1" kind="$2" dd="$temp/$2"
    local dest="$out/ZoneNaN-1.3.0-$kind-Unsigned.ipa"
    build "$scheme" "generic/platform=iOS" Release "$dd" -sdk iphoneos \
         CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO
    local bundle="$dd/Build/Products/Release-iphoneos/$scheme.app"
    test "$(lipo -archs "$bundle/$scheme")" = arm64
    mkdir -p "$dd/stage/Payload"
    ditto --norsrc "$bundle" "$dd/stage/Payload/$scheme.app"
    (cd "$dd/stage"; COPYFILE_DISABLE=1 zip -qry "$dd/unsigned.ipa" Payload)
    mv "$dd/unsigned.ipa" "$dest"
}

if [[ "$phase" == all || "$phase" == full ]]; then
    package ZoneNaN Full
fi
if [[ "$phase" == all || "$phase" == standalone ]]; then
    package ZoneNaNStandalone Standalone
    python3 ios/Scripts/verify.py "$out" | tee "$out/bundles.txt"
    (cd "$out"; shasum -a 256 ZoneNaN-1.3.0-*-Unsigned.ipa > SHA256SUMS.txt)
fi
if [[ "$phase" != all && "$phase" != simulator ]]; then exit 0; fi

# Use a new simulator so existing local apps, login cookies and timetables are untouched.
xcrun simctl list devices available --json > "$temp/devices.json"
read -r model runtime <<< "$(python3 ios/Scripts/device.py < "$temp/devices.json")"
device="$(xcrun simctl create ZoneNaN-Tests "$model" "$runtime")"
xcrun simctl boot "$device"
build ZoneNaN "platform=iOS Simulator,id=$device" Debug "$temp/sim" -sdk iphonesimulator \
    CODE_SIGN_IDENTITY=- CODE_SIGNING_ALLOWED=YES
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" "$temp/sim/Build/Products/Debug-iphonesimulator/ZoneNaN.app"
id="$(plutil -extract CFBundleIdentifier raw "$temp/sim/Build/Products/Debug-iphonesimulator/ZoneNaN.app/Info.plist")"
docs="$(xcrun simctl get_app_container "$device" "$id" data)/Documents"
mkdir -p "$docs"
python3 ios/Scripts/fixtures.py "$docs"
SIMCTL_CHILD_ZONENAN_SELFTEST=1 xcrun simctl launch "$device" "$id"
for ((i=0;i<60;i++)); do
    if [[ -s "$docs/test-result.txt" ]]; then break; fi
    sleep 1
done
if [[ ! -s "$docs/test-result.txt" ]]; then
    echo "Simulator did not report results"
    xcrun simctl spawn "$device" log show --last 65s --style compact --predicate 'process == "ZoneNaN"' | tail -n 35 || true
    exit 1
fi
cat "$docs/test-result.txt" | tee "$out/simulator.txt"
xcrun simctl status_bar "$device" override --time 12:06 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4 || true
for screen in welcome day week duty widgets sync night; do
    view="$screen"
    if [[ "$screen" == night ]]; then
        xcrun simctl ui "$device" appearance dark
        view=day
    fi
    SIMCTL_CHILD_ZONENAN_PREVIEW="$view" xcrun simctl launch --terminate-running-process "$device" "$id" \
        -AppleLanguages '(zh-Hans)' -AppleLocale zh_CN
    sleep 3
    xcrun simctl io "$device" screenshot "$out/$screen.png"
done
python3 - "$out" <<'PY'
from pathlib import Path
import struct
import sys

out = Path(sys.argv[1])
screens = [out / (s + ".png") for s in "welcome day week duty widgets sync night".split()]
data = [s.read_bytes() for s in screens]
if len(set(data)) != len(data):
    raise SystemExit("Duplicated simulator captures")
for img in data:
    width, height = struct.unpack_from(">II",img,16)
    if width < 640 or height <= width or len(img) < 20000:
        raise SystemExit("Check simulator capture")
print("PASS seven distinct portrait captures", width, height)
PY
grep -qx 'PASS simulator' "$out/simulator.txt"
xcrun simctl terminate "$device" "$id" || true
xcrun simctl ui "$device" appearance light
echo "Testing sample timetable, local changes, relaunch and notification settings."
if ! xcodebuild -project "$project" -scheme ZoneNaN -configuration Debug \
    -destination "platform=iOS Simulator,id=$device" -derivedDataPath "$temp/sim" \
    -sdk iphonesimulator COMPILER_INDEX_STORE_ENABLE=NO CODE_SIGN_IDENTITY=- CODE_SIGNING_ALLOWED=YES \
    -parallel-testing-enabled NO -only-testing:ZoneNaNUITests test > "$temp/ui.log" 2>&1; then
    grep -E 'Test Case |error:|Assertion|Failed|failed|Test Suite' "$temp/ui.log" | tail -n 35
    tail -n 15 "$temp/ui.log"
    exit 1
fi
grep -E 'Test Case .* passed|Executed [0-9]+ tests|TEST SUCCEEDED' "$temp/ui.log" | tee "$out/ui.txt"
grep -q 'Executed 2 tests, with 0 failures' "$out/ui.txt"
echo "All iOS checks passed."
