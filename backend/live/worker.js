// LSN+ live service: one WebSocket per player, so nothing is polled.
// Cloudflare bills 20 incoming messages as one request, and outgoing messages are free.
import { DurableObject } from "cloudflare:workers";

const NAME = /^[A-Za-z0-9_]{1,16}$/;
const PARTY = /^[A-Za-z0-9_-]{3,24}$/;
const BURST = 20; // messages one connection may send per 10 seconds

export class Hub extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sent = new Map();
  }

  async fetch(request) {
    const url = new URL(request.url);
    const name = url.searchParams.get("name") || "";
    const room = roomOf(url.searchParams.get("party"), url.searchParams.get("server"));
    if (!NAME.test(name) || !room) return new Response("bad request", { status: 400 });

    const [client, server] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ name, room, mark: "" });

    const after = Math.max(0, Number(url.searchParams.get("after")) || 0);
    const chat = await this.env.DB.prepare(
      "SELECT id, player_name AS player, body, reply_to AS replyTo FROM " +
      "(SELECT * FROM chat_messages WHERE id > ? ORDER BY id DESC LIMIT 30) ORDER BY id ASC "
    ).bind(after).all();
    send(server, { t: "hello", enemies: await this.enemies(), chat: chat.results });
    this.sendMarks(server, room);
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(socket, data) {
    if (typeof data !== "string" || data.length > 2000 || this.tooFast(socket)) return;
    let message;
    try { message = JSON.parse(data); } catch { return; }
    const me = socket.deserializeAttachment();

    if (message.t === "ping") {
      const { x, y, z } = message;
      const dim = String(message.dim || "").slice(0, 96);
      if (!dim || ![x, y, z].every(Number.isFinite)) return;
      this.room(me.room, socket, { t: "ping", player: me.name, dim, x, y, z });
    } else if (message.t === "mark") {
      const target = NAME.test(message.target || "") ? message.target : "";
      socket.serializeAttachment({ ...me, mark: target });
      this.room(me.room, socket, { t: "mark", player: me.name, target });
    } else if (message.t === "join") {
      const room = roomOf(message.party, message.server);
      if (!room || room === me.room) return;
      if (me.mark) this.room(me.room, socket, { t: "mark", player: me.name, target: "" });
      socket.serializeAttachment({ ...me, room, mark: "" });
      this.sendMarks(socket, room);
    } else if (message.t === "enemy") {
      await this.changeEnemy(socket, me, message);
    } else if (message.t === "chat") {
      await this.chat(me, message);
    }
  }

  webSocketClose(socket) { this.gone(socket); }
  webSocketError(socket) { this.gone(socket); }

  gone(socket) {
    const me = socket.deserializeAttachment();
    this.sent.delete(socket);
    if (me?.mark) this.room(me.room, socket, { t: "mark", player: me.name, target: "" });
  }

  async changeEnemy(socket, me, { action, name }) {
    if (!NAME.test(name || "") || !["add", "remove"].includes(action)) return;
    const statement = action === "add"
      ? this.env.DB.prepare(
          "INSERT INTO enemies (player_name, updated_by, updated_at) VALUES (?, ?, ?) " +
      "ON CONFLICT(player_name) DO UPDATE SET updated_by = excluded.updated_by, updated_at = excluded.updated_at "
        ).bind(name, me.name, Math.floor(Date.now() / 1000))
      : this.env.DB.prepare("DELETE FROM enemies WHERE player_name = ? COLLATE NOCASE").bind(name);
    const result = await statement.run();
    send(socket, { t: "saved", action, name });
    // Nobody else needs to hear about a change that changed nothing.
    if (action === "remove" && !result.meta.changes) return;
    const list = JSON.stringify({ t: "enemies", enemies: await this.enemies() });
    for (const other of this.ctx.getWebSockets()) sendText(other, list);
  }

  async chat(me, message) {
    const body = String(message.body || "").trim();
    if (!body || body.length > 500) return;
    const replyTo = Number.isInteger(message.replyTo) && message.replyTo > 0 ? message.replyTo : null;
    const row = await this.env.DB.prepare(
      "INSERT INTO chat_messages (player_uuid, player_name, body, reply_to, created_at) " +
      "VALUES (?, ?, ?, ?, ?) RETURNING id "
    ).bind(String(message.uuid || "unknown").slice(0, 64), me.name, body, replyTo, Math.floor(Date.now() / 1000)).first();
    const text = JSON.stringify({ t: "chat", chat: [{ id: row.id, player: me.name, body, replyTo }] });
    for (const socket of this.ctx.getWebSockets()) sendText(socket, text);
  }

  async enemies() {
    const result = await this.env.DB.prepare("SELECT player_name FROM enemies ORDER BY player_name COLLATE NOCASE").all();
    return result.results.map(row => row.player_name);
  }

  room(room, from, message) {
    const text = JSON.stringify(message);
    for (const socket of this.ctx.getWebSockets()) {
      if (socket !== from && socket.deserializeAttachment()?.room === room) sendText(socket, text);
    }
  }

  sendMarks(to, room) {
    for (const socket of this.ctx.getWebSockets()) {
      const other = socket.deserializeAttachment();
      if (socket !== to && other?.room === room && other.mark) send(to, { t: "mark", player: other.name, target: other.mark });
    }
  }

  tooFast(socket) {
    const now = Date.now();
    let window = this.sent.get(socket);
    if (!window || now - window.start > 10000) this.sent.set(socket, window = { start: now, count: 0 });
    return ++window.count > BURST;
  }
}

function roomOf(party, server) {
  server = String(server || "").slice(0, 128);
  return PARTY.test(party || "") && server ? party.toLowerCase() + ":" + server : "";
}

function send(socket, message) { sendText(socket, JSON.stringify(message)); }
function sendText(socket, text) {
  try { socket.send(text); } catch { /* closing */ }
}

export default {
  fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/health") return Response.json({ ok: true, service: "lsnplus-live" });
    if (url.pathname !== "/ws" || request.headers.get("Upgrade") !== "websocket") {
      return new Response("not found", { status: 404 });
    }
    return env.HUB.getByName("global").fetch(request);
  },
};
