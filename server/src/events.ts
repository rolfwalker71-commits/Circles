import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { broadcast } from "./live.js";
import type { Pusher } from "./push.js";

export type EventKind = "arrival" | "departure" | "sos" | "checkin" | "battery" | "trip";

export interface Where {
  lat: number;
  lon: number;
  accuracy: number;
}

let pusher: Pusher | undefined;
export const setPusher = (next: Pusher | undefined) => (pusher = next);

interface NewEvent {
  circleId: number;
  memberId: number;
  kind: EventKind;
  placeId?: number;
  placeName?: string;
  battery?: number;
  /** Expected arrival of a "trip" event. */
  eta?: Date;
  /** Where it happened, for the map picture in the notification. */
  at?: Where;
  /** Members to inform; the person causing the event is never informed. */
  recipients: number[];
}

export async function createEvent(event: NewEvent): Promise<void> {
  const recipients = event.recipients.filter((id) => id !== event.memberId);
  if (!recipients.length) return;
  await pool.query(
    `WITH e AS (
       INSERT INTO event (circle_id, member_id, kind, place_id, place_name, battery, lat, lon, accuracy, eta)
       VALUES ($1, $2, $3, $4, $5, $6, $8, $9, $10, $11) RETURNING id)
     INSERT INTO event_recipient (event_id, member_id) SELECT e.id, r FROM e, unnest($7::int[]) AS r`,
    [event.circleId, event.memberId, event.kind, event.placeId ?? null, event.placeName ?? null, event.battery ?? null, recipients,
     event.at?.lat ?? null, event.at?.lon ?? null, event.at?.accuracy ?? null, event.eta ?? null],
  );
  broadcast(event.circleId, { type: "events" });
  // Not awaited: the sender of a position or SOS must not wait for Google.
  push(recipients).catch((error) => console.error("Push fehlgeschlagen:", error.message));
}

/** Returns how many devices were woken. */
async function push(memberIds: number[], type: "events" | "locate" = "events"): Promise<number> {
  if (!pusher) return 0;
  const { rows } = await pool.query(
    "SELECT push_token AS token FROM device WHERE member_id = ANY($1) AND push_token IS NOT NULL",
    [memberIds],
  );
  if (!rows.length) return 0;
  const dead = await pusher(rows.map((r) => r.token), type);
  if (dead.length) await pool.query("UPDATE device SET push_token = NULL WHERE push_token = ANY($1)", [dead]);
  return rows.length - dead.length;
}

/** The newest position of a person from the last hour, if they are not paused. */
async function lastPosition(memberId: number): Promise<Where | undefined> {
  const paused = await pool.query("SELECT 1 FROM member WHERE id = $1 AND paused_until > now()", [memberId]);
  if (paused.rowCount) return undefined;
  return (
    await pool.query<Where>(
      `SELECT p.lat, p.lon, p.accuracy FROM position p JOIN device d ON d.id = p.device_id
       WHERE d.member_id = $1 AND p.recorded_at > now() - interval '1 hour'
       ORDER BY p.recorded_at DESC LIMIT 1`,
      [memberId],
    )
  ).rows[0];
}

/** Ends the announced trip of a person; true if there was one. */
export async function endTrip(circleId: number, memberId: number): Promise<boolean> {
  const { rowCount } = await pool.query(
    "UPDATE member SET trip_to = NULL, trip_eta = NULL, trip_since = NULL WHERE id = $1 AND trip_to IS NOT NULL",
    [memberId],
  );
  if (rowCount) broadcast(circleId, { type: "members" });
  return !!rowCount;
}

export async function otherMembers(circleId: number, memberId: number): Promise<number[]> {
  const { rows } = await pool.query("SELECT id FROM member WHERE circle_id = $1 AND id <> $2", [circleId, memberId]);
  return rows.map((r) => r.id);
}

export async function eventRoutes(app: FastifyInstance) {
  app.get<{ Querystring: { after: number } }>(
    "/api/events",
    {
      preHandler: requireDevice,
      schema: { querystring: { type: "object", properties: { after: { type: "integer", minimum: 0, default: 0 } } } },
    },
    async (request) => {
      const { rows } = await pool.query(
        `SELECT e.id, e.kind, e.member_id AS "memberId", m.name AS "memberName", e.place_name AS "placeName",
                e.battery, e.eta, e.created_at AS time,
                e.lat, e.lon, e.accuracy, m.avatar
         FROM event e JOIN event_recipient r ON r.event_id = e.id JOIN member m ON m.id = e.member_id
         WHERE r.member_id = $1 AND e.id > $2 AND e.created_at > now() - interval '1 day'
         ORDER BY e.id DESC LIMIT 20`,
        [request.session.memberId, request.query.after],
      );
      return { events: rows.reverse() };
    },
  );

  // SOS and "arrived safely" are triggered by the person; everyone else in the circle is informed.
  app.post<{ Body: { kind: "sos" | "checkin"; position?: Where } }>(
    "/api/events",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      schema: {
        body: {
          type: "object",
          required: ["kind"],
          properties: {
            kind: { type: "string", enum: ["sos", "checkin"] },
            position: {
              type: "object",
              required: ["lat", "lon", "accuracy"],
              properties: {
                lat: { type: "number", minimum: -90, maximum: 90 },
                lon: { type: "number", minimum: -180, maximum: 180 },
                accuracy: { type: "number", minimum: 0, maximum: 100000 },
              },
            },
          },
        },
      },
    },
    async (request, reply) => {
      const { circleId, memberId } = request.session;
      const here = await pool.query(
        "SELECT p.id, p.name FROM presence x JOIN place p ON p.id = x.place_id WHERE x.member_id = $1 ORDER BY p.radius LIMIT 1",
        [memberId],
      );
      const recipients = await otherMembers(circleId, memberId);
      // A pause hides the location, also from "arrived". An SOS always says where, if anyone knows.
      const paused = await pool.query("SELECT 1 FROM member WHERE id = $1 AND paused_until > now()", [memberId]);
      let at: Where | undefined;
      if (request.body.kind === "sos" || !paused.rowCount) {
        at =
          request.body.position ??
          (
            await pool.query<Where>(
              `SELECT p.lat, p.lon, p.accuracy FROM position p JOIN device d ON d.id = p.device_id
               WHERE d.member_id = $1 AND p.recorded_at > now() - interval '1 hour'
               ORDER BY p.recorded_at DESC LIMIT 1`,
              [memberId],
            )
          ).rows[0];
      }
      // Arriving safely ends an announced trip.
      if (request.body.kind === "checkin") await endTrip(circleId, memberId);
      await createEvent({
        at,
        circleId,
        memberId,
        kind: request.body.kind,
        placeId: here.rows[0]?.id,
        placeName: here.rows[0]?.name,
        recipients,
      });
      return reply.code(201).send({ informed: recipients.length });
    },
  );

  // "Where are you right now?": wakes the other phone so that it sends an accurate position.
  app.post<{ Params: { id: number } }>(
    "/api/members/:id/locate",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      schema: { params: { type: "object", properties: { id: { type: "integer" } } } },
    },
    async (request, reply) => {
      const { rows } = await pool.query(
        "SELECT paused_until > now() AS paused FROM member WHERE id = $1 AND circle_id = $2",
        [request.params.id, request.session.circleId],
      );
      if (!rows[0]) return reply.code(404).send({ error: "Mitglied nicht gefunden" });
      if (rows[0].paused) return reply.code(409).send({ error: "Die Ortung ist pausiert" });
      return { woken: await push([request.params.id], "locate") };
    },
  );

  app.put<{ Body: { token: string | null } }>(
    "/api/me/push",
    {
      preHandler: requireDevice,
      schema: {
        body: { type: "object", required: ["token"], properties: { token: { type: ["string", "null"], maxLength: 4096 } } },
      },
    },
    async (request, reply) => {
      const { deviceId } = request.session;
      // A token belongs to one installation: take it away from earlier logins of the same phone.
      await pool.query("UPDATE device SET push_token = NULL WHERE push_token = $1 AND id <> $2", [request.body.token, deviceId]);
      await pool.query("UPDATE device SET push_token = $2 WHERE id = $1", [deviceId, request.body.token]);
      return reply.code(204).send();
    },
  );

  app.put<{ Body: { minutes: number } }>(
    "/api/me/pause",
    {
      preHandler: requireDevice,
      schema: {
        body: { type: "object", required: ["minutes"], properties: { minutes: { type: "integer", minimum: 0, maximum: 1440 } } },
      },
    },
    async (request) => {
      const { memberId, circleId } = request.session;
      const { rows } = await pool.query(
        `UPDATE member SET
           paused_since = CASE WHEN $2::int > 0 THEN now() END,
           paused_until = CASE WHEN $2::int > 0 THEN now() + make_interval(mins => $2::int) END
         WHERE id = $1 RETURNING paused_until AS "pausedUntil"`,
        [memberId, request.body.minutes],
      );
      broadcast(circleId, { type: "members" });
      return rows[0];
    },
  );

  // "On my way to ...": tells the others where to and when to expect the person. Ends with "arrived safely",
  // on arriving at a favourite of the same name, with DELETE, or two hours after the expected time.
  app.put<{ Body: { to: string; minutes: number } }>(
    "/api/me/trip",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      schema: {
        body: {
          type: "object",
          required: ["to", "minutes"],
          properties: {
            to: { type: "string", minLength: 1, maxLength: 60 },
            minutes: { type: "integer", minimum: 1, maximum: 720 },
          },
        },
      },
    },
    async (request, reply) => {
      const { memberId, circleId } = request.session;
      const to = request.body.to.trim();
      if (!to) return reply.code(400).send({ error: "Ziel fehlt" });
      const eta = new Date(Date.now() + request.body.minutes * 60_000);
      await pool.query("UPDATE member SET trip_to = $2, trip_eta = $3, trip_since = now() WHERE id = $1", [memberId, to, eta]);
      broadcast(circleId, { type: "members" });
      const recipients = await otherMembers(circleId, memberId);
      await createEvent({ circleId, memberId, kind: "trip", placeName: to, eta, at: await lastPosition(memberId), recipients });
      return reply.code(201).send({ to, eta, informed: recipients.length });
    },
  );

  app.delete(
    "/api/me/trip",
    { preHandler: requireDevice },
    async (request, reply) => {
      await endTrip(request.session.circleId, request.session.memberId);
      return reply.code(204).send();
    },
  );
}
