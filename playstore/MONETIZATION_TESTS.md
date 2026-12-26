# MotoLean 1.3.0 – Monetarisierung (Vorbereitung, keine Produktionsfreigabe)

## Drei voneinander getrennte Builds

| Build | Pro | Werbung | Zugang |
| --- | --- | --- | --- |
| Debug APK | Lokale Simulation (4,99 € angezeigt, keine Zahlung), zurücksetzen und wiederherstellen | Lokale Testfläche, explizit aktivieren, keine SDKs/kein Internet | Direktes Testen auf Android |
| Release AAB (Offline-Beta) | Alles im Test freigeschaltet | Keine | Geschlossener Test nach eigener Signierung, keine Gebühren |
| PlayTest AAB | Google Play Billing 8.3, standardmäßig deaktiviert | Nur Googles Test-ID, explizite Aktivierung + erfolgreiche UMP-Prüfung (Ads 25.5.0, kompatibel mit der geplanten Kotlin-2.2-Basis; vor Live-Freigabe Update prüfen) | Technischer SDK-Test, nicht veröffentlichen |

Paketname bleibt de.motolean.pro. VersionCode 8. Die Artefakte sind unsigniert (außer Debug-APK).
**Nicht beide AABs mit gleicher Versionsnummer hochladen**. Für einen späteren Play-SDK-Test nach Upload der Offline-Beta Code erhöhen.
Keine private Adresse, Kontodaten oder Upload-Keystore in GitHub/Chat.

## Vor dem echten Kauf
1. Google Play Konto/Identität/Steuer/Adresse und Händlerangaben abschließen. AdMob Konto, EU-Datenschutzmeldung, Store- und Datenschutzdaten für die Monetarisierung konfigurieren.
2. Kostenlose App erstellen. Einmalkaufprodukt (nicht verbrauchbar) ID `motolean_pro_lifetime`, einzige permanente Kaufoption, geplant 4,99 EUR. Kein Abo/Verleih. Preis wird dynamisch von Play verwendet; der angezeigte Preis in der Debug-Simulation ist kein Angebot.
3. Separater signierter Testbuild nur mit eigenen Lizenztestern und Play-Testzahlungsmethoden. Play-Lizenzschlüssel ist ein öffentlicher Schlüssel (kein Upload-Key). Nur lokal/privat konfigurieren:
   `gradle bundlePlay -PmotoleanEnableBillingTests=true -PmotoleanPlayLicenseKey=PUBLIC_KEY`
   Standard-CI lässt Käufe deaktiviert; das Aktivierungsflag ist nur für Lizenztests, nicht für Produktionsvertrieb gedacht.
4. Über Play installieren. Kauf, Abbruch, ausstehende Zahlung, doppelte Kaufversuche, Bestätigung, erneute Installation, Rückerstattung, Offline-Nutzung und Wiederherstellung testen. Authentische Lizenztestkäufe nutzen. Der Client prüft Produkt, Paket, Zustand und RSA-Signatur, quittiert und fragt anschließend Besitz erneut ab. Er speichert den bestätigten signierten Nachweis lokal, entzieht bei erfolgreicher negativer Besitzabfrage; bei Netzfehler bleibt ein bestätigter Besitz verfügbar.
5. Für echten Verkauf eine sichere serverseitige Google-Play-Developer-API-Kaufprüfung inkl. Rückerstattung/Revocation planen und validieren. Die lokale Nachweisprüfung ist für eine Testintegration, kein robustes DRM. Kein produktiver Verkauf ohne diesen Freigabeentscheid.
6. Testbanner verwendet Googles feste Test-ID, keine echten Werbeumsätze. Ohne erfolgreich konfiguriertes UMP kann eine Testanzeige ausbleiben. Echte IDs werden erst nach Konto- und Datenschutzprüfung eingebunden. Keine Werbe-ID-Berechtigung; SDK-Datenflüsse separat prüfen und öffentlich deklarieren. Keine GPS-Daten an Ads-Aufrufe übergeben.
7. Beim Öffnen des Cockpits oder der Kalibrierung bzw. Start einer Aufzeichnung wird die Testwerbung wieder abgeschaltet. Keine Anzeige oder Kaufaufforderung im Cockpit, in Kalibrierung, während laufender oder pausierter Fahrt, oder wenn die Activity nicht im Vordergrund ist. Testbanner nur in Einstellungen/Touren nach ausdrücklicher Aktivierung im Stand. Die App kann eine Fahrt ohne Aufzeichnung nicht zuverlässig erkennen; keine allgemeine Bewegungserkennung versprechen.

## Free / Pro
Free: Live-Schräglage, GPS, Kalibrierung, Fahrtaufzeichnung, beliebig viele Touren, Streckenkarte, Übersicht/Zeitverlauf sowie Standard-CSV, GPX, JSON und Import. Keine Daten werden bei Statusverlust gelöscht.
Pro: werbefrei, G-Kraft-Diagramm im Cockpit (keine Haftungsreserve), einzelne Kurven, Vergleich, G-Kraft-Streudiagramm, Video-Vorschau/SRT und Overlay-CSV.

## Manuelle Prüfpunkte
- Screenshots 05/06 aus der Debug-APK sind reine Entwicklerdokumentation zum lokalen Test und nicht als Store-Screenshots der Offline-Beta zu verwenden.
- Debug: Einstellungen → Pro testen → simulierten Kauf bestätigen → Status Pro → wiederherstellen → App neu starten → Pro erhalten → Testkauf zurücksetzen.
- Debug: in Free Testwerbung aktivieren (nur lokale Fläche); in Cockpit/Kalibrierung verschwunden; während laufender UND pausierter Demo-Aufzeichnung weder Banner noch Kaufdialog. Stoppen, Testwerbung in Einstellungen deaktivieren.
- Touren: Demos laden; Karte/Übersicht/Export bleiben verfügbar; Kurven/Vergleich/Video in Free klar als Pro gekennzeichnet; nach Testkauf verfügbar. JSON-Backup vorher sichern; keine automatische Löschung.
- Play-SDK: UMP nur nach Aktivierung, ohne gültige Freigabe kein Banner; Opt-out/Privacy-Optionen, Fehler/Offline, Hintergrund, Drehung und Prozessneustart prüfen.
- Vor öffentlicher Freigabe: reale Motorradvalidierung, echte Testkäufe, Daten-/FGS-Formulare, öffentliche Datenschutzerklärung, rechtliche Angaben, korrekte Aufteilung Free/Pro und Play-Richtlinien nochmals prüfen.
