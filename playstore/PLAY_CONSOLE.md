# MotoLean – Vorbereitung Play Console (geschlossene Beta)
Stand: 26.12.2026 · de.motolean.pro · Version 1.3.1-beta.1 (Code 8)

## Status und Verantwortlichkeiten

- Nur Test-Track, kein Produktionsrollout vor Straßen- und Gerätevalidierung.
- Kontoregistrierung, Identität, Entwickler-Darstellung, Verträge und Gebühren muss der Kontoinhaber in der Play Console abschließen.
- Gewählter Entwicklername: **TOVEX Studios**. Vor Verwendung auf Verwechslungsgefahr und Verfügbarkeit prüfen (insbesondere gegenüber ähnlich benannten Drittanbietern); keine Verbindung mit fremden Produkten behaupten.
- Supportadresse: toobizplayz21@gmail.com (ausdrücklich zur öffentlichen Verwendung angegeben).
- Die Datenschutzvorlage beschreibt die Technik; vor Veröffentlichung Betreiberidentität, erforderliche Kontaktdaten (z. B. ladungsfähige Anschrift), Rechtsgrundlagen und konkrete E-Mail-Aufbewahrung anhand der tatsächlichen Verhältnisse vervollständigen und prüfen. Keine privaten Daten im Repository speichern, die nicht zur Veröffentlichung bestimmt sind.

## Release-Bundle (ohne Geheimnisse im Repository)

Der CI-Workflow baut ein **unsigniertes Release-AAB**. Der Upload-Key gehört dem Kontoinhaber und darf nicht im Repository, Chat, Artifact oder einem Screenshot landen. Das Debug-APK ist nur zum direkten Gerätetest, Free/Pro-Käufe und Werbefläche werden lokal simuliert. Der separate PlayTest-Build enthält Google-SDKs; nicht mit den Offline-Angaben veröffentlichen.

### Einfachste Variante: Android Studio
1. Android Studio (Meerkat Patch 1 oder neuer), JDK 17, SDK 36. Dieses Release-Branch-Projekt öffnen.
2. Build › Generate Signed Bundle / APK › Android App Bundle › app › Create new (nur wenn noch kein Upload-Keystore existiert).
3. Einen eigenen Keystore an einem sicheren privaten Speicherort erstellen, Kennwörter sicher verwahren und eine verschlüsselte Sicherung anlegen. Bei späteren Updates denselben Upload-Key verwenden.
4. Release-Build wählen und AAB signieren. In Play Console Play App Signing einrichten; Google kann den eigentlichen App-Signing-Key erzeugen und verwalten.

### Alternativ: das heruntergeladene CI-AAB lokal signieren
JDK 17 installieren oder Android Studio JDK verwenden. Im Terminal/PowerShell im privaten Arbeitsordner:

```sh
keytool -genkeypair -v -keystore motolean-upload.jks -alias motolean-upload -keyalg RSA -keysize 2048 -validity 10000
jarsigner -keystore motolean-upload.jks -signedjar MotoLeanPro-release-signed.aab MotoLeanPro-release-unsigned.aab motolean-upload
jarsigner -verify -verbose -certs MotoLeanPro-release-signed.aab
```

Der erste Befehl ist einmalig bei einer neuen App. Die Programme fragen Kennwörter interaktiv ab; niemals als Klartext in Befehlen/Logs angeben. Ein selbstsigniertes Upload-Zertifikat ist hier normal. Bei bereits registriertem Upload-Key diesen weiterverwenden. Vor Upload sicherstellen, dass der signierte Dateiname und VersionCode korrekt sind. Nicht die APK und nicht einen Debug-Key für Google Play verwenden.

Eine bereits seitengeladene Debug-Installation hat eine andere Signatur als die Play-Version: vorher Touren als JSON exportieren, danach ggf. Debug-Version deinstallieren und über den Test-Track neu installieren.

## Store-Eintrag

- Textvorlage: de-DE/listing.txt. Gratis, keine Werbung, keine In-App-Käufe für den Offline-Beta-Build. Geplante Pro-Einmalzahlung 4,99 € erst nach separatem Test und Freigabe.
- App-Icon 512×512 und Feature Graphic 1024×500 werden vom Workflow erzeugt. Telefon-Screenshots: echte App aus Emulator/Demo; keine realen Fahrt- oder Personendaten. Mindestens zwei Screenshots prüfen und auswählen. Keine ungeprüften Mockups hochladen.
- Datenschutzerklärung: im App-Menü Einstellungen / Rechtliches / Datenschutzerklärung. HTML unter docs/privacy.html ist aus derselben Datei generiert. Für Play einen dauerhaft öffentlich erreichbaren, nicht editierbaren HTTPS-Link bereitstellen (z. B. GitHub Pages für docs/ nach Freigabe der Betreiberangaben). Die URL im Browser ohne Anmeldung überprüfen. Nicht einen privaten Repo-Link oder PDF verwenden.
- App-Zugriff frei: kein Login, Demo ohne Standortberechtigung. Altersgruppe und Inhaltsrating wahrheitsgemäß anhand der Console-Fragen; vorgesehen für Motorradfahrer, nicht speziell Kinder.

## Datensicherheit – Ausfüllhilfe, abschließend gegen das Build prüfen

Diese Version hat keine Internetberechtigung, keinen App-Server, keine Analytics-/Werbe-SDKs und keine Konten. Android-System-GPS, Sensoren, lokale Dateien, vom Nutzer ausgewählte Videos und Android-Dateiauswahl/Teilen. Keine automatische Übertragung an Entwickler oder Dritte durch die App. Nach Googles Definition ist ausschließlich lokale Verarbeitung keine Datenerhebung; ausdrücklich vom Nutzer ausgelöstes Teilen über das Sharesheet ist üblicherweise von der Offenlegung als Sharing ausgenommen. Prüfe jede Frage der aktuellen Console, auch die tatsächliche Release-Dependency-Liste. Keine pauschalen Rechts-/Datenschutzgarantien. Keine Kontolöschungs-URL notwendig mangels Nutzerkonto; Touren können in der App gelöscht werden. Die App-Daten sind nicht an ein Entwicklerkonto gekoppelt.

## Standort-Foreground-Service

- Typ location, Berechtigungen FOREGROUND_SERVICE und FOREGROUND_SERVICE_LOCATION.
- Präziser Standort für Strecke, Tempo und GPS-Kompensation; nur zur Kernfunktion. Kein ACCESS_BACKGROUND_LOCATION, keine automatische Aufzeichnung beim Booten.
- Aktive Fahrt durch Nutzer gestartet; GPS und Benachrichtigungen optional. Laufender Dienst mit Benachrichtigung und Pause-Aktion. Ohne diese Freigaben nur sichtbare App; Pause/Stop beendet den Dienst und gibt WakeLock frei. Ohne Dienst könnten während Sperrbildschirm/App-Wechsel Messpunkte verloren gehen.
- Für die FGS-Deklaration muss der Inhaber ein reales Bildschirmvideo aufnehmen, das Erklärung, Android-Freigaben, Start einer echten Aufzeichnung im Stand, App-Wechsel/Sperren, Benachrichtigung, Pause/Stop demonstriert. Keine erfundene Aufnahme und keine Fahrt für dieses Video nötig. Private GPS-Position vor Veröffentlichung unkenntlich machen.

## Test- und Freigabecheckliste

- [ ] Release-AAB mit privatem Upload-Key signieren und in Play Console verifizieren.
- [ ] Geräte-/Identitätsverifikation des Kontos (falls vorgeschrieben).
- [ ] Datenschutz-URL bestätigt, Store-Grafiken und Screenshots korrekt, Daten-/FGS-Formulare ausgefüllt.
- [ ] Interner Test oder geschlossener Test; bei neuem persönlichem Konto mindestens 12 kontinuierlich angemeldete Tester über 14 Tage. Rückmeldungen sammeln und Produktionszugang beantragen.
- [ ] Auf Android 13–17 prüfen: Berechtigungen verweigern/widerrufen; genaue/ungefähre Position, Benachrichtigungen, Rotation/Tablet, Aufnahme, Pause, Sperrbildschirm, Prozessabbruch, JSON/CSV-Import und Teilen, SRT/Videovorschau.
- [ ] 16-KB-Ausführung auf physischem Gerät/Emulator und Android-Vitals/Pre-Launch-Bericht prüfen. CI prüft die 64-Bit-ELF-Ausrichtung, APK-ZIP-Ausrichtung sowie die AAB-Konfiguration via Bundletool. Statische Prüfergebnisse ersetzen keinen Gerätetest.
- [ ] Physischer Motorradtest im Sommer gegen unabhängige Referenz: Halterung, Vibration, Roll/Pitch, GPS-Lücken, Messabweichungen, tatsächlicher Akkuverbrauch. Keine Bedienung während der Fahrt.
- [ ] Vor öffentlichem Rollout: Nutzerfeedback, Richtlinienstatus, Rechtstexte, Versionscode/Key prüfen; keine unvalidierten Sicherheitsversprechen.

Offizielle Hilfe:
- https://support.google.com/googleplay/android-developer/answer/11926878
- https://support.google.com/googleplay/android-developer/answer/14151465
- https://support.google.com/googleplay/android-developer/answer/10787469
- https://support.google.com/googleplay/android-developer/answer/9859455
- https://developer.android.com/studio/publish/app-signing

## TOVEX-Website und Rechtliches (Entwurfsstand)
- App: Einstellungen → Rechtliches enthält Impressum, Datenschutzerklärung, Nutzungshinweise und E-Mail-Support. Alle Dokumente sind offline lesbar. Keine automatische E-Mail oder Website-Übertragung.
- Website-Entwurf: `docs/index.html`, Impressum und die getrennten App-/Website-Datenschutzhinweise; keine extern eingebetteten Dienste.
- Vor öffentlicher Freigabe: Betreibername, rechtlich geeignete ladungsfähige Anschrift und weitere erforderliche Angaben bestätigen; ggf. Projektfreigabe des Impressum-Dienstes einholen. Die Play-Verifizierung ist hiervon unabhängig.
- Nur zur Veröffentlichung bestimmte Daten in `legal/operator.json` eintragen. Texte unter `legal/templates/` fachlich/rechtlich prüfen und vervollständigen. Dann `python scripts/generate_legal.py` ausführen. Die Freigabeprüfung `python scripts/generate_legal.py --check --public-ready` muss vor dem Veröffentlichen erfolgreich sein; sie ersetzt keine Rechtsprüfung.
- GitHub Pages ist für diesen Entwurf nicht eingerichtet oder aktiviert worden. Nach Freigabe kann `docs/` als Pages-Quelle verwendet werden. Die Play-Konsole muss auf die tatsächliche öffentlich erreichbare Datenschutzerklärung der veröffentlichten Variante verweisen.
- Bis dahin nur interne Entwicklung und Test des Entwurfs; kein öffentlicher Rollout oder Live-Kauf/Live-Werbung.
