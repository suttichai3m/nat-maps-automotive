const tokenPattern = /^Bearer ([A-Za-z0-9_-]{43})$/;
const codePattern = /^[a-f0-9]{16}$/;
const lifetime = 300000;

export async function pair(request, db, action, admin, digest, json) {
  if (action === "devices" && request.method === "GET") {
    if (!await admin()) return json({error:"Unauthorized"}, 401);
    const {results} = await db.prepare("SELECT device_id,label FROM devices ORDER BY label LIMIT 100").all();
    return json({devices:results});
  }
  if (request.method !== "POST") return json({error:"Method not allowed"}, 405);
  if (action === "approve") {
    if (request.headers.get("Origin") !== new URL(request.url).origin || !await admin())
      return json({error:"Unauthorized"}, 401);
    const code = request.headers.get("X-Pairing-Code");
    const device = request.headers.get("X-Device-ID");
    if (!codePattern.test(code ?? "") || !device || device.length > 128)
      return json({error:"Invalid pairing request"}, 422);
    const approved = await db.prepare(
      "UPDATE device_pairing SET device_id=? WHERE code=? AND expires_ms>? AND device_id IS NULL AND EXISTS(SELECT 1 FROM devices WHERE device_id=?) RETURNING code"
    ).bind(device,code,Date.now(),device).first();
    return approved ? json({approved:true}) : json({error:"Request unavailable"}, 409);
  }
  if (action === "revoke") {
    const bearer = /^Bearer ([A-Za-z0-9_-]{32,128})$/.exec(request.headers.get("Authorization") ?? "");
    if (!bearer) return json({error:"Unauthorized"}, 401);
    await db.prepare("UPDATE device_credentials SET revoked=1 WHERE token_hash=? AND scope='sync'")
      .bind(await digest(bearer[1])).run();
    return json({revoked:true});
  }
  const proof = tokenPattern.exec(request.headers.get("Authorization") ?? "");
  if (!proof) return json({error:"Invalid pairing credential"}, 401);
  const hash = await digest(proof[1]);
  const now = Date.now();
  if (action === "begin") {
    const code = crypto.randomUUID().replaceAll("-", "").slice(0,16);
    const [, inserted] = await db.batch([
      db.prepare("DELETE FROM device_pairing WHERE expires_ms<=?").bind(now),
      db.prepare("INSERT OR IGNORE INTO device_pairing(code,proof_hash,expires_ms) SELECT ?,?,? WHERE NOT EXISTS(SELECT 1 FROM device_credentials WHERE token_hash=?) AND (SELECT COUNT(*) FROM device_pairing)<200").bind(code,hash,now+lifetime,hash)
    ]);
    return inserted.meta.changes === 1 ? json({code,expires_in:300}, 201)
      : json({error:"Pairing unavailable. Try again later."}, 429);
  }
  if (action === "cancel") {
    await db.prepare("DELETE FROM device_pairing WHERE proof_hash=? AND claimed=0").bind(hash).run();
    return json({cancelled:true});
  }
  if (action === "claim") {
    const claimed = await db.prepare(
      "UPDATE device_pairing SET claimed=1 WHERE proof_hash=? AND expires_ms>? AND device_id IS NOT NULL AND claimed=0 RETURNING device_id"
    ).bind(hash,now).first();
    const row = claimed ?? await db.prepare(
      "SELECT device_id, claimed FROM device_pairing WHERE proof_hash=? AND expires_ms>?"
    ).bind(hash,now).first();
    if (!row) return json({error:"Pairing expired or cancelled"}, 410);
    // A retry by the same caller can recover a lost HTTP response without issuing another credential.
    return claimed || row.claimed ? json({device_id:row.device_id}) : json({pending:true}, 202);
  }
  return json({error:"Not found"}, 404);
}
