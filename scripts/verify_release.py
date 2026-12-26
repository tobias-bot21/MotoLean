#!/usr/bin/env python3
"""Release invariants: enforce privacy/permissions and check the bundle before distribution."""
from pathlib import Path
from zipfile import ZipFile
from xml.etree import ElementTree as ET
import sys
a="{http://schemas.android.com/apk/res/android}"
root=ET.parse(sys.argv[1]).getroot()
app=root.find("application")
assert root.get("package")=="de.motolean.pro", "Package identity changed"
assert root.get(a+"versionCode")=="5", "Unexpected release code"
assert root.find("uses-sdk").get(a+"targetSdkVersion")=="36", "Play target API 36 required"
permissions={p.get(a+"name") for p in root.findall("uses-permission")}
assert "android.permission.INTERNET" not in permissions, "Unexpected network access"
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
    assert "base/assets/privacy_de.txt" in names
    assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".RSA",".DSA",".EC",".SF")) for n in names),"Expected unsigned AAB"
    native=[n for n in names if n.endswith(".so")]
    if native:
        print("Native libraries require a separate 16 KB alignment/device check:",native)
    else:
        print("No native libraries in app bundle; still test on physical/16 KB devices.")
print("Release manifest and AAB privacy/signing invariants passed.")
