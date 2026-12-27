// Rate party server: party finder (/rpf) and corpse waypoints shared inside a mineshaft.
// One Durable Object holds every connection. Nothing is written to disk: a party lives as long as its leader is connected.
import { DurableObject } from "cloudflare:workers";

const CATEGORIES = ["diana", "fishing", "mineshaft", "mining", "slayer", "other"];
const CORPSES = ["LAPIS", "UMBER", "TUNGSTEN", "VANGUARD"];
const REQUEST_COOLDOWN = 20_000, BURST = 30, BURST_MS = 10_000, MAX_PER_IP = 6, HELLO_MS = 60_000;

const text = (v, max) => String(v ?? "").replace(/§./g, "").replace(/[\u0000-\u001f\u007f-\u009f\u200b-\u200f\u2028-\u202f\ue000-\uf8ff§]/g, "").trim().slice(0, max);
const int = (v, min, max) => Math.min(max, Math.max(min, Math.round(Number(v)) || 0));
const plain = (id) => String(id ?? "").replace(/-/g, "").toLowerCase();

export default {
  async fetch(request, env) {
    if (request.headers.get("Upgrade") !== "websocket") return new Response("Rate party server is running.\n");
    return env.HUB.get(env.HUB.idFromName("hub")).fetch(request);
  },
};

export class Hub extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.recent = new Map(); // socket id -> message times (losing it on hibernation is fine)
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  async fetch(request) {
    const ip = request.headers.get("CF-Connecting-IP") ?? "local";
    const now = Date.now();
    let same = 0;
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment();
      if (!a.uuid && now - a.at > HELLO_MS) s.close(4008, "no hello");
      else if (a.ip === ip) same++;
    }
    if (same >= MAX_PER_IP) return new Response("Too many connections", { status: 429 });
    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server);
    const nonce = crypto.randomUUID().replace(/-/g, "");
    server.serializeAttachment({ id: crypto.randomUUID(), ip, nonce, at: now });
    this.send(server, { t: "challenge", id: nonce });
    return new Response(null, { status: 101, webSocket: client });
  }

  send(ws, data) {
    try { ws.send(JSON.stringify(data)); } catch { /* already closed */ }
  }

  all() {
    return this.ctx.getWebSockets().filter((s) => s.readyState === 1).map((ws) => ({ ws, a: ws.deserializeAttachment() }));
  }

  find(uuid) {
    return this.all().find((s) => s.a.uuid === plain(uuid));
  }

  parties() {
    return this.all().filter((s) => s.a.uuid && s.a.party)
      .map(({ a }) => ({ ...a.party, leader: a.name, uuid: a.uuid, verified: a.verified }))
      .sort((x, y) => y.since - x.since);
  }

  publish() {
    const msg = { t: "parties", list: this.parties() };
    for (const { ws, a } of this.all()) if (a.sub) this.send(ws, msg);
  }

  async webSocketMessage(ws, raw) {
    const a = ws.deserializeAttachment();
    const now = Date.now();
    const times = (this.recent.get(a.id) ?? []).filter((t) => now - t < BURST_MS);
    times.push(now);
    this.recent.set(a.id, times);
    if (times.length > BURST || typeof raw !== "string" || raw.length > 2000) return ws.close(4009, "too many messages");
    let m;
    try { m = JSON.parse(raw); } catch { return; }
    if (!m || typeof m !== "object") return;
    if (m.t === "hello") return a.uuid ? undefined : this.hello(ws, a, m);
    if (!a.uuid) return this.send(ws, { t: "error", code: "hello" });
    const save = () => ws.serializeAttachment(a);
    switch (m.t) {
      case "list": {
        a.sub = m.on !== false;
        save();
        if (a.sub) this.send(ws, { t: "parties", list: this.parties() });
        break;
      }
      case "create": {
        if (!CATEGORIES.includes(m.cat)) return this.send(ws, { t: "error", code: "category" });
        const max = int(m.max, 2, 30);
        a.party = {
          cat: m.cat, place: text(m.place, 24), note: text(m.note, 60), max, members: int(m.members, 1, max),
          level: int(m.level, 0, 1000), stat: int(m.stat, 0, 1e9), since: a.party?.cat === m.cat ? a.party.since : now,
        };
        save();
        this.send(ws, { t: "listed", party: a.party });
        this.publish();
        break;
      }
      case "members": {
        if (!a.party) return;
        const n = int(m.n, 1, a.party.max);
        if (n === a.party.members) return;
        a.party.members = n;
        save();
        this.publish();
        break;
      }
      case "remove": {
        if (!a.party) return;
        delete a.party;
        save();
        this.publish();
        break;
      }
      case "request": {
        const to = this.find(m.to);
        if (!to?.a.party || to.a.uuid === a.uuid) return this.send(ws, { t: "error", code: "gone" });
        if (to.a.party.members >= to.a.party.max) return this.send(ws, { t: "error", code: "full" });
        const asked = Object.fromEntries(Object.entries(a.asked ?? {}).filter(([, t]) => now - t < 180_000));
        if (now - (asked[to.a.uuid] ?? 0) < REQUEST_COOLDOWN) return this.send(ws, { t: "error", code: "wait" });
        if (Object.keys(asked).length >= 8) return this.send(ws, { t: "error", code: "wait" });
        asked[to.a.uuid] = now;
        a.asked = asked;
        save();
        this.send(to.ws, { t: "request", name: a.name, uuid: a.uuid, verified: a.verified, level: int(m.level, 0, 1000), stat: int(m.stat, 0, 1e9), info: text(m.info, 60) });
        this.send(ws, { t: "sent", leader: to.a.name });
        break;
      }
      case "answer": { // only to a player who asked this leader
        const to = this.find(m.to);
        if (!to?.a.asked?.[a.uuid]) return;
        delete to.a.asked[a.uuid];
        to.ws.serializeAttachment(to.a);
        this.send(to.ws, { t: "answer", leader: a.name, ok: m.ok === true });
        break;
      }
      case "room": { // everybody in the same mineshaft is on the same Hypixel server
        a.room = text(m.id, 24) || undefined;
        a.found = [];
        save();
        if (a.room) for (const o of this.all()) if (o.a.id !== a.id && o.a.room === a.room) for (const c of o.a.found ?? []) this.send(ws, { t: "corpse", name: o.a.name, ...c });
        break;
      }
      case "corpse": {
        if (!a.room || !CORPSES.includes(m.type)) return;
        const c = { type: m.type, x: int(m.x, -1000, 1000), y: int(m.y, -64, 320), z: int(m.z, -1000, 1000) };
        const near = (o) => Math.abs(o.x - c.x) + Math.abs(o.y - c.y) + Math.abs(o.z - c.z) <= 6;
        if ((a.found ?? []).some(near)) return;
        a.found = [...(a.found ?? []), c].slice(-12);
        save();
        for (const o of this.all()) if (o.a.id !== a.id && o.a.room === a.room) this.send(o.ws, { t: "corpse", name: a.name, ...c });
        break;
      }
    }
  }

  // The player proves who they are the way every Minecraft server checks it: only Mojang sees their token, never this server.
  async hello(ws, a, m) {
    const name = String(m.name ?? "");
    if (!/^\w{1,16}$/.test(name)) return ws.close(4001, "bad name");
    let who = null, reached = false;
    try {
      const base = this.env.SESSION_URL || "https://sessionserver.mojang.com";
      const r = await fetch(`${base}/session/minecraft/hasJoined?username=${name}&serverId=${a.nonce}`);
      if (r.status === 200) {
        const j = await r.json();
        who = { name: j.name, uuid: plain(j.id) };
      }
      reached = r.status === 200 || r.status === 204;
    } catch { /* Mojang is down */ }
    if (!who && !reached && this.env.STRICT !== "1" && /^[0-9a-f]{32}$/.test(plain(m.uuid))) who = { name, uuid: plain(m.uuid), guess: true };
    if (!who) return ws.close(4003, "not verified");
    for (const o of this.all()) {
      if (o.a.id === a.id || o.a.uuid !== who.uuid) continue;
      if (who.guess && o.a.verified) return ws.close(4003, "not verified"); // never replaces the real player
      o.ws.close(4010, "connected elsewhere");
    }
    Object.assign(a, { name: who.name, uuid: who.uuid, verified: !who.guess });
    delete a.nonce;
    ws.serializeAttachment(a);
    this.send(ws, { t: "ready", name: a.name, verified: a.verified });
  }

  webSocketClose(ws) {
    this.gone(ws);
  }

  webSocketError(ws) {
    this.gone(ws);
  }

  gone(ws) {
    const a = ws.deserializeAttachment();
    this.recent.delete(a?.id);
    try { ws.close(); } catch { /* already closed */ }
    if (a?.party) this.publish();
  }
}
