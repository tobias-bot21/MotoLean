#!/usr/bin/env python3
"""Capture actual MotoLean demo screens on a clean emulator; never use private ride data."""
from pathlib import Path
import re, subprocess, time, xml.etree.ElementTree as ET

OUT = Path("artifacts/store-screenshots")
OUT.mkdir(parents=True, exist_ok=True)
PACKAGE = "de.motolean.pro"

def adb(*args, capture=True):
    return subprocess.check_output(["adb",*args], timeout=35) if capture else subprocess.run(["adb",*args],check=True,timeout=35)

def tree():
    adb("shell","uiautomator","dump","/sdcard/motolean-window.xml")
    return ET.fromstring(adb("exec-out","cat","/sdcard/motolean-window.xml"))

def find(label,timeout=30):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            for n in tree().iter("node"):
                values=(n.attrib.get("text",""),n.attrib.get("content-desc",""))
                if any(label.casefold() == value.casefold() for value in values):
                    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.attrib["bounds"]))
                    if x2>x1 and y2>y1:
                        return ((x1+x2)//2,(y1+y2)//2)
        except (ET.ParseError,subprocess.CalledProcessError,subprocess.TimeoutExpired):
            pass
        time.sleep(0.5)
    raise RuntimeError("UI label not found: "+label)

def tap(label,timeout=30):
    x,y=find(label,timeout)
    adb("shell","input","tap",str(x),str(y))
    time.sleep(0.7)

def shot(name):
    data=adb("exec-out","screencap","-p")
    if not data.startswith(b"\x89PNG\r\n\x1a\n"): raise RuntimeError("ADB screenshot invalid")
    (OUT/f"{name}.png").write_bytes(data)

adb("shell","wm","size","1080x1920")
adb("shell","wm","density","360")
adb("shell","settings","put","system","screen_off_timeout","600000")
adb("shell","input","keyevent","KEYCODE_WAKEUP")
adb("shell","wm","dismiss-keyguard")
adb("shell","pm","clear",PACKAGE)
adb("shell","am","start","-n",PACKAGE+"/.MainActivity")
tap("Demo testen",45)
time.sleep(2)
find("DEMO")
shot("01-cockpit-demo")
# Exercise Free gates, local ad preview and the one-time purchase simulation before screenshots.
tap("Settings")
tap("Rechtliches")
find("Support per E-Mail")
tap("Impressum")
find("Schließen")
shot("07-impressum-entwurf")
tap("Zurück")
tap("Datenschutzerklärung")
find("Schließen")
tap("Zurück")
tap("Nutzungshinweise")
find("Schließen")
tap("Schließen")
find("MotoLean Free")
tap("Testwerbung im Stand aktivieren")
find("Werbung · lokale Testfläche")
shot("05-free-testmodus")
tap("Testwerbung ausschalten")
tap("Pro testen · 4,99 € (Simulation)")
find("Testkauf simulieren")
shot("06-pro-dialog")
tap("Testkauf simulieren")
find("Test-Pro aktiviert. Es wurde nichts berechnet.")
tap("Kauf wiederherstellen")
find("Testkauf wiederhergestellt.")
tap("Touren")
tap("2 Beispieltouren laden",45)
find("Übersicht",45)
time.sleep(2)
shot("02-touren-demo")
tap("Karte")
find("GPS-Strecke",30)
find("N ↑",30)
time.sleep(1)
shot("03-strecke-demo")
tap("Kurven")
find("Einzelkurven",30)
time.sleep(1)
shot("04-kurven-demo")
tap("Settings")
find("MotoLean Pro")
tap("Testkauf zurücksetzen")
find("MotoLean Free")
tap("Touren")
tap("Kurven · Pro")
find("Pro ansehen")
tap("Pro ansehen")
tap("Testkauf simulieren")
find("Einzelkurven")
print("Screenshots and Free/Pro smoke test saved to",OUT)
