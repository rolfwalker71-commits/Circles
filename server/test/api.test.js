// Braucht eine leere PostgreSQL-Datenbank (PGHOST, PGUSER, PGDATABASE …).
import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import WebSocket from "ws";
import { buildApp } from "../dist/app.js";
import { deleteExpired, migrate, pool } from "../dist/db.js";
import { segments } from "../dist/history.js";

const config = {
  port: 0, adminPassword: "test-passwort-lang", publicUrl: "https://circle.test",
  circleName: "Testfamilie", retentionDays: 30, inviteHours: 24,
};
const admin = { authorization: `Basic ${Buffer.from(`admin:${config.adminPassword}`).toString("base64")}` };
const bearer = (token) => ({ authorization: `Bearer ${token}` });
let app;
let base;
const pushed = [];

before(async () => {
  await migrate(config.circleName);
  await migrate(config.circleName); // zweiter Start darf nichts ändern
  app = await buildApp(config, async (tokens) => {
    pushed.push(...tokens);
    return tokens.filter((t) => t === "tot");
  });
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
  const picture = await call("GET", "/admin/avatars/f1", admin);
  assert.equal(picture.statusCode, 200);
  assert.equal(picture.headers["content-type"], "image/webp");
  assert.equal((await call("GET", "/admin/avatars/f1")).statusCode, 401);
  assert.equal((await call("GET", "/admin/avatars/f9", admin)).statusCode, 404);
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
  assert.equal(invite.name, "Dora");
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

test("Ankunft, Abfahrt, SOS, Akku, Pause", async () => {
  const finn = await join("Finn");
  const gina = await join("Gina");
  const place = (await call("POST", "/api/places", bearer(finn.token), { name: "Schule", icon: "school", lat: 46.95, lon: 7.44 })).json();
  const watch = { watch: [{ memberId: gina.memberId, arrival: true, departure: true }, { memberId: finn.memberId, arrival: true, departure: true }] };
  assert.equal((await call("PUT", `/api/places/${place.id}/subscriptions`, bearer(finn.token), watch)).statusCode, 204);
  const circle = (await call("GET", "/api/circle", bearer(finn.token))).json();
  assert.deepEqual(circle.subscriptions.map((s) => s.memberId), [gina.memberId], "nie sich selbst");
  assert.equal((await call("PUT", "/api/me/push", bearer(finn.token), { token: "finns-handy" })).statusCode, 204);

  let offset = -100;
  const at = (lat, extra = {}) =>
    call("POST", "/api/positions", bearer(gina.token), { positions: [{ ...position(offset++), lat, lon: 7.44, ...extra }] });
  const events = async (after = 0) => (await call("GET", `/api/events?after=${after}`, bearer(finn.token))).json().events;

  await at(46.96); // weit weg
  await at(46.95); // angekommen
  await at(46.9516, { accuracy: 60 }); // 180 m, ungenau: kein Weggehen
  await at(46.96); // weg
  await at(46.96, { battery: 10 });
  await at(46.96, { battery: 9 }); // nur eine Warnung
  let list = await events();
  assert.deepEqual(list.map((e) => e.kind), ["arrival", "departure", "battery"]);
  assert.equal(list[0].placeName, "Schule");
  assert.equal(list[0].memberName, "Gina");
  await new Promise((resolve) => setTimeout(resolve, 100));
  assert.ok(pushed.includes("finns-handy"));
  assert.deepEqual((await call("GET", "/api/events", bearer(gina.token))).json().events, []);

  assert.equal((await call("POST", "/api/events", bearer(gina.token), { kind: "sos" })).statusCode, 201);
  assert.equal((await call("POST", "/api/events", bearer(gina.token), { kind: "arrival" })).statusCode, 400);
  list = await events(list.at(-1).id);
  assert.deepEqual(list.map((e) => e.kind), ["sos"]);

  const paused = (await call("PUT", "/api/me/pause", bearer(gina.token), { minutes: 60 })).json();
  assert.ok(paused.pausedUntil);
  const during = (await call("POST", "/api/positions", bearer(gina.token), { positions: [position(5)] })).json();
  assert.equal(during.stored, 0);
  assert.ok(during.pausedUntil);
  const seen = (await call("GET", "/api/circle", bearer(finn.token))).json().members.find((m) => m.id === gina.memberId);
  assert.ok(seen.pausedUntil);
  assert.equal((await call("PUT", "/api/me/pause", bearer(gina.token), { minutes: 0 })).json().pausedUntil, null);
});

test("Anfragebegrenzung beim Beitritt", async () => {
  let status;
  for (let i = 0; i < 11; i++) status = (await call("POST", "/api/join", { "x-forwarded-for": "203.0.113.9" }, { code: "x" })).statusCode;
  assert.equal(status, 429);
});

test("Verlauf: Aufenthalte und Wege", async () => {
  const start = Date.now() - 3 * 3_600_000;
  const at = (minute, lat, lon = 7.0, accuracy = 10) => ({ time: new Date(start + minute * 60_000), lat, lon, accuracy });
  const list = segments([
    at(0, 46.0), at(5, 46.0001), at(15, 46.0), // stay
    at(16, 46.004), at(17, 46.008), at(18, 46.012), // trip
    at(19, 46.016), at(60, 46.0161), // rarely reporting while still
    at(61, 47, 8, 900), // far too inaccurate
  ]);
  assert.deepEqual(list.map((s) => s.type), ["stay", "trip", "stay"]);
  assert.ok(list[1].metres > 1500 && list[1].metres < 2000, String(list[1].metres));
  assert.deepEqual(segments([]), []);
  assert.deepEqual(segments([at(0, 46), at(1, 46.0001)]), []);
});

test("Verlauf, Ereignisort und Ortung auf Abruf", async () => {
  const hans = await join("Hans");
  const ida = await join("Ida");
  await call("POST", "/api/positions", bearer(ida.token), { positions: [position(-1200), position(-600), position(-1)] });
  const from = new Date(Date.now() - 3_600_000).toISOString();
  const to = new Date(Date.now() + 60_000).toISOString();
  const url = `/api/members/${ida.memberId}/history?from=${from}&to=${to}`;
  assert.equal((await call("GET", url)).statusCode, 401);
  const history = (await call("GET", url, bearer(hans.token))).json();
  assert.deepEqual(history.segments.map((s) => s.type), ["stay"]);
  assert.equal((await call("GET", `/api/members/999999/history?from=${from}&to=${to}`, bearer(hans.token))).statusCode, 404);
  assert.equal((await call("GET", `/api/members/${ida.memberId}/history?from=${to}&to=${from}`, bearer(hans.token))).statusCode, 400);

  const latest = async () => (await call("GET", "/api/events", bearer(hans.token))).json().events.at(-1);
  await call("POST", "/api/events", bearer(ida.token), { kind: "checkin" });
  assert.equal((await latest()).lat, 47.3769, "latest stored position");
  await call("POST", "/api/events", bearer(ida.token), { kind: "sos", position: { lat: 46.5, lon: 7.5, accuracy: 5 } });
  assert.equal((await latest()).lat, 46.5);

  await call("PUT", "/api/me/push", bearer(ida.token), { token: "ida-token" });
  pushed.length = 0;
  assert.deepEqual((await call("POST", `/api/members/${ida.memberId}/locate`, bearer(hans.token))).json(), { woken: 1 });
  assert.deepEqual(pushed, ["ida-token"]);
  await call("PUT", "/api/me/pause", bearer(ida.token), { minutes: 60 });
  assert.equal((await call("POST", `/api/members/${ida.memberId}/locate`, bearer(hans.token))).statusCode, 409);
  await call("POST", "/api/events", bearer(ida.token), { kind: "checkin" });
  assert.equal((await latest()).lat, null, "no location while paused");

  // Unterwegs melden
  await call("PUT", "/api/me/pause", bearer(ida.token), { minutes: 0 });
  const members = async () => (await call("GET", "/api/circle", bearer(hans.token))).json().members;
  const idaTrip = async () => (await members()).find((m) => m.id === ida.memberId).trip;
  assert.equal((await call("PUT", "/api/me/trip", bearer(ida.token), { to: "", minutes: 20 })).statusCode, 400);
  assert.equal((await call("PUT", "/api/me/trip", bearer(ida.token), { to: "Zuhause", minutes: 0 })).statusCode, 400);
  assert.equal((await call("PUT", "/api/me/trip", {}, { to: "Zuhause", minutes: 20 })).statusCode, 401);
  const started = await call("PUT", "/api/me/trip", bearer(ida.token), { to: "Zuhause", minutes: 20 });
  assert.equal(started.statusCode, 201);
  assert.ok(started.json().informed >= 1);
  const trip = await idaTrip();
  assert.equal(trip.to, "Zuhause");
  const minutes = (Date.parse(trip.eta) - Date.now()) / 60_000;
  assert.ok(minutes > 19 && minutes < 21, String(minutes));
  const event = (await call("GET", "/api/events", bearer(hans.token))).json().events.at(-1);
  assert.equal(event.kind, "trip");
  assert.equal(event.placeName, "Zuhause");
  assert.ok(event.eta);
  // The person causing the news is not told about it.
  assert.ok(!(await call("GET", "/api/events", bearer(ida.token))).json().events.some((e) => e.kind === "trip"));
  await call("POST", "/api/events", bearer(ida.token), { kind: "checkin" });
  assert.equal(await idaTrip(), null, "arriving safely ends the trip");
  await call("PUT", "/api/me/trip", bearer(ida.token), { to: "Arbeit", minutes: 5 });
  assert.equal((await call("DELETE", "/api/me/trip", bearer(ida.token))).statusCode, 204);
  assert.equal(await idaTrip(), null);
});
