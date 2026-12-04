import { buildApp } from "./app.js";
import { loadConfig } from "./config.js";
import { deleteExpired, migrate, pool } from "./db.js";
import { firebasePusher } from "./push.js";

const config = loadConfig();
await migrate(config.circleName);
await deleteExpired(config.retentionDays);
setInterval(() => {
  deleteExpired(config.retentionDays).catch((error) => console.error("Aufräumen fehlgeschlagen:", error.message));
}, 3_600_000).unref();

const pusher = firebasePusher(process.env.FIREBASE_KEY_FILE || "/secrets/firebase.json");
console.log(pusher ? "Push über Firebase ist eingerichtet" : "Kein Firebase-Schlüssel: Meldungen ohne Push");
const app = await buildApp(config, pusher);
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
