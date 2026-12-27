import pg from "pg";

// Verbindung über die Standardvariablen PGHOST, PGUSER, PGPASSWORD, PGDATABASE, PGPORT.
export const pool = new pg.Pool({ max: 10 });
pool.on("error", (error) => console.error("Datenbankverbindung verloren:", error.message));

// Nur anhängen, nie bestehende Einträge ändern.
const migrations: string[] = [
  `
  CREATE TABLE circle (
    id serial PRIMARY KEY,
    name text NOT NULL
  );
  CREATE TABLE member (
    id serial PRIMARY KEY,
    circle_id int NOT NULL REFERENCES circle ON DELETE CASCADE,
    name text NOT NULL,
    role text NOT NULL CHECK (role IN ('admin', 'member')),
    created_at timestamptz NOT NULL DEFAULT now()
  );
  CREATE TABLE device (
    id serial PRIMARY KEY,
    member_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    token_hash text NOT NULL UNIQUE,
    model text,
    last_seen_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
  );
  CREATE TABLE invite (
    id serial PRIMARY KEY,
    circle_id int NOT NULL REFERENCES circle ON DELETE CASCADE,
    member_id int REFERENCES member ON DELETE CASCADE,
    name text,
    role text NOT NULL CHECK (role IN ('admin', 'member')),
    code_hash text NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at timestamptz
  );
  CREATE TABLE position (
    device_id int NOT NULL REFERENCES device ON DELETE CASCADE,
    recorded_at timestamptz NOT NULL,
    lat double precision NOT NULL,
    lon double precision NOT NULL,
    accuracy real NOT NULL,
    speed real,
    battery smallint,
    charging boolean,
    PRIMARY KEY (device_id, recorded_at)
  );
  CREATE INDEX position_time ON position (recorded_at);
  `,
  `
  ALTER TABLE member ADD COLUMN avatar text;
  CREATE TABLE place (
    id serial PRIMARY KEY,
    circle_id int NOT NULL REFERENCES circle ON DELETE CASCADE,
    created_by int REFERENCES member ON DELETE SET NULL,
    name text NOT NULL,
    icon text NOT NULL,
    lat double precision NOT NULL,
    lon double precision NOT NULL,
    radius int NOT NULL
  );
  `,
  `
  ALTER TABLE member ADD COLUMN paused_since timestamptz, ADD COLUMN paused_until timestamptz,
    ADD COLUMN battery_alerted boolean NOT NULL DEFAULT false;
  ALTER TABLE device ADD COLUMN push_token text;
  CREATE TABLE subscription (
    member_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    place_id int NOT NULL REFERENCES place ON DELETE CASCADE,
    watched_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    arrival boolean NOT NULL,
    departure boolean NOT NULL,
    PRIMARY KEY (member_id, place_id, watched_id)
  );
  CREATE TABLE presence (
    member_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    place_id int NOT NULL REFERENCES place ON DELETE CASCADE,
    PRIMARY KEY (member_id, place_id)
  );
  CREATE TABLE event (
    id serial PRIMARY KEY,
    circle_id int NOT NULL REFERENCES circle ON DELETE CASCADE,
    member_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    kind text NOT NULL,
    place_id int REFERENCES place ON DELETE SET NULL,
    place_name text,
    battery smallint,
    created_at timestamptz NOT NULL DEFAULT now()
  );
  CREATE TABLE event_recipient (
    event_id int NOT NULL REFERENCES event ON DELETE CASCADE,
    member_id int NOT NULL REFERENCES member ON DELETE CASCADE,
    PRIMARY KEY (event_id, member_id)
  );
  `,
  `
  ALTER TABLE event ADD COLUMN lat double precision, ADD COLUMN lon double precision, ADD COLUMN accuracy real;
  `,
  `
  ALTER TABLE member ADD COLUMN trip_to text, ADD COLUMN trip_eta timestamptz, ADD COLUMN trip_since timestamptz;
  ALTER TABLE event ADD COLUMN eta timestamptz;
  `,
  `
  ALTER TABLE member ADD COLUMN trip_recipients int[], ADD COLUMN trip_lat double precision,
    ADD COLUMN trip_lon double precision, ADD COLUMN trip_mode text, ADD COLUMN trip_alert_minutes int,
    ADD COLUMN trip_notified_eta timestamptz, ADD COLUMN trip_route jsonb, ADD COLUMN trip_metres int,
    ADD COLUMN trip_delay int, ADD COLUMN trip_routed_at timestamptz;
  `,
  `
  CREATE TABLE member_avatar (
    member_id int PRIMARY KEY REFERENCES member ON DELETE CASCADE,
    image bytea NOT NULL
  );
  `,
];

export async function migrate(circleName: string): Promise<void> {
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    await client.query("SELECT pg_advisory_xact_lock(5454)");
    await client.query("CREATE TABLE IF NOT EXISTS schema_version (version int NOT NULL)");
    const { rows } = await client.query("SELECT coalesce(max(version), 0) AS version FROM schema_version");
    for (let i = rows[0].version; i < migrations.length; i++) {
      await client.query(migrations[i]);
      await client.query("INSERT INTO schema_version VALUES ($1)", [i + 1]);
    }
    await client.query("INSERT INTO circle (name) SELECT $1 WHERE NOT EXISTS (SELECT 1 FROM circle)", [circleName]);
    await client.query("COMMIT");
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally {
    client.release();
  }
}

export async function deleteExpired(retentionDays: number): Promise<void> {
  await pool.query("DELETE FROM position WHERE recorded_at < now() - make_interval(days => $1)", [retentionDays]);
  await pool.query("DELETE FROM event WHERE created_at < now() - make_interval(days => $1)", [retentionDays]);
  await pool.query("DELETE FROM invite WHERE expires_at < now() - interval '7 days'");
}
