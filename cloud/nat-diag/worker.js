// NAT diagnostics inbox on Cloudflare Workers + D1. The car POSTs a diagnostic; the owner (and Claude) read it back.
// Secrets: UPLOAD_KEY (the car sends it), READ_KEY (for reading). Both are long random strings.
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8" } });

const bearer = (request) => (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
const same = (a, b) => a.length === b.length && a.length > 0 &&
  [...a].reduce((d, c, i) => d | (c.charCodeAt(0) ^ b.charCodeAt(i)), 0) === 0;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname === "/diag") {
      if (!same(bearer(request), env.UPLOAD_KEY || "")) return json({ error: "unauthorized" }, 401);
      const text = await request.text();
      if (text.length > 900_000) return json({ error: "too large" }, 413);
      let body;
      try { body = JSON.parse(text); } catch { return json({ error: "invalid json" }, 400); }
      const release = String(body.release || "").slice(0, 60);
      const result = await env.DB.prepare(
        "INSERT INTO diag (created_at, release, device, json, txt) VALUES (?1, ?2, ?3, ?4, ?5)")
        .bind(Date.now(), release, String(body.device || "").slice(0, 80),
              JSON.stringify(body.report ?? null), String(body.txt || "").slice(0, 600_000)).run();
      return json({ ok: true, id: result.meta.last_row_id });
    }
    if (request.method === "GET" && (url.pathname === "/latest" || url.pathname === "/list")) {
      if (!same(url.searchParams.get("key") || bearer(request), env.READ_KEY || "")) return json({ error: "unauthorized" }, 401);
      if (url.pathname === "/list") {
        const rows = await env.DB.prepare("SELECT id, created_at, release, device FROM diag ORDER BY id DESC LIMIT 50").all();
        return json(rows.results);
      }
      const id = url.searchParams.get("id");
      const row = id
        ? await env.DB.prepare("SELECT * FROM diag WHERE id = ?1").bind(id).first()
        : await env.DB.prepare("SELECT * FROM diag ORDER BY id DESC LIMIT 1").first();
      if (!row) return json({ error: "empty" }, 404);
      if (url.searchParams.get("format") === "txt")
        return new Response(row.txt, { headers: { "content-type": "text/plain; charset=utf-8" } });
      return json({ id: row.id, created_at: row.created_at, release: row.release, device: row.device, report: JSON.parse(row.json) });
    }
    return json({ service: "nat-diag" }, 200);
  },
};
