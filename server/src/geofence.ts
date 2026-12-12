import { pool } from "./db.js";
import { createEvent } from "./events.js";
import { broadcast } from "./live.js";

interface Fix {
  lat: number;
  lon: number;
  accuracy: number;
  battery?: number;
  charging?: boolean;
}

/** Distance in metres (haversine). */
export function distance(a: { lat: number; lon: number }, b: { lat: number; lon: number }): number {
  const rad = Math.PI / 180;
  const h =
    Math.sin(((b.lat - a.lat) * rad) / 2) ** 2 +
    Math.cos(a.lat * rad) * Math.cos(b.lat * rad) * Math.sin(((b.lon - a.lon) * rad) / 2) ** 2;
  return 12_742_000 * Math.asin(Math.sqrt(h));
}

/**
 * Decides whether somebody is at a place. Arriving needs a usable fix inside the radius; leaving needs
 * the whole accuracy circle to be 50 m outside, so that a jumping position does not cause alarms.
 */
export function isInside(was: boolean, metres: number, radius: number, accuracy: number): boolean {
  if (was) return metres - accuracy <= radius + 50;
  return metres <= radius && accuracy <= Math.max(radius, 100);
}

async function subscribers(placeId: number, watched: number, column: "arrival" | "departure"): Promise<number[]> {
  const { rows } = await pool.query(
    `SELECT member_id AS id FROM subscription WHERE place_id = $1 AND watched_id = $2 AND ${column}`,
    [placeId, watched],
  );
  return rows.map((r) => r.id);
}

/** Compares a fresh position with all places and reports arrivals and departures. */
export async function checkPlaces(circleId: number, memberId: number, fix: Fix, silent = false): Promise<void> {
  const { rows } = await pool.query(
    `SELECT p.id, p.name, p.lat, p.lon, p.radius, x.member_id IS NOT NULL AS was
     FROM place p LEFT JOIN presence x ON x.place_id = p.id AND x.member_id = $2 WHERE p.circle_id = $1`,
    [circleId, memberId],
  );
  for (const place of rows) {
    const inside = isInside(place.was, distance(fix, place), place.radius, fix.accuracy);
    if (inside === place.was) continue;
    const changed = inside
      ? await pool.query("INSERT INTO presence (member_id, place_id) VALUES ($1, $2) ON CONFLICT DO NOTHING", [memberId, place.id])
      : await pool.query("DELETE FROM presence WHERE member_id = $1 AND place_id = $2", [memberId, place.id]);
    if (!changed.rowCount) continue;
    // Arriving at the announced destination ends the trip.
    if (inside) {
      const ended = await pool.query(
        `UPDATE member SET trip_to = NULL, trip_eta = NULL, trip_since = NULL
         WHERE id = $1 AND lower(trip_to) = lower($2)`,
        [memberId, place.name],
      );
      if (ended.rowCount) broadcast(circleId, { type: "members" });
    }
    if (silent) continue;
    const kind = inside ? "arrival" : "departure";
    await createEvent({
      circleId,
      memberId,
      kind,
      placeId: place.id,
      placeName: place.name,
      at: fix,
      recipients: await subscribers(place.id, memberId, kind),
    });
  }
}

/** After a place was added or moved: note who is already there, without reporting it as an arrival. */
export async function resetPresence(circleId: number, placeId: number): Promise<void> {
  await pool.query("DELETE FROM presence WHERE place_id = $1", [placeId]);
  await pool.query(
    `INSERT INTO presence (member_id, place_id)
     SELECT m.id, p.id FROM place p JOIN member m ON m.circle_id = p.circle_id
     CROSS JOIN LATERAL (
       SELECT q.lat, q.lon FROM position q JOIN device d ON d.id = q.device_id
       WHERE d.member_id = m.id ORDER BY q.recorded_at DESC LIMIT 1) last
     WHERE p.id = $2 AND p.circle_id = $1 AND
       12742000 * asin(sqrt(power(sin(radians(p.lat - last.lat) / 2), 2) +
         cos(radians(last.lat)) * cos(radians(p.lat)) * power(sin(radians(p.lon - last.lon) / 2), 2))) <= p.radius`,
    [circleId, placeId],
  );
}

/** One warning when the battery runs low; the next one only after it has recovered. */
export async function checkBattery(circleId: number, memberId: number, fix: Fix, recipients: number[]): Promise<void> {
  if (fix.battery === undefined || fix.battery === null) return;
  if (fix.charging || fix.battery >= 25) {
    await pool.query("UPDATE member SET battery_alerted = false WHERE id = $1 AND battery_alerted", [memberId]);
  } else if (fix.battery <= 15) {
    const { rowCount } = await pool.query("UPDATE member SET battery_alerted = true WHERE id = $1 AND NOT battery_alerted", [memberId]);
    if (rowCount) await createEvent({ circleId, memberId, kind: "battery", battery: fix.battery, at: fix, recipients });
  }
}
