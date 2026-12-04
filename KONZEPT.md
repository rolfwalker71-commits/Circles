# Circle – Konzept

Stand: 04.12.2026 · Entwurf

Eigene Standort-App für die Familie nach dem Vorbild von Life360, mit eigenem Server.

## 1. Rahmen

| Punkt | Festlegung |
|---|---|
| Nutzer | Familie, keine Kinder |
| Handys | Android: Samsung Galaxy, allenfalls Oppo Find X |
| Uhr | Samsung Galaxy Watch (Wear OS, ab Galaxy Watch4) |
| Server | Docker im Homelab, hinter dem vorhandenen Reverse Proxy |
| Adresse | `https://circles.rolfwalker.ch` (noch einzurichten) |
| Port | 5454 |
| Push | Firebase Cloud Messaging |

**Nicht enthalten:** Fahrberichte, Unfallerkennung, Notruf- und Pannendienst, Chat, iOS.

### Noch nicht ausdrücklich bestätigte Annahmen

Bis etwa 10 Personen, Name «Circle», Deutsch (Schweiz), ab Android 10, Google Play Services vorhanden,
ein Kreis in der Oberfläche, Verlauf 30 Tage, APK über GitHub-Release, Repo privat, Material 3 hell und dunkel.

## 2. Funktionen

- **Beitritt:** Der Verwalter erzeugt eine Einladung als QR-Code (einmal gültig, läuft ab). Keine E-Mail, kein Passwort.
- **Rollen:** Verwalter und Mitglied.
- **Live-Karte:** Position, Genauigkeit, Akkustand, Zeit der letzten Meldung, Profilbild oder Initialen.
- **Profilbild:** Auswahl aus gezeichneten Männer- und Frauengesichtern (umgesetzt).
- **Orte (Favoriten, umgesetzt):** Alle dürfen Orte anlegen. Jede Person wählt selbst, welche Ankunfts- und Abfahrtsmeldungen sie erhält.
- **Verlauf:** Wege und Aufenthalte, automatische Löschung nach 30 Tagen (einstellbar).
- **Pause:** Jede Person darf pausieren. Die anderen sehen das.
- **SOS:** Alarm an den Kreis mit 5 s Abbruchfrist. Kein Anruf bei Notrufstellen.
- **Check-in:** «Ich bin gut angekommen».
- **Akkuwarnung:** Meldung an den Kreis bei tiefem Akkustand.
- **Navigation:** Position in der Karten-App öffnen.

### Ankunftszeit (vorgemerkt, noch nicht umsetzen)

Stand 04.12.2026. Nur wenn jemand bewusst sagt, dass er dorthin navigiert.

- **Routingdienst (entschieden):** OpenRouteService. Kostenloser API-Schlüssel, auf dem Server in `.env`
  als `ORS_API_KEY`. Ohne Live-Verkehr; Start und Ziel gehen an den Dienst.
- **Ziel wählen (Vorschlag, noch nicht bestätigt):** Favorit mit «Ich fahre dorthin», oder Ziel aus Google Maps
  an Circle teilen. Die geplante Route und Googles Ankunftszeit lassen sich nach heutigem Wissen nicht übernehmen.
  Das Linkformat zuerst mit einem echten geteilten Link prüfen.
- **Anzeige (Vorschlag):** Der Kreis sieht «Unterwegs nach …, Ankunft ca. hh:mm», laufend aktualisiert,
  Ende bei Ankunft oder Abbruch.
- **Verworfen im Vorschlag:** Navigations-Mitteilung von Google Maps mitlesen (Zugriff auf alle Mitteilungen,
  störanfällig).

**Etappe 2 umgesetzt** (04.12.2026): Meldungen, SOS, Check-in, Akkuwarnung, Pause.

**Etappen 3 und 4 umgesetzt** (04.12.2026): Verlauf, die vier Widgets (mit Strasse und Ort), Tablet-Ansicht,
Kartenbild in der Meldung (statt SMS), Ortung auf Abruf, Anzeige der Aktualität.

**Etappe 5 gebaut, noch nicht auf einer Uhr erprobt** (04.12.2026): App, Kachel und Komplikation im Modul
`android/wear`; die Uhr spricht über das Handy mit dem Server.

## 3. Widgets

| Widget | Inhalt | Etappe |
|---|---|---|
| Mitglieder | Liste mit Ort, Akku, Zeit | 3 |
| Person | eine ausgewählte Person | 3 |
| Schnellknöpfe | SOS, Check-in, Pause | 3 |
| Mini-Karte | alle auf einem Kartenausschnitt | 4 |

Aktualisierung bei Ortswechsel per Push, sonst etwa alle 15 min, zusätzlich Knopf zum Aktualisieren.
Das SOS im Widget hat dieselbe Abbruchfrist wie in der App.

## 4. Galaxy Watch

Eigene Wear-OS-App in Etappe 5:

- Liste der Mitglieder mit Ort, Entfernung und Zeit
- SOS (mit Abbruchfrist) und Check-in
- Kachel und Komplikation fürs Zifferblatt
- Meldungen des Handys erscheinen schon vorher auf der Uhr, sofern die Uhr gekoppelt ist

Vorschlag: Die Uhr spricht über das gekoppelte Handy mit dem Server und ortet nicht selbst.
Eigenständiger Betrieb ohne Handy (WLAN oder LTE) wäre ein späterer Zusatz.

## 5. Architektur

```
Galaxy Watch <──> Android-App ── HTTPS / WebSocket ──> Reverse Proxy ──> circle-server :5454 ──> PostgreSQL
                       ^                                                       |
                       └──────────────── Firebase Cloud Messaging <────────────┘
```

### Server

- Node 22 mit TypeScript, schlanke API (ohne Next.js, da nur eine kleine Verwaltungsseite nötig ist)
- PostgreSQL, nur im internen Docker-Netz (PostGIS nicht nötig: Entfernungen rechnet der Server selbst)
- WebSocket für Live-Positionen, solange die App offen ist
- Orte werden auf dem Server ausgewertet, mit Toleranz gegen springende Positionen
- Verwaltungsseite: Mitglieder, Geräte, Einladungen
- `/api/health`, Migrationen beim Start, tägliches Backup
- Image über GitHub Actions nach GHCR, Betrieb mit `docker compose`

### Android-App

- Kotlin, Jetpack Compose, Widgets mit Glance
- Karte mit MapLibre und OpenStreetMap-Daten
- Fused Location Provider, Bewegungserkennung, Vordergrunddienst
- Lokaler Zwischenspeicher: Positionen werden ohne Netz gesammelt und nachgeliefert
- Oberfläche auch für Tablets

### Ortung (Richtwerte)

| Zustand | Verhalten |
|---|---|
| unterwegs | etwa alle 30 s |
| still | selten, Lebenszeichen in grossen Abständen |
| auf Abruf | sofortige Ortung, angestossen per Push |
| pausiert | keine Ortung |

## 6. Datenmodell (Entwurf)

| Tabelle | Wichtigste Felder |
|---|---|
| `circle` | Name, Aufbewahrungsdauer |
| `member` | Kreis, Name, Rolle, Bild, pausiert bis |
| `device` | Mitglied, Token (nur Hash), FCM-Token, Modell, letzte Meldung |
| `invite` | Kreis, Code (nur Hash), Ablauf, eingelöst |
| `position` | Gerät, Zeit, Punkt, Genauigkeit, Tempo, Akku |
| `place` | Kreis, Name, Mittelpunkt, Radius |
| `subscription` | Mitglied, Ort, beobachtete Person, Ankunft, Abfahrt |
| `event` | Kreis, Art (Ankunft, Abfahrt, SOS, Check-in, Akku), Mitglied, Zeit |

Jede Zeile ist direkt oder über das Mitglied einem Kreis zugeordnet, damit später mehrere Kreise möglich sind.

## 7. Datenschutz und Sicherheit

- Nur HTTPS, ein eigenes Token pro Gerät, einzeln sperrbar
- Push-Nachrichten enthalten keine Positionen und keine Namen, nur den Anstoss zum Abholen
- Verlauf und Ereignisse werden nach Ablauf gelöscht
- Der Server ist aus dem Internet erreichbar: Begrenzung der Anfragen, Verwaltungsseite geschützt
- Der Anbieter der Kartenkacheln sieht, welche Ausschnitte geladen werden
- Firebase-Dienstkonto und Passwörter nur in `.env` oder als Datei auf dem Server, nie im Repo

## 8. Betrieb

Eintrag im Reverse Proxy (Bezeichnungen wie im Nginx Proxy Manager):

| Feld | Wert |
|---|---|
| Domain | `circles.rolfwalker.ch` |
| Schema | `http` |
| Ziel | IP des Docker-Hosts |
| Port | `5454` |
| Websockets Support | ein |
| SSL | Let's-Encrypt-Zertifikat, Force SSL ein |

Zusätzlich braucht es den DNS-Eintrag für `circles.rolfwalker.ch`.

## 9. Etappen

1. **Grundlage:** Server, Einladung per QR, Hintergrundortung, Live-Karte, Akkustand,
   Einrichtungshilfe für die Akku-Einstellungen (Samsung, Oppo).
   Ziel: einige Tage Dauertest auf den echten Geräten, inklusive Akkuverbrauch.
2. **Meldungen:** Orte, Ankunft und Abfahrt, SOS, Check-in, Akkuwarnung, Pause.
3. **Verlauf und Widgets:** Verlauf mit Löschung; Widgets Mitglieder, Person, Schnellknöpfe.
4. **Ausbau:** Mini-Karten-Widget, Tablet-Feinschliff.
5. **Galaxy Watch:** Wear-OS-App, Kachel, Komplikation.

## 10. Offene Punkte

- Welche Handy- und Uhrenmodelle genau, mit welcher Version?
- Prozessorarchitektur des Docker-Hosts (Annahme: `linux/amd64`)
- Kartenkacheln: freier Anbieter oder selbst gehostet?
- App-Updates: Bei privatem Repo können die Handys das Release nicht ohne Anmeldung laden.
  Möglich wäre, die APK über den Circle-Server auszuliefern.
- Eigenes Firebase-Projekt für Circle (Vorschlag) statt Mitbenutzung jenes von Wetter V2
