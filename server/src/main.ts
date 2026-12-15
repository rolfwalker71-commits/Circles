import { buildApp } from "./app.js";
import { loadConfig } from "./config.js";
import { deleteExpired, migrate, pool } from "./db.js";
import { firebasePusher } from "./push.js";
import { routingAvailable } from "./tomtom.js";
import { refreshTrips } from "./trips.js";

const config = loadConfig();
await migrate(config.circleName);
await deleteExpired(config.retentionDays);
setInterval(() => {
  deleteExpired(config.retentionDays).catch((error) => console.error("Aufräumen fehlgeschlagen:", error.message));
}, 3_600_000).unref();

const pusher = firebasePusher(process.env.FIREBASE_KEY_FILE || "/secrets/firebase.json");
console.log(pusher ? "Push über Firebase ist eingerichtet" : "Kein Firebase-Schlüssel: Meldungen ohne Push");
console.log(routingAvailable() ? "Routen über TomTom sind eingerichtet" : "Kein TomTom-Schlüssel: Unterwegs nur mit Minuten von Hand");
const app = await buildApp(config, pusher);
// One run at a time: a slow TomTom must not pile them up.
let following = false;
setInterval(() => {
  if (following) return;
  following = true;
  refreshTrips()
    .catch((error) => console.error("Fahrten nicht aktualisiert:", error.message))
    .finally(() => (following = false));
}, 30_000).unref();
await app.listen({ port: config.port, host: "0.0.0.0" });
console.log(`Circle-Server läuft auf Port ${config.port}`);

for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.once(signal, async () => {
    for (const client of app.websocketServer.clients) client.terminate();
    await app.close();
    await pool.end();
    process.exit(0);
  });
}
