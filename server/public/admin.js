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

// The name is drawn into the picture itself, so a copied or saved code still says whom it is for.
async function labelled(qr, name, until) {
  const code = new Image();
  code.src = qr;
  await code.decode();
  const canvas = document.createElement("canvas");
  canvas.width = code.width;
  canvas.height = code.height + 76;
  const draw = canvas.getContext("2d");
  draw.fillStyle = "#fff";
  draw.fillRect(0, 0, canvas.width, canvas.height);
  draw.drawImage(code, 0, 0);
  draw.fillStyle = "#000";
  draw.textAlign = "center";
  const width = canvas.width - 24;
  draw.font = "bold 26px system-ui, sans-serif";
  draw.fillText(`Circle für ${name}`, canvas.width / 2, code.height + 28, width);
  draw.font = "16px system-ui, sans-serif";
  draw.fillText(`Einmal gültig bis ${until}`, canvas.width / 2, code.height + 58, width);
  return canvas.toDataURL("image/png");
}

async function invite(body) {
  const result = await api("/api/admin/invites", { method: "POST", body: JSON.stringify(body) });
  const image = await labelled(result.qr, result.name, when(result.expiresAt));
  $("for").textContent = `Einladung für ${result.name}`;
  $("qr").src = image;
  $("qr").alt = `QR-Code der Einladung für ${result.name}`;
  $("save").href = image;
  $("save").download = `Circle-Einladung ${result.name.replace(/[\\/:*?"<>|]/g, "-")}.png`;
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

function face(member) {
  if (member.avatar && /^[fm][1-9]$/.test(member.avatar)) {
    const image = document.createElement("img");
    image.src = `/admin/avatars/${member.avatar}`;
    image.alt = "";
    image.className = "face";
    return image;
  }
  const initial = text("span", member.name.slice(0, 1).toUpperCase());
  initial.className = "face";
  initial.setAttribute("aria-hidden", "true");
  return initial;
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
        face(member),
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
