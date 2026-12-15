import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { createEvent, endTrip, lastPosition, otherMembers } from "./events.js";
import { distance } from "./geofence.js";
import { broadcast } from "./live.js";
import { offRoute, route, routingAvailable, RoutingError, search, tile, type TravelMode } from "./tomtom.js";

const point = {
  type: "object",
  required: ["lat", "lon"],
  properties: { lat: { type: "number", minimum: -90, maximum: 90 }, lon: { type: "number", minimum: -180, maximum: 180 } },
} as const;
const mode = { type: "string", enum: ["car", "bicycle", "pedestrian"], default: "car" } as const;

interface Place {
  lat: number;
  lon: number;
}

interface TripBody {
  to: string;
  /** Entered by hand. Without it a destination is needed, and the server calculates the arrival. */
  minutes?: number;
  destination?: Place;
  from?: Place;
  mode: TravelMode;
  recipients?: number[];
  alertMinutes: number;
}

export async function tripRoutes(app: FastifyInstance) {
  app.setErrorHandler((error, _request, reply) => {
    if (error instanceof RoutingError) return reply.code(routingAvailable() ? 502 : 503).send({ error: error.message });
    throw error;
  });

  app.get<{ Querystring: { q: string; lat?: number; lon?: number } }>(
    "/api/route/search",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 30, timeWindow: "1 minute" } },
      schema: {
        querystring: {
          type: "object",
          required: ["q"],
          properties: { q: { type: "string", minLength: 2, maxLength: 100 }, lat: { type: "number" }, lon: { type: "number" } },
        },
      },
    },
    async (request) => {
      const { q, lat, lon } = request.query;
      return { results: await search(q, lat !== undefined && lon !== undefined ? { lat, lon } : undefined) };
    },
  );

  app.get<{ Params: { style: "light" | "dark"; z: number; x: number; y: number } }>(
    "/api/map/:style/:z/:x/:y",
    {
      preHandler: requireDevice,
      // Moving the map asks for many tiles at once.
      config: { rateLimit: { max: 2000, timeWindow: "1 minute" } },
      schema: {
        params: {
          type: "object",
          properties: {
            style: { type: "string", enum: ["light", "dark"] },
            z: { type: "integer", minimum: 0, maximum: 22 },
            x: { type: "integer", minimum: 0, maximum: 4194303 },
            y: { type: "integer", minimum: 0, maximum: 4194303 },
          },
        },
      },
    },
    async (request, reply) => {
      const { style, z, x, y } = request.params;
      const picture = await tile(style === "dark", z, x, y);
      return reply.header("Cache-Control", "private, max-age=86400").type(picture.type).send(picture.data);
    },
  );

  app.post<{ Body: { to: Place; from?: Place; mode: TravelMode } }>(
    "/api/route/preview",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 20, timeWindow: "1 minute" } },
      schema: { body: { type: "object", required: ["to"], properties: { to: point, from: point, mode } } },
    },
    async (request, reply) => {
      const from = request.body.from ?? (await lastPosition(request.session.memberId));
      if (!from) return reply.code(409).send({ error: "Dein Standort ist noch nicht bekannt" });
      return route(from, request.body.to, request.body.mode);
    },
  );

  // "On my way to ...": tells the chosen people where to and when to expect the person. Ends with "arrived
  // safely", at the destination, with DELETE, or two hours after the expected time.
  app.put<{ Body: TripBody }>(
    "/api/me/trip",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      schema: {
        body: {
          type: "object",
          required: ["to"],
          properties: {
            to: { type: "string", minLength: 1, maxLength: 80 },
            minutes: { type: "integer", minimum: 1, maximum: 720 },
            destination: point,
            from: point,
            mode,
            recipients: { type: "array", minItems: 1, maxItems: 100, items: { type: "integer" } },
            alertMinutes: { type: "integer", enum: [5, 10, 15, 30], default: 10 },
          },
        },
      },
    },
    async (request, reply) => {
      const { memberId, circleId } = request.session;
      const { destination, minutes, alertMinutes } = request.body;
      const to = request.body.to.trim();
      if (!to) return reply.code(400).send({ error: "Ziel fehlt" });
      if (!destination && !minutes) return reply.code(400).send({ error: "Ankunftszeit fehlt" });

      const others = await otherMembers(circleId, memberId);
      const chosen = request.body.recipients;
      const recipients = chosen ? others.filter((id) => chosen.includes(id)) : others;
      if (chosen && !recipients.length) return reply.code(400).send({ error: "Niemand ausgewählt" });

      let calculated;
      if (destination) {
        const from = request.body.from ?? (await lastPosition(memberId));
        if (!from) return reply.code(409).send({ error: "Dein Standort ist noch nicht bekannt" });
        calculated = await route(from, destination, request.body.mode);
      }
      const eta = new Date(Date.now() + (calculated ? calculated.seconds : minutes! * 60) * 1000);
      await pool.query(
        `UPDATE member SET trip_to = $2, trip_eta = $3, trip_since = now(), trip_recipients = $4,
           trip_lat = $5, trip_lon = $6, trip_mode = $7, trip_alert_minutes = $8, trip_notified_eta = $3,
           trip_route = $9, trip_metres = $10, trip_delay = $11, trip_routed_at = CASE WHEN $5::float8 IS NOT NULL THEN now() END
         WHERE id = $1`,
        [memberId, to, eta, chosen ? recipients : null,
         destination?.lat ?? null, destination?.lon ?? null, destination ? request.body.mode : null, alertMinutes,
         calculated ? JSON.stringify(calculated.points) : null, calculated?.metres ?? null, calculated?.delaySeconds ?? null],
      );
      broadcast(circleId, { type: "members" });
      await createEvent({ circleId, memberId, kind: "trip", placeName: to, eta, at: await lastPosition(memberId), recipients });
      return reply.code(201).send({ to, eta, informed: recipients.length });
    },
  );

  app.delete("/api/me/trip", { preHandler: requireDevice }, async (request, reply) => {
    await endTrip(request.session.circleId, request.session.memberId);
    return reply.code(204).send();
  });

  // The line on the map, only for those the trip was announced to.
  app.get<{ Params: { id: number } }>(
    "/api/members/:id/route",
    { preHandler: requireDevice, schema: { params: { type: "object", properties: { id: { type: "integer" } } } } },
    async (request, reply) => {
      const { memberId, circleId } = request.session;
      const { rows } = await pool.query(
        `SELECT trip_route AS points, trip_lat AS lat, trip_lon AS lon FROM member
         WHERE id = $1 AND circle_id = $2 AND trip_route IS NOT NULL
           AND (id = $3 OR trip_recipients IS NULL OR $3 = ANY(trip_recipients))
           AND (id = $3 OR paused_until IS NULL OR paused_until <= now())`,
        [request.params.id, circleId, memberId],
      );
      return rows[0] ?? reply.code(404).send({ error: "Keine Route" });
    },
  );
}

/** A position older than this says nothing about where the person is now. */
const FRESH = "5 minutes";

/**
 * Follows the running trips: ends those that arrived or expired, and recalculates the others every
 * three minutes, or after one minute if the person has left the route. Tells the recipients when the
 * arrival has moved back by their chosen number of minutes since they last heard of it.
 */
export async function refreshTrips(): Promise<void> {
  const expired = await pool.query(
    "SELECT id, circle_id FROM member WHERE trip_to IS NOT NULL AND trip_eta < now() - interval '2 hours'",
  );
  for (const member of expired.rows) await endTrip(member.circle_id, member.id);

  const { rows } = await pool.query(
    `SELECT m.id, m.circle_id, m.trip_to AS to, m.trip_lat AS lat, m.trip_lon AS lon, m.trip_mode AS mode,
            m.trip_route AS points, m.trip_alert_minutes AS alert, m.trip_notified_eta AS notified,
            m.trip_recipients AS recipients, extract(epoch FROM now() - m.trip_routed_at) AS age,
            p.lat AS plat, p.lon AS plon, p.accuracy
     FROM member m CROSS JOIN LATERAL (
       SELECT q.lat, q.lon, q.accuracy FROM position q JOIN device d ON d.id = q.device_id
       WHERE d.member_id = m.id AND q.recorded_at > now() - interval '${FRESH}' AND q.recorded_at > m.trip_since - interval '${FRESH}'
       ORDER BY q.recorded_at DESC LIMIT 1) p
     WHERE m.trip_to IS NOT NULL AND m.trip_lat IS NOT NULL AND (m.paused_until IS NULL OR m.paused_until <= now())`,
  );
  for (const trip of rows) {
    try {
      await follow(trip);
    } catch (error) {
      console.error("Fahrt nicht aktualisiert:", (error as Error).message);
    }
  }
}

async function follow(trip: any): Promise<void> {
  const here = { lat: trip.plat, lon: trip.plon, accuracy: trip.accuracy };
  const recipients: number[] = trip.recipients ?? (await otherMembers(trip.circle_id, trip.id));
  if (distance(here, trip) <= Math.max(150, Math.min(here.accuracy, 300))) {
    if (await endTrip(trip.circle_id, trip.id)) {
      await createEvent({ circleId: trip.circle_id, memberId: trip.id, kind: "arrival", placeName: trip.to, at: here, recipients });
    }
    return;
  }
  const left = here.accuracy < 100 && offRoute(here, trip.points ?? []) > 200;
  if (!routingAvailable() || (trip.age < 180 && !(left && trip.age >= 60))) return;

  // Noted before asking, so that a failing service is not asked every half minute.
  await pool.query("UPDATE member SET trip_routed_at = now() WHERE id = $1", [trip.id]);
  const next = await route(here, trip, trip.mode);
  const eta = new Date(Date.now() + next.seconds * 1000);
  const late = eta.getTime() - new Date(trip.notified).getTime() >= trip.alert * 60_000;
  // Only if the same trip is still running: it may have ended or been replaced meanwhile.
  const updated = await pool.query(
    `UPDATE member SET trip_eta = $2, trip_route = $3, trip_metres = $4, trip_delay = $5,
       trip_notified_eta = CASE WHEN $6 THEN $2 ELSE trip_notified_eta END
     WHERE id = $1 AND trip_lat = $7 AND trip_lon = $8`,
    [trip.id, eta, JSON.stringify(next.points), next.metres, next.delaySeconds, late, trip.lat, trip.lon],
  );
  if (!updated.rowCount) return;
  broadcast(trip.circle_id, { type: "members" });
  if (late) await createEvent({ circleId: trip.circle_id, memberId: trip.id, kind: "delay", placeName: trip.to, eta, at: here, recipients });
}
