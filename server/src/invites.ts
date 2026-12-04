import QRCode from "qrcode";
import { hashSecret, newSecret } from "./auth.js";
import type { Config } from "./config.js";
import { pool } from "./db.js";

export const inviteBody = {
  type: "object",
  additionalProperties: false,
  properties: {
    name: { type: "string", minLength: 1, maxLength: 40, pattern: "\\S" },
    role: { type: "string", enum: ["admin", "member"] },
    memberId: { type: "integer" },
  },
  anyOf: [{ required: ["name"] }, { required: ["memberId"] }],
} as const;

export interface InviteRequest {
  name?: string;
  role?: "admin" | "member";
  memberId?: number;
}

/** Neue Person (name) oder zusätzliches Gerät für eine bestehende (memberId). */
export async function createInvite(config: Config, circleId: number, request: InviteRequest) {
  let role = request.role ?? "member";
  let name = request.name?.trim() ?? "";
  if (request.memberId !== undefined) {
    const { rows } = await pool.query("SELECT name, role FROM member WHERE id = $1 AND circle_id = $2", [request.memberId, circleId]);
    if (!rows[0]) return null;
    ({ name, role } = rows[0]);
  }
  const code = newSecret(18);
  const { rows } = await pool.query(
    `INSERT INTO invite (circle_id, member_id, name, role, code_hash, expires_at)
     VALUES ($1, $2, $3, $4, $5, now() + make_interval(hours => $6)) RETURNING expires_at`,
    [circleId, request.memberId ?? null, request.memberId === undefined ? name : null, role, hashSecret(code), config.inviteHours],
  );
  const link = `circle://join?server=${encodeURIComponent(config.publicUrl)}&code=${code}`;
  return { name, code, link, qr: await QRCode.toDataURL(link, { margin: 2, width: 320 }), expiresAt: rows[0].expires_at };
}
