# Circle

Standort-App für die Familie mit eigenem Server. Konzept: [KONZEPT.md](KONZEPT.md)

Stand: Etappen 1 und 2 (Karte, Profilbilder, Favoriten, Meldungen, SOS, Check-in, Pause).

## Android-App

Ordner `android/`, ab Android 10. Beitritt per QR-Code, Ortung im Hintergrund, Live-Karte mit vier Kartenstilen
(OpenFreeMap und swisstopo), Akkustand, Einrichtungshilfe, Onboarding, wählbare Profilbilder und gemeinsame Favoriten
(Zuhause, Arbeit usw.). Die Adresssuche bei den Favoriten läuft über den Geocoder des Handys (Google).

```bash
cd android && ./gradlew assembleDebug testDebugUnitTest   # Java 21, Android-SDK
```

## Installation

1. `docker-compose.yml` und `.env.example` auf den Docker-Host kopieren.
2. `.env.example` nach `.env` kopieren, `POSTGRES_PASSWORD` und `ADMIN_PASSWORD` setzen.
3. Falls das Image privat ist, einmalig an GHCR anmelden (GitHub-Token mit `read:packages`):
   `docker login ghcr.io -u <GitHub-Benutzer>`
4. `docker compose pull && docker compose up -d`
5. Prüfen: `http://<Docker-Host>:5454/api/health`

Aktualisieren: `docker compose pull && docker compose up -d`

## Reverse Proxy (Nginx Proxy Manager)

Domain `circles.rolfwalker.ch`, Schema `http`, Ziel IP des Docker-Hosts, Port `5454`,
«Websockets Support» ein, Let's-Encrypt-Zertifikat, «Force SSL» ein.

Port 5454 nicht direkt ins Internet weiterleiten: Der Server erwartet genau einen Proxy davor.

## Einstellungen (`.env`)

| Variable | Vorgabe | Bedeutung |
|---|---|---|
| `POSTGRES_PASSWORD` | Pflicht | Datenbankpasswort (wird beim ersten Start festgelegt) |
| `ADMIN_PASSWORD` | Pflicht | Verwaltungsseite, mindestens 12 Zeichen |
| `PUBLIC_URL` | `https://circles.rolfwalker.ch` | Adresse, die in den Einladungen steht |
| `PORT` | `5454` | Port auf dem Docker-Host |
| `CIRCLE_NAME` | `Familie` | Name des Kreises (nur beim ersten Start) |
| `RETENTION_DAYS` | `30` | Aufbewahrung der Positionen in Tagen |
| `TOMTOM_API_KEY` | leer | Schlüssel für Routen und berechnete Ankunftszeiten |
| `INVITE_HOURS` | `24` | Gültigkeit einer Einladung in Stunden |
| `TAG` | `latest` | Image-Version |

## Meldungen und Push (Firebase)

Ankunft und Abfahrt bei Favoriten (pro Person wählbar), SOS, «Angekommen», «Unterwegs» (siehe unten), Verspätung, Akkuwarnung bei 15 % und Pause.
Ohne Firebase funktionieren die Meldungen auch, kommen aber verzögert an (beim nächsten Senden der Position,
spätestens etwa nach 15 min). Für sofortige Meldungen:

1. In der Firebase-Konsole eine Android-App mit dem Paket `ch.rolfwalker.circle` anlegen,
   `google-services.json` herunterladen und unter `android/app/` ablegen, dann die App neu bauen.
2. Im selben Projekt unter *Projekteinstellungen → Dienstkonten* einen privaten Schlüssel erzeugen.
3. Auf dem Docker-Host neben der `docker-compose.yml` als `secrets/firebase.json` ablegen
   (`chmod 755 secrets && chmod 644 secrets/firebase.json`), dann `docker compose up -d --force-recreate server`.
4. Im Log steht «Push über Firebase ist eingerichtet».

In der `.env` ist dafür nichts einzutragen. Die Push-Nachricht enthält weder Namen noch Positionen.

Die App holt die Meldung beim eigenen Server, zeigt sie sofort und ergänzt kurz danach einen Kartenausschnitt
mit dem Bild der Person. Antippen öffnet Circle an dieser Stelle, «In Karten öffnen» die Karten-App. Beim
«Angekommen» während einer Pause wird kein Ort mitgeschickt, bei SOS immer.

### Meldungen ein- und ausschalten

Unter **Einstellungen → Meldungen** schaltet jede Person auf ihrem Handy Ankunft, Abfahrt, «Unterwegs», «Angekommen» und
«Akku fast leer» ein oder aus. SOS bleibt immer an. «Ton und Anzeige in Android» öffnet die Android-Einstellungen,
dort lässt sich jede Art einzeln stumm schalten oder anders vertonen.

## Unterwegs mit Route (TomTom)

Mit einem TomTom-Schlüssel sucht man bei «Unterwegs» ein Ziel (oder tippt einen Favoriten an), sieht Distanz, Fahrzeit,
Ankunft und Stau für Auto, Velo oder zu Fuss, wählt die Empfänger und startet mit «Los». Die Route erscheint bei
den Empfängern auf der Karte. Der Server rechnet die Ankunft alle 3 Minuten neu (nach Verlassen der Route früher) und
meldet eine Verschiebung ab 5, 10, 15 oder 30 Minuten. Die Fahrt endet am Ziel, mit «Angekommen» oder von Hand.
Ohne Schlüssel gibt man die Minuten selbst ein. Öffentlichen Verkehr deckt die Berechnung nicht ab.

Einrichten:

1. Auf developer.tomtom.com einen API-Schlüssel erzeugen (Search und Routing).
2. In der `.env` neben `docker-compose.yml` eintragen: `TOMTOM_API_KEY=dein-schluessel`
3. In der `docker-compose.yml` unter `server` → `environment` steht (in der aktuellen Fassung schon):
   `TOMTOM_API_KEY: ${TOMTOM_API_KEY:-}`
4. `docker compose pull && docker compose up -d`. Im Log steht dann «Routen über TomTom sind eingerichtet».

Mit Schlüssel gibt es zusätzlich den Kartenstil **TomTom** (hell und dunkel); er läuft über den eigenen Server und wird
bei laufender Route automatisch verwendet.

Der Schlüssel bleibt auf dem Server. TomTom erhält Start, Ziel und während der Fahrt die aktuelle Position, ohne Namen.
Positionen an TomTom gehen nur bei laufender Route.

## App-Update

Unter **Einstellungen → App-Update** sucht «Nach Updates suchen» das neuste Release auf GitHub, lädt die APK und
übergibt sie Android zum Installieren. Beim ersten Mal muss man Circle das Installieren erlauben; Google Play
Protect kann zusätzlich eine Prüfung vorschlagen. Android installiert nur APKs mit derselben Signatur, die
Anmeldung bleibt erhalten. GitHub sieht dabei die IP-Adresse des Handys; geprüft wird nur auf Knopfdruck.
Die Uhren-App wird so nicht aktualisiert.

## Verlauf, Ortung auf Abruf, Aktualität

Unten auf der Karte steht eine Reihe mit allen Personen, dahinter **Orte** (Favoriten) und für Verwalter
**Einladen**. Antippen oder die Karte darunter wischen wechselt die Person, die Landkarte fährt mit. Zur Person
stehen Ort, Strasse, Aktualität («Live» jünger als 2 min, «Verzögert» bis 30 min, sonst «Veraltet»), Genauigkeit,
Akku, «Dort seit», Entfernung, Tempo, Abstand zum nächsten Favoriten und heute zurückgelegter Weg.

**Verlauf** zeigt pro Tag Wege und Aufenthalte (so lange wie `RETENTION_DAYS`), **Orten** weckt das andere Handy für
eine frische Position (braucht Push, nicht während einer Pause). Verlauf, «Dort seit» und «Heute unterwegs»
brauchen einen aktuellen Server (`docker compose pull && docker compose up -d`).

Im dunklen Design verwenden «Farbig» und «Dezent» einen eigenen, helleren Nachtstil
(`android/app/src/main/assets/map_dark.json`, Daten von OpenFreeMap).

## Widgets

Sechs Widgets für den Startbildschirm, alle in den Farben von Material You: **Mitglieder** (je Person eine Zeile mit
Bild, Ort oder Tempo, Strasse, Akku und, falls unterwegs, «→ Ziel · Uhrzeit»), **Person** (eine ausgewählte Person,
quadratisch oder breit, mit Chip «Unterwegs»), **Person breit** (4 × 1 oder 4 × 2: Bild, Ort, Strasse, Fahrt,
Aktualität, Distanz und Akku), **Person gross** (4 × 2 in grosser Schrift), **Mini-Karte** (alle auf einem Kartenausschnitt) und **Schnellknöpfe**
(Angekommen, Unterwegs, Pause, SOS; «Unterwegs» öffnet denselben Dialog wie die App, bei laufender Fahrt steht «Bis
HH:mm» auf dem Knopf). Zeiten stehen als Uhrzeit da, weil ein Widget nur ab und zu neu gezeichnet wird.
Sie werden bei Meldungen per Push, während der eigenen Bewegung höchstens einmal pro Minute, sonst etwa alle
15 min und mit dem Knopf «Aktualisieren» erneuert.

Strasse und Ort ermittelt das Handy mit dem Adressdienst von Android (Google); dabei gehen die angezeigten
Koordinaten an diesen Dienst. Die Kartenbilder lädt es beim gewählten Kartenanbieter.

## Galaxy Watch (noch auf keiner Uhr erprobt)

`circle-uhr-<Version>.apk` aus dem Release: Mitglieder mit Ort, Entfernung und Alter, «Angekommen», SOS mit
5 s Abbruchfrist, Kachel und Komplikation. Die Uhr spricht nur mit dem gekoppelten Handy, dort muss Circle
(gleiche Version) installiert und angemeldet sein.

Installation ohne Play Store:

1. Uhr: *Einstellungen → Info zur Uhr → Softwareinformationen*, 7-mal auf *Softwareversion* tippen.
2. Uhr: *Entwickleroptionen → ADB-Debugging* und *Debugging über WLAN* ein, *Neues Gerät koppeln*.
3. Rechner im selben WLAN: `adb pair <IP>:<Kopplungsport>` (Code von der Uhr), dann `adb connect <IP>:<Port>`
   und `adb -s <IP>:<Port> install circle-uhr-<Version>.apk`.

## Verwaltung

`https://circles.rolfwalker.ch/admin`, Benutzer `admin`, Passwort aus `ADMIN_PASSWORD`.
Dort Personen einladen (QR-Code), weitere Geräte hinzufügen, Geräte sperren.

Die Mitgliederliste zeigt das in der App gewählte Profilbild. Beim Einladen steht der Name über dem QR-Code
und im Bild selbst, damit mehrere kopierte oder gespeicherte Codes unterscheidbar bleiben.

## Backup

Der Dienst `backup` legt täglich einen Abzug im Volume `circle-backups` ab (14 Tage).
Das Volume liegt auf demselben Host; für den Ernstfall zusätzlich anderswo sichern.

Wiederherstellen (überschreibt die Datenbank), Datum im Dateinamen anpassen:

```bash
docker compose stop server
docker compose exec backup pg_restore --clean --if-exists -d circle /backups/circle-JJJJ-MM-TT.dump
docker compose start server
```

## API

| Methode und Pfad | Anmeldung | Zweck |
|---|---|---|
| `GET /api/health` | keine | Zustand |
| `POST /api/join` | Einladungscode | `{code, model}` → `{token, memberId, role}` |
| `GET /api/circle` | `Bearer` | Mitglieder mit letzter Position, Favoriten |
| `GET /api/events?after=` | `Bearer` | Meldungen an mich (letzte 24 h) |
| `POST /api/events` | `Bearer` | `{kind, position?: {lat, lon, accuracy}}`: `sos` oder `checkin` |
| `GET /api/members/:id/history?from=&to=` | `Bearer` | Aufenthalte und Wege, höchstens ein Tag |
| `POST /api/members/:id/locate` | `Bearer` | Handy für eine frische Position wecken |
| `PUT /api/me/pause` | `Bearer` | `{minutes}` (0 beendet, höchstens 1440) |
| `PUT /api/me/push` | `Bearer` | `{token}` für Firebase |
| `PUT /api/places/:id/subscriptions` | `Bearer` | `{watch: [{memberId, arrival, departure}]}` |
| `PUT /api/me` | `Bearer` | `{avatar}`: `f1`–`f9`, `m1`–`m9` oder `null` (ersetzt ein eigenes Foto) |
| `PUT /api/me/avatar-image` | `Bearer` | Eigenes Foto: roher JPEG-Body (`image/jpeg`, höchstens 200 KB, die App skaliert auf 256 × 256) |
| `GET /api/members/:id/avatar` | `Bearer` | Foto eines Mitglieds (Wert `c<Zahl>` in `avatar`) |
| `DELETE /api/members/:id` | `Bearer`, nur Verwalter | Entfernt ein Mitglied samt Geräten und Verlauf; nicht sich selbst |
| `POST /api/places` | `Bearer` | `{name, icon, lat, lon, radius?}` (Radius 50–2000 m) |
| `PUT`, `DELETE /api/places/:id` | `Bearer` | Favorit ändern oder löschen |
| `POST /api/positions` | `Bearer` | `{positions: [{time, lat, lon, accuracy, speed?, battery?, charging?}]}` |
| `POST /api/invites` | `Bearer`, Verwalter | `{name, role?}` oder `{memberId}` |
| `GET /api/ws` (WebSocket) | `Bearer` | Meldungen `position`, `members`, `places` und `events` |

## Entwicklung

`npm install && npm test` im Ordner `server/`; braucht eine leere PostgreSQL-Datenbank
(`PGHOST`, `PGUSER`, `PGDATABASE`).
