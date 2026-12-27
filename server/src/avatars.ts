import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { broadcast, disconnect } from "./live.js";

const MAX_BYTES = 200 * 1024;

/** Own photos as avatars, and removing members from the circle. */
export async function avatarRoutes(app: FastifyInstance) {
  // The app sends the photo already scaled and compressed; the body is the raw JPEG.
  app.addContentTypeParser("image/jpeg", { parseAs: "buffer", bodyLimit: MAX_BYTES }, (_request, body, done) => done(null, body));

  app.put<{ Body: Buffer }>(
    "/api/me/avatar-image",
    { preHandler: requireDevice, config: { rateLimit: { max: 10, timeWindow: "1 minute" } }, bodyLimit: MAX_BYTES },
    async (request, reply) => {
      const image = request.body;
      if (!Buffer.isBuffer(image) || image.length < 100 || image[0] !== 0xff || image[1] !== 0xd8 || image[2] !== 0xff) {
        return reply.code(400).send({ error: "Nur JPEG-Bilder bis 200 KB" });
      }
      const { memberId, circleId } = request.session;
      const client = await pool.connect();
      try {
        await client.query("BEGIN");
        await client.query(
          "INSERT INTO member_avatar (member_id, image) VALUES ($1, $2) ON CONFLICT (member_id) DO UPDATE SET image = $2",
          [memberId, image],
        );
        // "c" plus a changing number tells the apps that the photo is new; they cache by this value.
        await client.query("UPDATE member SET avatar = 'c' || (extract(epoch FROM clock_timestamp()) * 1000)::bigint WHERE id = $1", [memberId]);
        await client.query("COMMIT");
      } catch (error) {
        await client.query("ROLLBACK");
        throw error;
      } finally {
        client.release();
      }
      broadcast(circleId, { type: "members" });
      return reply.code(204).send();
    },
  );

  app.get<{ Params: { id: number } }>(
    "/api/members/:id/avatar",
    { preHandler: requireDevice, schema: { params: { type: "object", properties: { id: { type: "integer" } } } } },
    async (request, reply) => {
      const { rows } = await pool.query(
        "SELECT a.image FROM member_avatar a JOIN member m ON m.id = a.member_id WHERE a.member_id = $1 AND m.circle_id = $2",
        [request.params.id, request.session.circleId],
      );
      if (!rows[0]) return reply.code(404).send({ error: "Kein Bild" });
      // The address stays the same for a changed photo, but the apps ask again as the avatar value changes.
      return reply.type("image/jpeg").header("Cache-Control", "private, max-age=3600").send(rows[0].image);
    },
  );

  // An administrator removes a person: devices, positions and history are deleted, tracking ends at once.
  app.delete<{ Params: { id: number } }>(
    "/api/members/:id",
    { preHandler: requireDevice, schema: { params: { type: "object", properties: { id: { type: "integer" } } } } },
    async (request, reply) => {
      const { role, circleId, memberId } = request.session;
      if (role !== "admin") return reply.code(403).send({ error: "Nur für Verwalter" });
      if (request.params.id === memberId) return reply.code(400).send({ error: "Dich selbst kannst du über «Abmelden» entfernen" });
      const { rows } = await pool.query("DELETE FROM member WHERE id = $1 AND circle_id = $2 RETURNING id", [request.params.id, circleId]);
      if (!rows[0]) return reply.code(404).send({ error: "Mitglied nicht gefunden" });
      disconnect((session) => session.memberId === request.params.id);
      broadcast(circleId, { type: "members" });
      return reply.code(204).send();
    },
  );
}
