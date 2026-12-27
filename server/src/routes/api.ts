import type { FastifyInstance } from "fastify";
import { hashSecret, newSecret, requireDevice } from "../auth.js";
import type { Config } from "../config.js";
import { pool } from "../db.js";
import { otherMembers } from "../events.js";
import { checkBattery, checkPlaces } from "../geofence.js";
import { routingAvailable } from "../tomtom.js";
import { createInvite, inviteBody, type InviteRequest } from "../invites.js";
import { addClient, broadcast } from "../live.js";
import { listMembers } from "../members.js";
import { listPlaces, listSubscriptions } from "../places.js";

interface Position {
  time: string;
  lat: number;
  lon: number;
  accuracy: number;
  speed?: number;
  battery?: number;
  charging?: boolean;
}

const positionsBody = {
  type: "object",
  required: ["positions"],
  properties: {
    positions: {
      type: "array",
      minItems: 1,
      maxItems: 500,
      items: {
        type: "object",
        required: ["time", "lat", "lon", "accuracy"],
        properties: {
          time: { type: "string", format: "date-time" },
          lat: { type: "number", minimum: -90, maximum: 90 },
          lon: { type: "number", minimum: -180, maximum: 180 },
          accuracy: { type: "number", minimum: 0 },
          speed: { type: "number", minimum: 0 },
          battery: { type: "integer", minimum: 0, maximum: 100 },
          charging: { type: "boolean" },
        },
      },
    },
  },
} as const;

export function apiRoutes(config: Config) {
  return async (app: FastifyInstance) => {
    app.post<{ Body: { code: string; model?: string } }>(
      "/api/join",
      {
        config: { rateLimit: { max: 10, timeWindow: "10 minutes" } },
        schema: {
          body: {
            type: "object",
            required: ["code"],
            properties: { code: { type: "string", maxLength: 100 }, model: { type: "string", maxLength: 80 } },
          },
        },
      },
      async (request, reply) => {
        const client = await pool.connect();
        try {
          await client.query("BEGIN");
          // UPDATE sperrt die Zeile: ein Code lässt sich nur einmal einlösen.
          const { rows } = await client.query(
            `UPDATE invite SET used_at = now() WHERE code_hash = $1 AND used_at IS NULL AND expires_at > now()
             RETURNING circle_id, member_id, name, role`,
            [hashSecret(request.body.code)],
          );
          const invite = rows[0];
          if (!invite) {
            await client.query("ROLLBACK");
            return reply.code(404).send({ error: "Einladung ungültig, abgelaufen oder bereits verwendet" });
          }
          const memberId: number =
            invite.member_id ??
            (await client.query("INSERT INTO member (circle_id, name, role) VALUES ($1, $2, $3) RETURNING id", [
              invite.circle_id,
              invite.name,
              invite.role,
            ])).rows[0].id;
          const token = newSecret();
          await client.query("INSERT INTO device (member_id, token_hash, model, last_seen_at) VALUES ($1, $2, $3, now())", [
            memberId,
            hashSecret(token),
            request.body.model ?? null,
          ]);
          await client.query("COMMIT");
          broadcast(invite.circle_id, { type: "members" });
          return reply.code(201).send({ token, memberId, role: invite.role });
        } catch (error) {
          await client.query("ROLLBACK");
          throw error;
        } finally {
          client.release();
        }
      },
    );

    app.get("/api/circle", { preHandler: requireDevice }, async (request) => {
      const { circleId, memberId } = request.session;
      const { rows } = await pool.query("SELECT name FROM circle WHERE id = $1", [circleId]);
      const members = await listMembers(circleId, memberId);
      return {
        name: rows[0].name,
        me: memberId,
        retentionDays: config.retentionDays,
        routing: routingAvailable(),
        members: members.map(({ devices, ...member }) => member),
        places: await listPlaces(circleId),
        subscriptions: await listSubscriptions(memberId),
      };
    });

    // Own profile: avatar is one of the pictures bundled with the app.
    app.put<{ Body: { avatar: string | null } }>(
      "/api/me",
      {
        preHandler: requireDevice,
        schema: {
          body: {
            type: "object",
            required: ["avatar"],
            properties: { avatar: { type: ["string", "null"], pattern: "^[fm][1-9]$" } },
          },
        },
      },
      async (request, reply) => {
        const { memberId, circleId } = request.session;
        await pool.query("UPDATE member SET avatar = $2 WHERE id = $1", [memberId, request.body.avatar]);
        // A bundled picture or the initials replace an own photo.
        await pool.query("DELETE FROM member_avatar WHERE member_id = $1", [memberId]);
        broadcast(circleId, { type: "members" });
        return reply.code(204).send();
      },
    );

    app.post<{ Body: InviteRequest }>(
      "/api/invites",
      { preHandler: requireDevice, schema: { body: inviteBody } },
      async (request, reply) => {
        if (request.session.role !== "admin") return reply.code(403).send({ error: "Nur für Verwalter" });
        const invite = await createInvite(config, request.session.circleId, request.body);
        return invite ? reply.code(201).send(invite) : reply.code(404).send({ error: "Mitglied nicht gefunden" });
      },
    );

    app.post<{ Body: { positions: Position[] } }>(
      "/api/positions",
      { preHandler: requireDevice, schema: { body: positionsBody } },
      async (request) => {
        const { deviceId, memberId, circleId } = request.session;
        const now = Date.now();
        const oldest = now - config.retentionDays * 86_400_000;
        // Zu alte oder in der Zukunft liegende Werte verwerfen, damit die App sie nicht endlos wiederholt.
        const pause = (
          await pool.query("SELECT paused_since AS since, paused_until AS until FROM member WHERE id = $1", [memberId])
        ).rows[0];
        const valid = request.body.positions.filter((p) => {
          const time = Date.parse(p.time);
          // Nothing recorded during a pause is kept; older, still queued positions are.
          if (pause.since && time >= pause.since.getTime() && time < pause.until.getTime()) return false;
          return time >= oldest && time <= now + 5 * 60_000;
        });
        let stored = 0;
        let newest: Position | undefined;
        if (valid.length) {
          const previous = await pool.query(
            `SELECT max(p.recorded_at) AS time FROM position p JOIN device d ON d.id = p.device_id WHERE d.member_id = $1`,
            [memberId],
          );
          const result = await pool.query(
            `INSERT INTO position (device_id, recorded_at, lat, lon, accuracy, speed, battery, charging)
             SELECT $1, p.time, p.lat, p.lon, p.accuracy, p.speed, p.battery, p.charging
             FROM json_to_recordset($2::json) AS p(time timestamptz, lat float8, lon float8, accuracy real,
                                                  speed real, battery smallint, charging boolean)
             ON CONFLICT DO NOTHING`,
            [deviceId, JSON.stringify(valid)],
          );
          stored = result.rowCount ?? 0;
          const candidate = valid.reduce((a, b) => (Date.parse(b.time) > Date.parse(a.time) ? b : a));
          if (!previous.rows[0].time || Date.parse(candidate.time) > previous.rows[0].time.getTime()) newest = candidate;
        }
        if (newest) {
          const { time, lat, lon, accuracy, speed, battery, charging } = newest;
          broadcast(circleId, {
            type: "position",
            memberId,
            position: { time, lat, lon, accuracy, speed, battery, charging },
          });
        }
        // Positions delivered long after the fact must not raise alarms.
        if (newest && now - Date.parse(newest.time) < 15 * 60_000) {
          await checkPlaces(circleId, memberId, newest);
          await checkBattery(circleId, memberId, newest, await otherMembers(circleId, memberId));
        }
        // Tells the app about a pause started on another device of the same person.
        const paused = pause.until && pause.until.getTime() > now ? { pausedUntil: pause.until } : {};
        return { received: request.body.positions.length, stored, ...paused };
      },
    );

    app.get("/api/ws", { websocket: true, preHandler: requireDevice }, (socket, request) => {
      addClient(socket, request.session);
    });
  };
}
