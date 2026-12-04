import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import type { FastifyReply, FastifyRequest } from "fastify";
import { pool } from "./db.js";

export const newSecret = (bytes = 32): string => randomBytes(bytes).toString("base64url");
export const hashSecret = (secret: string): string => createHash("sha256").update(secret).digest("hex");

export interface Session {
  deviceId: number;
  memberId: number;
  circleId: number;
  role: "admin" | "member";
}

declare module "fastify" {
  interface FastifyRequest {
    session: Session;
  }
}

export async function requireDevice(request: FastifyRequest, reply: FastifyReply) {
  const token = /^Bearer (.+)$/.exec(request.headers.authorization ?? "")?.[1];
  if (token) {
    const { rows } = await pool.query(
      `UPDATE device d SET last_seen_at = now() FROM member m
       WHERE m.id = d.member_id AND d.token_hash = $1
       RETURNING d.id AS "deviceId", m.id AS "memberId", m.circle_id AS "circleId", m.role`,
      [hashSecret(token)],
    );
    if (rows[0]) {
      request.session = rows[0];
      return;
    }
  }
  return reply.code(401).send({ error: "Nicht angemeldet" });
}

export function requireAdminPassword(password: string) {
  const expected = Buffer.from(hashSecret(`admin:${password}`));
  return async (request: FastifyRequest, reply: FastifyReply) => {
    const encoded = /^Basic (.+)$/.exec(request.headers.authorization ?? "")?.[1] ?? "";
    const given = Buffer.from(hashSecret(Buffer.from(encoded, "base64").toString("utf8")));
    if (timingSafeEqual(given, expected)) return;
    return reply
      .code(401)
      .header("WWW-Authenticate", 'Basic realm="Circle Verwaltung", charset="UTF-8"')
      .send({ error: "Anmeldung erforderlich" });
  };
}
