#!/usr/bin/env python3
"""Release invariants: enforce privacy/permissions and check the bundle before distribution."""
from pathlib import Path
from zipfile import ZipFile
from xml.etree import ElementTree as ET
import sys
import struct
def elf_load_alignments(blob):
    # ELF64 only: Android 16-KB devices currently use 64-bit ABIs.
    assert blob[:4] == b"\x7fELF" and blob[4] == 2, "Expected ELF64"
    endian = "<" if blob[5] == 1 else ">"
    phoff = struct.unpack_from(endian+"Q", blob, 32)[0]
    entsize, count = struct.unpack_from(endian+"HH", blob, 54)
    assert entsize >= 56 and count > 0 and phoff + entsize*count <= len(blob)
    result = []
    for i in range(count):
        off = phoff + i*entsize
        p_type = struct.unpack_from(endian+"I", blob, off)[0]
        if p_type != 1: continue
        p_offset, p_vaddr = struct.unpack_from(endian+"QQ", blob, off+8)
        align = struct.unpack_from(endian+"Q", blob, off+48)[0]
        result.append((align, p_offset, p_vaddr))
    assert result, "ELF has no LOAD segments"
    return result

a="{http://schemas.android.com/apk/res/android}"
root=ET.parse(sys.argv[1]).getroot()
app=root.find("application")
assert root.get("package")=="de.motolean.pro", "Package identity changed"
assert root.get(a+"versionCode")=="8", "Unexpected release code"
assert root.find("uses-sdk").get(a+"targetSdkVersion")=="36", "Play target API 36 required"
play_test = "--play-test" in sys.argv
permissions={p.get(a+"name") for p in root.findall("uses-permission")}
if play_test:
    assert "android.permission.INTERNET" in permissions, "Play test requires network"
    assert "com.android.vending.BILLING" in permissions, "Play Billing missing"
    assert "com.google.android.gms.permission.AD_ID" not in permissions and "android.permission.ACCESS_ADSERVICES_AD_ID" not in permissions, "Advertising ID must be removed"
    ids = {e.get(a+"name"): e.get(a+"value") for e in app.findall("meta-data")}
    assert ids.get("com.google.android.gms.ads.APPLICATION_ID") == "ca-app-pub-3940256099942544~3347511713", "Only sample AdMob app ID allowed"
else:
    assert "android.permission.INTERNET" not in permissions, "Unexpected network access"
    assert "com.android.vending.BILLING" not in permissions, "Unexpected billing dependency"
    assert "com.google.android.gms.permission.AD_ID" not in permissions, "Unexpected advertising ID"
assert "android.permission.ACCESS_BACKGROUND_LOCATION" not in permissions, "Unexpected background-location permission"
assert "android.permission.FOREGROUND_SERVICE_LOCATION" in permissions, "Location service permission missing"
assert app.get(a+"allowBackup")=="false", "App backups must be disabled"
assert app.get(a+"debuggable","false")=="false", "Release must not be debuggable"
assert app.get(a+"dataExtractionRules"), "Data extraction rules missing"
service=next(s for s in app.findall("service") if s.get(a+"name","").endswith("TelemetryForegroundService"))
assert service.get(a+"exported")=="false" and service.get(a+"foregroundServiceType")=="location"
with ZipFile(sys.argv[2]) as z:
    assert z.testzip() is None
    names=z.namelist()
    assert "base/manifest/AndroidManifest.xml" in names
    for asset in ("privacy_de.txt", "impressum_de.txt", "terms_de.txt", "support_email.txt"):
        source = Path("app/src") / ("play" if play_test and asset == "privacy_de.txt" else "main") / "assets" / asset
        assert z.read("base/assets/" + asset) == source.read_bytes(), f"Legal asset mismatch: {asset}"
    assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".RSA",".DSA",".EC",".SF")) for n in names),"Expected unsigned AAB"
    native=[n for n in names if n.endswith(".so")]
    for lib in native:
        if "/arm64-v8a/" not in lib and "/x86_64/" not in lib:
            print("32-bit library (not a 16 KB device ABI):", lib)
            continue
        segments = elf_load_alignments(z.read(lib))
        print(lib, "PT_LOAD alignments:", [hex(a) for a, _, _ in segments])
        assert all(align >= 16384 and (file_offset - vaddr) % 16384 == 0
                   for align, file_offset, vaddr in segments), f"16 KB ELF alignment failed: {lib}"
    print("Native 64-bit ELF alignment check passed; real 16 KB device test still recommended.")
print("Release manifest and AAB privacy/signing invariants passed.")
