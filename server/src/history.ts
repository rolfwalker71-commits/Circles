import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { distance } from "./geofence.js";

export interface Point {
  time: Date;
  lat: number;
  lon: number;
  accuracy: number;
}

export type Segment =
  | { type: "stay"; from: Date; to: Date; lat: number; lon: number }
  | { type: "trip"; from: Date; to: Date; metres: number; points: [number, number][] };

const STAY_RADIUS = 100;
const STAY_MINUTES = 10;
const minutes = (a: Date, b: Date) => (b.getTime() - a.getTime()) / 60_000;

/** At most [limit] points, always keeping the first and the last. */
function thin(points: Point[], limit = 400): [number, number][] {
  const step = Math.max(1, Math.ceil(points.length / limit));
  return points.filter((_, i) => i % step === 0 || i === points.length - 1).map((p) => [p.lat, p.lon]);
}

/**
 * Turns the positions of one person, oldest first, into stays (at least 10 min within 100 m) and the
 * trips between them. A phone lying still reports rarely, so a long silence followed by a nearby
 * position counts as part of the stay.
 */
export function segments(all: Point[]): Segment[] {
  const points = all.filter((p) => p.accuracy <= 200);
  const result: Segment[] = [];
  let path: Point[] = [];

  const endTrip = (next?: Point) => {
    const full = next ? [...path, next] : path;
    path = [];
    if (full.length < 2) return;
    let metres = 0;
    for (let i = 1; i < full.length; i++) metres += distance(full[i - 1], full[i]);
    // Shorter than this is the position jumping around, not a way.
    if (metres < 200) return;
    result.push({ type: "trip", from: full[0].time, to: full[full.length - 1].time, metres: Math.round(metres), points: thin(full) });
  };

  let i = 0;
  while (i < points.length) {
    const anchor = points[i];
    let end = i;
    while (end + 1 < points.length && distance(anchor, points[end + 1]) <= STAY_RADIUS) end++;
    let until = points[end].time;
    const next = points[end + 1];
    if (next && minutes(until, next.time) >= 20 && distance(anchor, next) <= 500) until = next.time;

    if (minutes(anchor.time, until) >= STAY_MINUTES) {
      endTrip(anchor);
      const cluster = points.slice(i, end + 1);
      result.push({
        type: "stay",
        from: anchor.time,
        to: until,
        lat: cluster.reduce((sum, p) => sum + p.lat, 0) / cluster.length,
        lon: cluster.reduce((sum, p) => sum + p.lon, 0) / cluster.length,
      });
      path = [points[end]];
      i = end + 1;
    } else {
      // Half an hour without a position: do not draw a straight line across the gap.
      const last = path[path.length - 1];
      if (last && minutes(last.time, anchor.time) > 30) endTrip();
      path.push(anchor);
      i++;
    }
  }
  endTrip();
  return result;
}

export async function historyRoutes(app: FastifyInstance) {
  // Everybody in the circle may look at everybody's history, like on the live map.
  app.get<{ Params: { id: number }; Querystring: { from: string; to: string } }>(
    "/api/members/:id/history",
    {
      preHandler: requireDevice,
      schema: {
        params: { type: "object", properties: { id: { type: "integer" } } },
        querystring: {
          type: "object",
          required: ["from", "to"],
          properties: { from: { type: "string", maxLength: 40 }, to: { type: "string", maxLength: 40 } },
        },
      },
    },
    async (request, reply) => {
      const from = Date.parse(request.query.from);
      const to = Date.parse(request.query.to);
      // One day, with room for the longer day when the clocks change.
      if (!(from < to) || to - from > 26 * 3_600_000) return reply.code(400).send({ error: "Ungültiger Zeitraum" });
      const { circleId } = request.session;
      const member = await pool.query("SELECT 1 FROM member WHERE id = $1 AND circle_id = $2", [request.params.id, circleId]);
      if (!member.rowCount) return reply.code(404).send({ error: "Mitglied nicht gefunden" });
      const { rows } = await pool.query<Point>(
        `SELECT p.recorded_at AS time, p.lat, p.lon, p.accuracy FROM position p JOIN device d ON d.id = p.device_id
         WHERE d.member_id = $1 AND p.recorded_at >= $2 AND p.recorded_at < $3 ORDER BY p.recorded_at`,
        [request.params.id, new Date(from), new Date(to)],
      );
      const places = (await pool.query("SELECT name, lat, lon, radius FROM place WHERE circle_id = $1 ORDER BY radius", [circleId])).rows;
      return {
        segments: segments(rows).map((s) =>
          s.type === "stay" ? { ...s, placeName: places.find((p) => distance(s, p) <= p.radius)?.name } : s,
        ),
      };
    },
  );
}
