// Braucht eine leere PostgreSQL-Datenbank (PGHOST, PGUSER, PGDATABASE …).
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import WebSocket from "ws";
import { buildApp } from "../dist/app.js";
import { deleteExpired, migrate, pool } from "../dist/db.js";

const config = {
  port: 0, adminPassword: "test-passwort-lang", publicUrl: "https://circle.test",
  circleName: "Testfamilie", retentionDays: 30, inviteHours: 24,
};
const admin = { authorization: `Basic ${Buffer.from(`admin:${config.adminPassword}`).toString("base64")}` };
const bearer = (token) => ({ authorization: `Bearer ${token}` });
let app;
let base;

before(async () => {
  await migrate(config.circleName);
  await migrate(config.circleName); // zweiter Start darf nichts ändern
  app = await buildApp(config);
  base = await app.listen({ port: 0, host: "127.0.0.1" });
});

after(async () => {
  await app.close();
  await pool.end();
});

const call = (method, url, headers, payload) => app.inject({ method, url, headers, payload });

async function join(name, role = "member") {
  const invite = (await call("POST", "/api/admin/invites", admin, { name, role })).json();
  const response = await call("POST", "/api/join", {}, { code: invite.code, model: "Testgerät" });
  assert.equal(response.statusCode, 201);
  return { ...response.json(), code: invite.code };
}

const position = (offsetSeconds = 0) => ({
  time: new Date(Date.now() + offsetSeconds * 1000).toISOString(),
  lat: 47.3769, lon: 8.5417, accuracy: 12, battery: 80, charging: false,
});

test("Health", async () => {
  assert.equal((await call("GET", "/api/health")).json().status, "ok");
});

test("Verwaltung nur mit Passwort", async () => {
  for (const url of ["/admin", "/admin/admin.js", "/api/admin/members"]) {
    assert.equal((await call("GET", url)).statusCode, 401, url);
    assert.equal((await call("GET", url, admin)).statusCode, 200, url);
  }
  const wrong = { authorization: `Basic ${Buffer.from("admin:falsch").toString("base64")}` };
  assert.equal((await call("POST", "/api/admin/invites", wrong, { name: "X" })).statusCode, 401);
  assert.equal((await call("GET", "/gibt-es-nicht")).statusCode, 404);
  assert.equal((await call("GET", "/")).headers.location, "/admin");
});

test("Einladung, Positionen, Live-Meldung, Sperre", async () => {
  const anna = await join("Anna", "admin");
  const ben = await join("Ben");
  assert.equal((await call("POST", "/api/join", {}, { code: ben.code })).statusCode, 404, "Code nur einmal");
  assert.equal((await call("POST", "/api/invites", bearer(ben.token), { name: "Cleo" })).statusCode, 403);
  const invite = await call("POST", "/api/invites", bearer(anna.token), { name: "Cleo" });
  assert.equal(invite.statusCode, 201);
  assert.match(invite.json().link, /^circle:\/\/join\?server=https%3A%2F%2Fcircle\.test&code=/);
  assert.equal((await call("GET", "/api/circle")).statusCode, 401);

  const socket = new WebSocket(`${base.replace("http", "ws")}/api/ws`, { headers: bearer(anna.token) });
  await new Promise((resolve, reject) => socket.once("open", resolve).once("error", reject));
  const message = new Promise((resolve) => socket.once("message", (data) => resolve(JSON.parse(data))));

  const batch = { positions: [position(-60), position(), position(3600), position(-40 * 86400)] };
  assert.deepEqual((await call("POST", "/api/positions", bearer(ben.token), batch)).json(), { received: 4, stored: 2 });
  assert.deepEqual((await call("POST", "/api/positions", bearer(ben.token), batch)).json(), { received: 4, stored: 0 });
  const live = await message;
  assert.equal(live.memberId, ben.memberId);
  assert.equal(live.position.time, batch.positions[1].time);

  const circle = (await call("GET", "/api/circle", bearer(anna.token))).json();
  assert.equal(circle.name, "Testfamilie");
  const seen = circle.members.find((m) => m.id === ben.memberId);
  assert.equal(new Date(seen.position.time).toISOString(), batch.positions[1].time);
  assert.equal(seen.devices, undefined);

  const bad = { positions: [{ ...position(), lat: 120 }] };
  assert.equal((await call("POST", "/api/positions", bearer(ben.token), bad)).statusCode, 400);

  const closed = new Promise((resolve) => socket.once("close", resolve));
  assert.equal((await call("DELETE", `/api/admin/members/${anna.memberId}`, admin)).statusCode, 204);
  await closed;
  assert.equal((await call("GET", "/api/circle", bearer(anna.token))).statusCode, 401);
});

test("Zweites Gerät und Löschfrist", async () => {
  const dora = await join("Dora");
  const invite = (await call("POST", "/api/admin/invites", admin, { memberId: dora.memberId })).json();
  const second = (await call("POST", "/api/join", {}, { code: invite.code })).json();
  assert.equal(second.memberId, dora.memberId);
  await call("POST", "/api/positions", bearer(second.token), { positions: [position(-2 * 86400)] });
  await deleteExpired(1);
  const { rows } = await pool.query("SELECT count(*)::int AS n FROM position WHERE recorded_at < now() - interval '1 day'");
  assert.equal(rows[0].n, 0);
});

test("Avatar und Favoriten", async () => {
  const eva = await join("Eva");
  assert.equal((await call("PUT", "/api/me", bearer(eva.token), { avatar: "f3" })).statusCode, 204);
  assert.equal((await call("PUT", "/api/me", bearer(eva.token), { avatar: "../x" })).statusCode, 400);
  const office = { name: "Arbeit", icon: "work", lat: 47.4, lon: 8.5 };
  assert.equal((await call("POST", "/api/places", {}, office)).statusCode, 401);
  const created = await call("POST", "/api/places", bearer(eva.token), office);
  assert.equal(created.statusCode, 201);
  const { id, radius } = created.json();
  assert.equal(radius, 150);
  const update = { ...office, name: "Büro", radius: 300 };
  assert.equal((await call("PUT", `/api/places/${id}`, bearer(eva.token), update)).json().name, "Büro");
  assert.equal((await call("POST", "/api/places", bearer(eva.token), { ...office, icon: "x" })).statusCode, 400);
  const circle = (await call("GET", "/api/circle", bearer(eva.token))).json();
  assert.equal(circle.members.find((m) => m.id === eva.memberId).avatar, "f3");
  assert.deepEqual(circle.places.map((p) => [p.name, p.radius]), [["Büro", 300]]);
  assert.equal((await call("DELETE", `/api/places/${id}`, bearer(eva.token))).statusCode, 204);
  assert.equal((await call("DELETE", `/api/places/${id}`, bearer(eva.token))).statusCode, 404);
});

test("Anfragebegrenzung beim Beitritt", async () => {
  let status;
  for (let i = 0; i < 11; i++) status = (await call("POST", "/api/join", { "x-forwarded-for": "203.0.113.9" }, { code: "x" })).statusCode;
  assert.equal(status, 429);
});
