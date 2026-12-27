import rateLimit from "@fastify/rate-limit";
import websocket from "@fastify/websocket";
import Fastify from "fastify";
import type { Config } from "./config.js";
import { pool } from "./db.js";
import { avatarRoutes } from "./avatars.js";
import { eventRoutes, setPusher } from "./events.js";
import { historyRoutes } from "./history.js";
import type { Pusher } from "./push.js";
import { tripRoutes } from "./trips.js";
import { placeRoutes } from "./places.js";
import { adminRoutes } from "./routes/admin.js";
import { apiRoutes } from "./routes/api.js";

export async function buildApp(config: Config, pusher?: Pusher) {
  setPusher(pusher);
  // Genau ein vorgelagerter Proxy: dessen X-Forwarded-For zählt.
  const app = Fastify({ trustProxy: (_address: string, hop: number) => hop === 0, logger: { level: process.env.LOG_LEVEL || "warn" }, bodyLimit: 256 * 1024 });

  app.addHook("onSend", async (_request, reply) => {
    reply.header("X-Content-Type-Options", "nosniff");
    reply.header("X-Frame-Options", "DENY");
    reply.header("Referrer-Policy", "no-referrer");
    // Map tiles set their own, so that phones keep them.
    if (!reply.getHeader("Cache-Control")) reply.header("Cache-Control", "no-store");
    reply.header("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'");
  });

  await app.register(rateLimit, { max: 600, timeWindow: "1 minute" });
  await app.register(websocket, { options: { maxPayload: 1024 } });

  app.get("/api/health", async (_request, reply) => {
    try {
      await pool.query("SELECT 1");
      return { status: "ok", version: process.env.APP_VERSION || "dev" };
    } catch {
      return reply.code(503).send({ status: "Datenbank nicht erreichbar" });
    }
  });

  app.get("/", async (_request, reply) => reply.redirect("/admin"));

  await app.register(apiRoutes(config));
  await app.register(adminRoutes(config));
  await app.register(placeRoutes);
  await app.register(eventRoutes);
  await app.register(historyRoutes);
  await app.register(tripRoutes);
  await app.register(avatarRoutes);
  return app;
}
