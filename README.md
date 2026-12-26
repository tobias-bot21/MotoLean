# MotoLean Pro – Nativer Motorrad-Schräglagenmesser (Android / Kotlin)

Komplettes natives Kotlin- & Jetpack-Compose-Projekt für einen präzisen Motorrad-Schräglagenmesser – speziell ausgelegt für die **Quad-Lock-Befestigung in der Mitte der Gabelbrücke**.

## Features im Überblick

- **Echte 3D-Sensormathematik ohne Gimbal-Lock:** Nutzt Android `SensorManager` (`TYPE_GAME_ROTATION_VECTOR` oder `TYPE_ROTATION_VECTOR`), `TYPE_GYROSCOPE` und `TYPE_LINEAR_ACCELERATION` mit frei definierbarer Bike-Basis `(Right, Forward, Up)` – **unabhängig von der Neigung des Handys zum Fahrer** mit getrenntem Roll- und Pitch-Winkel (bis zur geometrischen Grenze nahe einer vertikalen Fahrzeuglängsachse).
- **GPS-Zentripetal-Kompensation:** Schätzt in gleichmäßigen Kurven die Gleichgewichtsschräglage über $\phi_{\text{GPS}} = \arctan(v \cdot \Omega / g)$ (umschaltbar; bei ungültigen GPS-/Gyrodaten und schnellen Roll-/Pitch-Bewegungen reduziert oder deaktiviert).
- **Quad-Lock-Mitte Kalibrierungs-Assistent:**
  - 3-2-1-Countdown-Nullpunktkalibrierung (Mittelwert über 60 Sensor-Samples)
  - 2D-Live-Libelle & Neigungswinkel-Anzeige
  - Hochformat, Querformat Links/Rechts oder Automatisch (Displayausrichtung bei der Kalibrierung fixiert)
  - Feintrimmung für Roll (±5°), Pitch (±15°) und Gabelkopf-Yaw-Offset (±45°)
  - Live-Diagnose (Sensorquelle, Abtastrate in Hz, Montagewinkel, GPS-Genauigkeit)
- **Motorsport-Cockpit-HUD:**
  - Hochkontrastiger AMOLED-Dark-Mode (optional extra heller Sonnenlicht-Modus)
  - Analoge/digitale Canvas-Schräglagenanzeige mit Peak-Links/Rechts-Markern
  - Pitch-/Wheelie-Balken, G-Kraft-Diagramm (horizontal, keine Grip-Reserve), Live-Schräglagen-Sparkline
  - Haptik-/Ton-Warnung bei einstellbarer Warn- und Alarm-Schräglage
  - Vollbild-/Display-wach-Modus (`FLAG_KEEP_SCREEN_ON`)
  - Integrierter **Demo-Simulationsmodus** zum sofortigen Testen am Schreibtisch
- **Statistik, Diagramme & Touren-Logbuch:**
  - Aufzeichnung mit **Location-Foreground-Service** bei präziser Standortberechtigung, monotone Zeitbasis, automatische Zwischenspeicherung etwa alle 60 Sekunden
  - Gesamt- & Einzel-Tour-Auswertung (Max L/R, Ø Kurvenwinkel, Kurvenzähler L/R, Distanz, Vmax, Max-G)
  - Schräglagen-Histogramm (Links vs. Rechts in 10°-Klassen), interaktives Zeitdiagramm mit Scrubber & Kamm'scher Kreis
  - **CSV-, Telemetry-Overlay-CSV- (DJI / Action), GPX- und JSON-Export** über Android Sharesheet
  - Eingebaute Beispieltour zum sofortigen Ausprobieren der Charts
- **Voll konfigurierbar:** Sensorquelle, Fusionsmodus, Abtastrate, Vibrationsfilter/Dämpfung, Zentripetal-Schwelle, Einheiten (`km/h` / `mph`), Nachkommastellen, Skala (45°–65°), Warnschwellen, Logging-Intervall (5/10/20 Hz).


## Video-Overlay mit DJI Osmo Action / Telemetry Overlay

Über **Statistik → Telemetry Overlay CSV (DJI / Action)** exportiert die App eine direkt kompatible Custom-CSV-Datei (`MotoLean_<Tour>_TelemetryOverlay.csv`, UTF-8, Dezimalpunkt, Komma-getrennt):

- **Zeitstempel:** `utc (ms)` (Unix-Zeit in Millisekunden für automatische Zeitsynchronisation mit der Kamerauhr)
- **GPS & Tacho:** `lat (deg)`, `lon (deg)`, `alt (m)`, `speed (m/s)` (bei fehlendem GPS-Fix automatisch leer, damit keine `(0, 0)`-Sprünge entstehen)
- **Schräglage & Pitch:** `bank (deg)` (negativ = links, positiv = rechts), `pitch angle (deg)`
- **Beschleunigung:** `accel x (m/s²)`, `accel y (m/s²)` sowie `g_lat (G)` und `g_lon (G)` als Extra-Streams

Einfach in **Telemetry Overlay** neben dem DJI-Clip importieren (*Custom CSV*), über die Uhrzeit oder eine markante Kurve synchronisieren und bei Bedarf als transparentes Overlay-Video für DaVinci Resolve, CapCut oder Premiere exportieren.

## So bekommst du die fertige APK (ohne Android Studio!)

1. Auf [GitHub](https://github.com) ein neues Repository erstellen (privat oder öffentlich).
2. Den **Inhalt** dieses Ordners (inklusive des versteckten Ordners `.github/workflows/build-apk.yml`!) hochladen bzw. per `git push` pushen:
   ```bash
   git init
   git add .
   git commit -m "Initial MotoLean Pro Android project"
   git branch -M main
   git remote add origin https://github.com/DEIN-NAME/MotoLeanPro.git
   git push -u origin main
   ```
3. Auf GitHub oben auf den Tab **Actions** klicken → der Workflow **Build MotoLean Pro APK** startet automatisch (dauert ca. 2–4 Minuten).
4. Den abgeschlossenen Lauf öffnen → ganz unten unter **Artifacts** die Datei `MotoLeanPro-APK` herunterladen.
5. ZIP entpacken → `MotoLeanPro-debug.apk` aufs Android-Handy kopieren und installieren (*Installation aus unbekannten Quellen* für Dateimanager/Browser erlauben).

*(Alternativ kannst du das Projekt natürlich jederzeit direkt in Android Studio öffnen, synchronisieren und über **Build → Build Bundle(s) / APK(s) → Build APK(s)** bauen.)*

## Praxis-Tipps für die Quad-Lock-Mitte-Montage

- **Vibrationsdämpfer unbedingt nutzen:** Hochfrequente Motorvibrationen an der Gabelbrücke können optische Bildstabilisatoren der Handy-Kamera schädigen und Sensorrauschen erhöhen.
- **`GAME_ROTATION_VECTOR` bevorzugen:** Arbeitet ohne Magnetometer – Zündspulen, Lichtmaschine und Stahl-Lenkkopf verfälschen sonst leicht den Kompass.
- **Kalibrierung:** Motorrad im Stand auf ebenem Boden sicher senkrecht abstützen, Lenker geradeaus, 3-2-1-Kalibrierung starten.
- **Hinweis zur Sicherheit:** Messwerte dienen der nachträglichen Analyse. Keine Bedienung während der Fahrt. Schwellen und G-Kreis sind keine Aussage zur tatsächlichen Reifenhaftung oder sicheren Schräglage.


## Messgrenzen und Praxistest

- Der GPS-/Gyro-Wert ist eine Gleichgewichtsschätzung. Fahrerhaltung, Kurvenüberhöhung, Lenkbewegungen der Gabelbrückenhalterung, Vibrationen und Fehler der Smartphone-Sensorfusion können die Messung beeinflussen. Eine exakte Chassis-Schräglage ist ohne externe Referenz nicht garantiert.
- Für echte Fahrten ist eine Kalibrierung und ein aktueller 3D-Rotationssensor erforderlich. Der reine Beschleunigungssensor dient nur der Standdiagnose.
- Bei GPS-Verlust bleiben die Lagedaten verfügbar; Geschwindigkeit und GPS-Position werden als fehlend behandelt. Distanz ist eine Integration verfügbarer GPS-Geschwindigkeit, keine Schätzung während einer GPS-Lücke.
- Die aktive Fahrtzeit schließt Pausen aus; Export-Zeitstempel und Zeitdiagramm erhalten reale Zeitlücken für die Kamera-Synchronisation. GPX trennt Segmente über Lücken.
- Eine Fahrt kann nach Prozessabbruch nur bis zum letzten erfolgreichen Checkpoint wiederhergestellt werden. Ohne präzise Standortberechtigung pausiert sie, sobald die App in den Hintergrund wechselt. Zurückgelegte Demo-Touren zählen nicht zur echten Gesamtbilanz.
- Vor der Nutzung: am sicher abgestützten Motorrad die Anzeige gegen einen unabhängigen Winkelmesser bei 0°, links/rechts geneigt und unterschiedlichen Montagewinkeln prüfen. Danach den Demo-Modus, Pausieren/Fortsetzen, App-Wechsel, GPS-Verlust, Sperrbildschirm, Export und Wiederherstellung auf echten Android-Geräten testen. Keine Messwerte als Fahranweisung verwenden.

## MotoLean 1.2 – Tourenlabor

Unter **Touren** gibt es jetzt fünf Ansichten: Übersicht, Karte, Kurven, Vergleich und Video.

- **Karte:** Offline-GPS-Track mit Nordausrichtung, metrischem Raster, Zoom, Verschieben und antippbaren Messpunkten. Türkis = links, Orange = rechts; Farbe ist keine Haftungsbewertung. Keine Straßenkarten oder externen Kartendienste. GPS-Ausfälle, Aufnahmepausen und unplausible Positionssprünge werden nicht verbunden.
- **Kurven:** Einzelne links/rechts erkannte Kurven anhand der bei der Aufzeichnung gespeicherten Schräglagenschwelle. Dauer, maximale und mittlere Schräglage, Tempo bei Eintritt / maximaler Schräglage / Austritt, und Quer-G. Der sogenannte Scheitel ist der Messpunkt des maximalen Winkels, nicht notwendigerweise der fahrdynamische oder geometrische Kurvenscheitel.
- **Vergleich:** Zwei oder drei Touren nebeneinander; simulierte und echte Fahrten werden getrennt.
- **Import:** MotoLean-JSON und reguläre oder Telemetry-Overlay-CSV aus dem Android-Dateidialog. Keine beliebigen GPX-Dateien, da ihnen Schräglagendaten fehlen. Bei relativen CSV-Zeitstempeln gibt es keine absolute UTC-Zeit; der UTC-Overlay-Export ist dann deaktiviert. Alte Dateien bleiben lesbar.
- **Video:** Optional einen lokalen Videoclip auswählen, die Telemetrie darüber ansehen und den Zeitversatz in Sekunden einstellen. Positiver Offset bedeutet, dass das Video nach Beginn der Fahrt startete. SRT-Untertexte für Videoeditoren oder der bestehende Telemetry-Overlay-CSV-Export. Der Originalclip bleibt unverändert; die App rendert keinen neuen Videoclip. Ohne Video funktioniert die Vorschau ebenfalls.
- **Wintertest:** Mit „2 Beispieltouren laden“ gibt es sofort zwei gekennzeichnete simulierte Touren für Karte, Vergleich, Kurven und Video-Vorschau. Alle Verarbeitung erfolgt lokal.
- **Performance:** Bei nicht aktiver Aufzeichnung werden GPS und die 3D-Sensoren auf Touren- und Einstellungsseiten abgeschaltet. Nur sichtbare Live-Ansichten beziehen die hochfrequenten UI-Daten. Fahrten und Exporte werden zeilenweise verarbeitet, um zusätzliche große JSON-Arrays zu vermeiden.

Die reale Messgenauigkeit, Hintergrundaufzeichnung und der Video-Workflow auf konkreter Hardware benötigen weiterhin einen Gerätetest. Die App ist keine Anzeige einer sicheren Schräglage oder Reifenhaftung.

## Play Store (1.2.1 Beta)
Android 16 (API 36), minSdk 26. Das bestehende Paket de.motolean.pro bleibt erhalten. Der Play-Build ist zunächst ausschließlich zur geschlossenen Erprobung vorgesehen. Signierung, öffentliche Datenschutz-URL, Store-Eintrag und FGS-Deklaration: siehe [Play-Console-Checkliste](playstore/PLAY_CONSOLE.md). Der Workflow erzeugt ein **unsigniertes AAB** und eine separate Test-APK; der Kontoinhaber signiert ausschließlich mit seinem privaten Upload-Key. Neue Builds deaktivieren automatische Android-Backups; Fahrten vor einem Gerätewechsel oder einer Deinstallation als JSON sichern. GPS wird nach einer Zweck-Erklärung optional freigegeben. Bei aktiver echter GPS-Aufzeichnung mit zugelassenen Benachrichtigungen ermöglicht die Benachrichtigung auch das Pausieren. Ohne diese Voraussetzungen wird nur in der sichtbaren App aufgezeichnet.

## 1.3.0 beta.1: Free/Pro-Vorbereitung
Die Offline-Beta hat weiterhin vollen Funktionsumfang und keinerlei Werbe-/Billing-SDKs. Die Debug-APK erlaubt ein vollständig lokales, kostenloses Free/Pro-Rollenspiel inkl. Testwerbefläche. Der separate `play`-Build enthält Google Play Billing und Google-Testbanner mit UMP, aber standardmäßig keine aktivierten Käufe. Produktionswerbung, echte Zahlungen, AdMob- und Play-Konten sowie Nutzer-/Datenschutzfreigaben sind noch nicht eingerichtet. Siehe [Monetarisierungstests](playstore/MONETIZATION_TESTS.md).

## 1.3.1 beta.1: Rechtliches und Website-Entwurf
Der Rechtliches-Bereich in den Einstellungen enthält die Impressum-, Datenschutz- und Nutzungsentwürfe sowie E-Mail-Support. Für TOVEX Studios liegt ein statischer Website-Entwurf in `docs/` (lokal z. B. mit `python -m http.server --directory docs 8000` ansehen). Keine automatische Veröffentlichung. Betreiberangaben und rechtliche Prüfung fehlen noch; keine Live-Monetarisierung oder öffentliche Freigabe. Die App-Dokumente und Website-Texte werden gemeinsam aus `legal/` generiert. Siehe `playstore/PLAY_CONSOLE.md`.
