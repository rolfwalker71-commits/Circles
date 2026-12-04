import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { resetPresence } from "./geofence.js";
import { broadcast } from "./live.js";

interface Place {
  name: string;
  icon: string;
  lat: number;
  lon: number;
  radius?: number;
}

export const placeIcons = ["home", "work", "school", "sport", "shop", "family", "star"];

const body = {
  type: "object",
  required: ["name", "icon", "lat", "lon"],
  properties: {
    name: { type: "string", minLength: 1, maxLength: 40, pattern: "\\S" },
    icon: { type: "string", enum: placeIcons },
    lat: { type: "number", minimum: -90, maximum: 90 },
    lon: { type: "number", minimum: -180, maximum: 180 },
    radius: { type: "integer", minimum: 50, maximum: 2000 },
  },
} as const;
const params = { type: "object", properties: { id: { type: "integer" } } } as const;

export async function listPlaces(circleId: number) {
  const { rows } = await pool.query(
    "SELECT id, name, icon, lat, lon, radius FROM place WHERE circle_id = $1 ORDER BY lower(name), id",
    [circleId],
  );
  return rows;
}

/** What this member wants to be told about: who arrives at or leaves which place. */
export async function listSubscriptions(memberId: number) {
  const { rows } = await pool.query(
    `SELECT place_id AS "placeId", watched_id AS "memberId", arrival, departure FROM subscription
     WHERE member_id = $1 ORDER BY place_id, watched_id`,
    [memberId],
  );
  return rows;
}

/** Favourite places are shared: every member of the circle may add, change and delete them. */
export async function placeRoutes(app: FastifyInstance) {
  const changed = (circleId: number) => broadcast(circleId, { type: "places" });
  const values = (p: Place) => [p.name.trim(), p.icon, p.lat, p.lon, p.radius ?? 150];

  app.post<{ Body: Place }>("/api/places", { preHandler: requireDevice, schema: { body } }, async (request, reply) => {
    const { circleId, memberId } = request.session;
    const count = await pool.query("SELECT count(*)::int AS n FROM place WHERE circle_id = $1", [circleId]);
    if (count.rows[0].n >= 100) return reply.code(409).send({ error: "Höchstens 100 Favoriten" });
    const { rows } = await pool.query(
      `INSERT INTO place (circle_id, created_by, name, icon, lat, lon, radius)
       VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id, name, icon, lat, lon, radius`,
      [circleId, memberId, ...values(request.body)],
    );
    await resetPresence(circleId, rows[0].id);
    changed(circleId);
    return reply.code(201).send(rows[0]);
  });

  app.put<{ Body: Place; Params: { id: number } }>(
    "/api/places/:id",
    { preHandler: requireDevice, schema: { body, params } },
    async (request, reply) => {
      const { circleId } = request.session;
      const { rows } = await pool.query(
        `UPDATE place SET name = $3, icon = $4, lat = $5, lon = $6, radius = $7
         WHERE id = $1 AND circle_id = $2 RETURNING id, name, icon, lat, lon, radius`,
        [request.params.id, circleId, ...values(request.body)],
      );
      if (!rows[0]) return reply.code(404).send({ error: "Favorit nicht gefunden" });
      await resetPresence(circleId, rows[0].id);
      changed(circleId);
      return rows[0];
    },
  );

  app.delete<{ Params: { id: number } }>(
    "/api/places/:id",
    { preHandler: requireDevice, schema: { params } },
    async (request, reply) => {
      const { circleId } = request.session;
      const { rowCount } = await pool.query("DELETE FROM place WHERE id = $1 AND circle_id = $2", [
        request.params.id,
        circleId,
      ]);
      if (!rowCount) return reply.code(404).send({ error: "Favorit nicht gefunden" });
      changed(circleId);
      return reply.code(204).send();
    },
  );

  app.put<{ Params: { id: number }; Body: { watch: { memberId: number; arrival: boolean; departure: boolean }[] } }>(
    "/api/places/:id/subscriptions",
    {
      preHandler: requireDevice,
      schema: {
        params,
        body: {
          type: "object",
          required: ["watch"],
          properties: {
            watch: {
              type: "array",
              maxItems: 50,
              items: {
                type: "object",
                required: ["memberId", "arrival", "departure"],
                properties: { memberId: { type: "integer" }, arrival: { type: "boolean" }, departure: { type: "boolean" } },
              },
            },
          },
        },
      },
    },
    async (request, reply) => {
      const { circleId, memberId } = request.session;
      const place = await pool.query("SELECT 1 FROM place WHERE id = $1 AND circle_id = $2", [request.params.id, circleId]);
      if (!place.rowCount) return reply.code(404).send({ error: "Favorit nicht gefunden" });
      const client = await pool.connect();
      try {
        await client.query("BEGIN");
        await client.query("DELETE FROM subscription WHERE member_id = $1 AND place_id = $2", [memberId, request.params.id]);
        // Only members of the own circle, never oneself.
        await client.query(
          `INSERT INTO subscription (member_id, place_id, watched_id, arrival, departure)
           SELECT $1, $2, m.id, w.arrival, w.departure
           FROM json_to_recordset($3::json) AS w("memberId" int, arrival boolean, departure boolean)
           JOIN member m ON m.id = w."memberId" AND m.circle_id = $4 AND m.id <> $1
           WHERE w.arrival OR w.departure
           ON CONFLICT DO NOTHING`,
          [memberId, request.params.id, JSON.stringify(request.body.watch), circleId],
        );
        await client.query("COMMIT");
      } catch (error) {
        await client.query("ROLLBACK");
        throw error;
      } finally {
        client.release();
      }
      return reply.code(204).send();
    },
  );
}
