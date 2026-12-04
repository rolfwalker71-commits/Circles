import type { FastifyInstance } from "fastify";
import { requireDevice } from "./auth.js";
import { pool } from "./db.js";
import { broadcast } from "./live.js";
import type { Pusher } from "./push.js";

export type EventKind = "arrival" | "departure" | "sos" | "checkin" | "battery";

let pusher: Pusher | undefined;
export const setPusher = (next: Pusher | undefined) => (pusher = next);

interface NewEvent {
  circleId: number;
  memberId: number;
  kind: EventKind;
  placeId?: number;
  placeName?: string;
  battery?: number;
  /** Members to inform; the person causing the event is never informed. */
  recipients: number[];
}

export async function createEvent(event: NewEvent): Promise<void> {
  const recipients = event.recipients.filter((id) => id !== event.memberId);
  if (!recipients.length) return;
  await pool.query(
    `WITH e AS (
       INSERT INTO event (circle_id, member_id, kind, place_id, place_name, battery)
       VALUES ($1, $2, $3, $4, $5, $6) RETURNING id)
     INSERT INTO event_recipient (event_id, member_id) SELECT e.id, r FROM e, unnest($7::int[]) AS r`,
    [event.circleId, event.memberId, event.kind, event.placeId ?? null, event.placeName ?? null, event.battery ?? null, recipients],
  );
  broadcast(event.circleId, { type: "events" });
  // Not awaited: the sender of a position or SOS must not wait for Google.
  push(recipients).catch((error) => console.error("Push fehlgeschlagen:", error.message));
}

async function push(memberIds: number[]): Promise<void> {
  if (!pusher) return;
  const { rows } = await pool.query(
    "SELECT push_token AS token FROM device WHERE member_id = ANY($1) AND push_token IS NOT NULL",
    [memberIds],
  );
  if (!rows.length) return;
  const dead = await pusher(rows.map((r) => r.token));
  if (dead.length) await pool.query("UPDATE device SET push_token = NULL WHERE push_token = ANY($1)", [dead]);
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
                e.battery, e.created_at AS time
         FROM event e JOIN event_recipient r ON r.event_id = e.id JOIN member m ON m.id = e.member_id
         WHERE r.member_id = $1 AND e.id > $2 AND e.created_at > now() - interval '1 day'
         ORDER BY e.id DESC LIMIT 20`,
        [request.session.memberId, request.query.after],
      );
      return { events: rows.reverse() };
    },
  );

  // SOS and "arrived safely" are triggered by the person; everyone else in the circle is informed.
  app.post<{ Body: { kind: "sos" | "checkin" } }>(
    "/api/events",
    {
      preHandler: requireDevice,
      config: { rateLimit: { max: 10, timeWindow: "1 minute" } },
      schema: {
        body: { type: "object", required: ["kind"], properties: { kind: { type: "string", enum: ["sos", "checkin"] } } },
      },
    },
    async (request, reply) => {
      const { circleId, memberId } = request.session;
      const here = await pool.query(
        "SELECT p.id, p.name FROM presence x JOIN place p ON p.id = x.place_id WHERE x.member_id = $1 ORDER BY p.radius LIMIT 1",
        [memberId],
      );
      const recipients = await otherMembers(circleId, memberId);
      await createEvent({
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
}
