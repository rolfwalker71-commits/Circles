const $ = (id) => document.getElementById(id);
const format = new Intl.DateTimeFormat("de-CH", {
  day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
  timeZone: "Europe/Zurich",
});
const when = (value) => (value ? format.format(new Date(value)).replace(",", "") : "noch nie");

async function api(path, options = {}) {
  if (options.body) options.headers = { "Content-Type": "application/json" };
  const response = await fetch(path, options);
  if (!response.ok) throw new Error((await response.json().catch(() => ({}))).error || `Fehler ${response.status}`);
  return response.status === 204 ? null : response.json();
}

async function run(action) {
  $("error").textContent = "";
  try {
    await action();
  } catch (error) {
    $("error").textContent = error.message;
  }
}

async function invite(body) {
  const result = await api("/api/admin/invites", { method: "POST", body: JSON.stringify(body) });
  $("qr").src = result.qr;
  $("link").textContent = result.link;
  $("expires").textContent = `Einmal gültig bis ${when(result.expiresAt)}`;
  $("invite").hidden = false;
  $("invite").scrollIntoView();
}

function button(label, action) {
  const element = document.createElement("button");
  element.type = "button";
  element.textContent = label;
  element.onclick = () => run(action);
  return element;
}

function text(tag, value) {
  const element = document.createElement(tag);
  element.textContent = value;
  return element;
}

async function load() {
  const { members } = await api("/api/admin/members");
  $("members").replaceChildren(
    ...members.map((member) => {
      const item = document.createElement("li");
      item.append(
        text("strong", member.name),
        ` (${member.role === "admin" ? "Verwalter" : "Mitglied"}) `,
        button("Neues Gerät", () => invite({ memberId: member.id })),
        " ",
        button("Entfernen", async () => {
          if (!confirm(`${member.name} samt Verlauf löschen?`)) return;
          await api(`/api/admin/members/${member.id}`, { method: "DELETE" });
          await load();
        }),
      );
      for (const device of member.devices) {
        const line = text("small", `${device.model || "Gerät"}, zuletzt ${when(device.lastSeenAt)} `);
        line.append(
          button("Sperren", async () => {
            if (!confirm("Dieses Gerät sperren? Sein Verlauf wird gelöscht.")) return;
            await api(`/api/admin/devices/${device.id}`, { method: "DELETE" });
            await load();
          }),
        );
        item.append(line);
      }
      return item;
    }),
  );
}

$("form").onsubmit = (event) => {
  event.preventDefault();
  run(async () => {
    await invite({ name: $("name").value, role: $("role").value });
    $("name").value = "";
  });
};
run(load);
setInterval(() => run(load), 30_000);
