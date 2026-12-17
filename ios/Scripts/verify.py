"""Validate the two unsigned iPhone bundles without requiring Apple's SDK."""
import hashlib
import plistlib
import struct
import sys
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parents[2]
out = Path(sys.argv[1])


def inspect(path, target, standalone):
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        names = z.namelist()
        assert len(set(names)) == len(names)
        assert all(f.startswith("Payload/") and ".." not in f.split("/") for f in names)
        unwanted = ("embedded.mobileprovision", "_CodeSignature/", ".p12", ".p8", ".html",
                    "Signing.xcconfig", ".sqlite", ".gcm", ".znt", ".DS_Store", ".keystore")
        assert not any(part in entry for part in unwanted for entry in names)
        folder = "Payload/" + target + ".app/"

        def check_bundle(base, binary):
            info = plistlib.loads(z.read(base + "Info.plist"))
            assert info["CFBundleExecutable"] == binary
            assert info["CFBundleSupportedPlatforms"] == ["iPhoneOS"]
            assert info["MinimumOSVersion"] == "17.0"
            assert info["CFBundleShortVersionString"] == "1.3.0"
            privacy = plistlib.loads(z.read(base + "PrivacyInfo.xcprivacy"))
            assert not privacy["NSPrivacyTracking"]
            # Thin 64-bit Mach-O executable, ARM64, device platform.
            exe = z.read(base + binary)
            assert z.getinfo(base + binary).external_attr >> 16 & 0o111
            header = struct.unpack_from("<8I", exe)
            assert header[0] == 0xfeedfacf and header[1] == 0x0100000c and header[3] == 2
            start = 32
            platforms = []
            for _ in range(header[4]):
                command, size = struct.unpack_from("<II", exe, start)
                assert size >= 8 and start + size <= len(exe)
                if command == 0x32:
                    platforms.append(struct.unpack_from("<I", exe, start + 8)[0])
                start += size
            assert platforms == [2], platforms
            assert all(key not in exe for key in (b"ZONENAN_SELFTEST", b"ZONENAN_PREVIEW", b"ZONENAN_UI_SUITE"))
            return info

        app = check_bundle(folder, target)
        assert app["CFBundlePackageType"] == "APPL"
        assert not app.get("NSAppTransportSecurity", {}).get("NSAllowsArbitraryLoads", False)
        assert "NSLocationWhenInUseUsageDescription" in app and not app.get("UIBackgroundModes")
        assert folder + "Assets.car" in names
        for script in ["school.js", "checkin.js", "auto-duty.js"]:
            assert z.read(folder + script) == (root / "app/src/main/assets" / script).read_bytes()
        if standalone:
            assert app["CFBundleIdentifier"].endswith(".standalone")
            assert not any(".appex/" in f for f in names)
        else:
            widget = check_bundle(folder + "PlugIns/ZoneWidgets.appex/", "ZoneWidgets")
            assert widget["CFBundleIdentifier"] == app["CFBundleIdentifier"] + ".widgets"
            assert widget["WidgetGroup"] == app["WidgetGroup"] == "group." + app["CFBundleIdentifier"]
            assert widget["NSExtension"]["NSExtensionPointIdentifier"] == "com.apple.widgetkit-extension"
            assert widget["CFBundleVersion"] == app["CFBundleVersion"]
    print("PASS", path.name, app["CFBundleIdentifier"], "arm64 iPhoneOS", hashlib.sha256(path.read_bytes()).hexdigest())


if not __debug__:
    raise SystemExit("Run without Python optimization.")
for name, scheme in [("Full","ZoneNaN"),("Standalone","ZoneNaNStandalone")]:
    inspect(out / ("ZoneNaN-1.3.0-" + name + "-Unsigned.ipa"), scheme, name == "Standalone")
