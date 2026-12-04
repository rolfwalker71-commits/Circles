# Circle

Standort-App für die Familie (Android, später Galaxy Watch) mit eigenem Server. Siehe KONZEPT.md.

- `server/`: Node 22, TypeScript, Fastify 5, PostgreSQL 17. `npm test` braucht eine leere Datenbank.
- Migrationen in `server/src/db.ts`: nur anhängen.
- Port 5454, hinter Nginx Proxy Manager (`circles.rolfwalker.ch`).
- Repo: `rolfwalker71-commits/Circles` (öffentlich), alles auf `main`. Ein Push mit Änderungen unter `server/`
  baut das Image `ghcr.io/rolfwalker71-commits/circles`; pushen nur nach Rückfrage.
- `android/wear/`: Galaxy-Watch-App (gleiches Paket, Version aus `app/build.gradle.kts`), gemeinsamer Code in
  `android/shared/`. Noch auf keiner Uhr und in keinem Wear-Emulator erprobt.
- `android/`: Kotlin, Compose, minSdk 29, Paket `ch.rolfwalker.circle`. `./gradlew assembleDebug testDebugUnitTest`
  mit `JAVA_HOME` auf Java 21. Code-Kommentare und Commit-Messages Englisch.
- Emulator-Test: Debug-Build darf `http://10.0.2.2` verwenden; vorhandenes AVD mit `-read-only` starten.
- Release: `sh android/scripts/build-apk.sh <versionCode>` → `apk/`. Schlüssel `android/circle-release.jks` und
  `keystore.properties` nur lokal (nie committen, Rolf sichert sie).
- **Jeder Push auf GitHub bekommt ein Release mit APK und `icon.png`** (Vorgabe Rolf): nach dem Push
  `sh android/scripts/release.sh`. Vorher `versionCode` erhöhen und committen. `icon.png` erzeugt
  `scripts/make-icon.swift` (bei Icon-Änderungen mit dem Vektor-Icon nachziehen), sie liegt nicht im Repo.
- Die App aktualisiert sich aus dem **neusten** GitHub-Release: Asset-Name `circle-<Version>-<Code>.apk` beibehalten
  und kein anderes Release als «latest» veröffentlichen.
- Vor jedem Release die **verkleinerte** Release-APK im Emulator prüfen, inklusive «QR-Code scannen»
  und dem Knopf «Aktualisieren» im Mitglieder-Widget, Kartenbild in der Meldung und Verlauf
  (R8 kann Bibliotheken zerlegen, die im Debug-Build laufen; Regeln in `android/app/proguard-rules.pro`).
- Push: `android/app/google-services.json` (App `ch.rolfwalker.circle`) und auf dem Server `secrets/firebase.json`,
  beide nie committen. Ohne sie läuft alles, Meldungen kommen verzögert.
- Installation auf dem Host macht Rolf selbst (docker-compose.yml, .env).
