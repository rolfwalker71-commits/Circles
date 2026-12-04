# Circle

Standort-App für die Familie (Android, später Galaxy Watch) mit eigenem Server. Siehe KONZEPT.md.

- `server/`: Node 22, TypeScript, Fastify 5, PostgreSQL 17. `npm test` braucht eine leere Datenbank.
- Migrationen in `server/src/db.ts`: nur anhängen.
- Port 5454, hinter Nginx Proxy Manager (`circles.rolfwalker.ch`).
- Repo: `rolfwalker71-commits/Circles` (privat), alles auf `main`. Ein Push mit Änderungen unter `server/`
  baut das Image `ghcr.io/rolfwalker71-commits/circles`; pushen nur nach Rückfrage.
- Installation auf dem Host macht Rolf selbst (docker-compose.yml, .env).
