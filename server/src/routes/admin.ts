import { readFile } from "node:fs/promises";
import type { FastifyInstance } from "fastify";
import { requireAdminPassword } from "../auth.js";
import type { Config } from "../config.js";
import { pool } from "../db.js";
import { createInvite, inviteBody, type InviteRequest } from "../invites.js";
import { broadcast, disconnect } from "../live.js";
import { listMembers } from "../members.js";

const asset = (name: string) => readFile(new URL(`../../public/${name}`, import.meta.url), "utf8");
const idParams = { type: "object", properties: { id: { type: "integer" } } } as const;

export function adminRoutes(config: Config) {
  return async (app: FastifyInstance) => {
    const guard = requireAdminPassword(config.adminPassword);
    // onRequest läuft nach der Anfragebegrenzung, Fehlversuche zählen also mit.
    app.addHook("onRoute", (route) => {
      route.config = { ...route.config, rateLimit: { max: 60, timeWindow: "1 minute" } };
    });
    app.addHook("preHandler", guard);

    // Die Verwaltung verwaltet vorerst den einen Kreis.
    const circleId = async () => (await pool.query("SELECT min(id) AS id FROM circle")).rows[0].id as number;

    app.get("/admin", async (_request, reply) => reply.type("text/html; charset=utf-8").send(await asset("admin.html")));
    app.get("/admin/admin.js", async (_request, reply) =>
      reply.type("text/javascript; charset=utf-8").send(await asset("admin.js")),
    );

    app.get("/api/admin/members", async () => ({ members: await listMembers(await circleId()) }));

    app.post<{ Body: InviteRequest }>("/api/admin/invites", { schema: { body: inviteBody } }, async (request, reply) => {
      const invite = await createInvite(config, await circleId(), request.body);
      return invite ? reply.code(201).send(invite) : reply.code(404).send({ error: "Mitglied nicht gefunden" });
    });

    app.delete<{ Params: { id: number } }>("/api/admin/members/:id", { schema: { params: idParams } }, async (request, reply) => {
      const { rows } = await pool.query("DELETE FROM member WHERE id = $1 RETURNING circle_id", [request.params.id]);
      if (!rows[0]) return reply.code(404).send({ error: "Mitglied nicht gefunden" });
      disconnect((session) => session.memberId === request.params.id);
      broadcast(rows[0].circle_id, { type: "members" });
      return reply.code(204).send();
    });

    app.delete<{ Params: { id: number } }>("/api/admin/devices/:id", { schema: { params: idParams } }, async (request, reply) => {
      const { rowCount } = await pool.query("DELETE FROM device WHERE id = $1", [request.params.id]);
      if (!rowCount) return reply.code(404).send({ error: "Gerät nicht gefunden" });
      disconnect((session) => session.deviceId === request.params.id);
      return reply.code(204).send();
    });
  };
}
