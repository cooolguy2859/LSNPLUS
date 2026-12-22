export interface Env {
  DB: D1Database;
}

const headers = {
  "content-type": "application/json; charset=utf-8",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, OPTIONS",
  "access-control-allow-headers": "content-type, x-lsn-client",
  "cache-control": "no-store",
};

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), { status, headers });
}

function validPlayerName(value: unknown): value is string {
  return typeof value === "string" && /^[A-Za-z0-9_]{1,16}$/.test(value);
}

async function rateLimit(request: Request, env: Env): Promise<boolean> {
  const key = (request.headers.get("x-lsn-client") || "anonymous").slice(0, 80);
  const now = Math.floor(Date.now() / 1000);
  const windowStart = now - (now % 60);
  const row = await env.DB.prepare(
    `INSERT INTO request_limits (client_key, window_start, request_count)
     VALUES (?, ?, 1)
     ON CONFLICT(client_key) DO UPDATE SET
       request_count = CASE WHEN request_limits.window_start = excluded.window_start
         THEN request_limits.request_count + 1 ELSE 1 END,
       window_start = excluded.window_start
     RETURNING request_count`
  ).bind(key, windowStart).first<{ request_count: number }>();
  return (row?.request_count ?? 999) <= 60;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers });
    const url = new URL(request.url);

    if (url.pathname === "/api/v1/health" && request.method === "GET") {
      return json({ ok: true, service: "lsnplus-community" });
    }

    if (!["GET", "POST"].includes(request.method)) return json({ error: "method_not_allowed" }, 405);
    if (!(await rateLimit(request, env))) return json({ error: "rate_limited" }, 429);

    if (url.pathname === "/api/v1/chat" && request.method === "GET") {
      const after = Math.max(0, Number(url.searchParams.get("after") || 0));
      const limit = Math.min(50, Math.max(1, Number(url.searchParams.get("limit") || 30)));
      const result = await env.DB.prepare(
        `SELECT id, player_name AS playerName, body, reply_to AS replyTo, created_at AS createdAt
         FROM chat_messages WHERE id > ? ORDER BY id ASC LIMIT ?`
      ).bind(after, limit).all();
      return json({ messages: result.results });
    }

    if (url.pathname === "/api/v1/chat" && request.method === "POST") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const playerUuid = typeof body.playerUuid === "string" ? body.playerUuid.slice(0, 64) : "";
      const playerName = body.playerName;
      const message = typeof body.body === "string" ? body.body.trim() : "";
      const replyTo = Number.isInteger(body.replyTo) && body.replyTo > 0 ? body.replyTo : null;
      if (!playerUuid || !validPlayerName(playerName) || message.length < 1 || message.length > 500) {
        return json({ error: "invalid_message" }, 400);
      }
      const createdAt = Math.floor(Date.now() / 1000);
      const result = await env.DB.prepare(
        `INSERT INTO chat_messages (player_uuid, player_name, body, reply_to, created_at)
         VALUES (?, ?, ?, ?, ?) RETURNING id`
      ).bind(playerUuid, playerName, message, replyTo, createdAt).first<{ id: number }>();
      return json({ ok: true, id: result?.id ?? null }, 201);
    }

    if (url.pathname === "/api/v1/enemies" && request.method === "GET") {
      const result = await env.DB.prepare(
        "SELECT player_name FROM enemies ORDER BY player_name COLLATE NOCASE"
      ).all<{ player_name: string }>();
      return json({ enemies: result.results.map(row => row.player_name) });
    }

    if (url.pathname === "/api/v1/enemies" && request.method === "POST") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const action = body.action;
      const playerName = body.playerName;
      const updatedBy = typeof body.playerUuid === "string" ? body.playerUuid.slice(0, 64) : "";
      if (!validPlayerName(playerName) || !updatedBy || !["add", "remove"].includes(action)) {
        return json({ error: "invalid_enemy_update" }, 400);
      }
      const now = Math.floor(Date.now() / 1000);
      if (action === "add") {
        await env.DB.prepare(
          `INSERT INTO enemies (player_name, updated_by, updated_at) VALUES (?, ?, ?)
           ON CONFLICT(player_name) DO UPDATE SET updated_by = excluded.updated_by, updated_at = excluded.updated_at`
        ).bind(playerName, updatedBy, now).run();
      } else {
        await env.DB.prepare("DELETE FROM enemies WHERE player_name = ? COLLATE NOCASE").bind(playerName).run();
      }
      return json({ ok: true, action, playerName });
    }

    return json({ error: "not_found" }, 404);
  },
};
