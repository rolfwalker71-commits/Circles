import { pool } from "./db.js";

/** [viewer] decides whose trips are included: those announced to that person, and the own one. */
export async function listMembers(circleId: number, viewer: number | null = null) {
  const { rows } = await pool.query(
    `SELECT m.id, m.name, m.role, m.avatar,
       CASE WHEN m.paused_until > now() THEN m.paused_until END AS "pausedUntil",
       CASE WHEN m.trip_to IS NOT NULL AND m.trip_eta > now() - interval '2 hours'
              AND (m.trip_recipients IS NULL OR m.id = $2::int OR $2::int = ANY(m.trip_recipients))
            THEN json_build_object('to', m.trip_to, 'eta', m.trip_eta, 'since', m.trip_since,
              'lat', m.trip_lat, 'lon', m.trip_lon, 'mode', m.trip_mode, 'metres', m.trip_metres,
              'delaySeconds', m.trip_delay, 'routedAt', m.trip_routed_at) END AS trip,
       (SELECT max(last_seen_at) FROM device WHERE member_id = m.id) AS "lastSeenAt",
       (SELECT coalesce(json_agg(json_build_object('id', id, 'model', model, 'lastSeenAt', last_seen_at) ORDER BY id), '[]')
          FROM device WHERE member_id = m.id) AS devices,
       (SELECT json_build_object('time', p.recorded_at, 'lat', p.lat, 'lon', p.lon, 'accuracy', p.accuracy,
                                 'speed', p.speed, 'battery', p.battery, 'charging', p.charging)
          FROM device d CROSS JOIN LATERAL
            (SELECT * FROM position WHERE device_id = d.id ORDER BY recorded_at DESC LIMIT 1) p
          WHERE d.member_id = m.id ORDER BY p.recorded_at DESC LIMIT 1) AS position
     FROM member m WHERE m.circle_id = $1 ORDER BY lower(m.name), m.id`,
    [circleId, viewer],
  );
  return rows;
}
