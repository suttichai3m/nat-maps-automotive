import { pair } from "./pairing.mjs";
import { page, script, style } from "./admin.mjs";
const pkg = "app.morphe.android.apps.maps.automotive";
const hash = /^[a-f0-9]{64}$/;
const idPattern = /^[a-f0-9-]{36}$/;
const headers = {"Cache-Control":"no-store","X-Content-Type-Options":"nosniff"};
const json = (value,status=200)=>Response.json(value,{status,headers});
const maxSize = 256 * 1024 * 1024;

async function authorized(request, secret) {
  const bearer=request.headers.get("Authorization") || "";
  if(typeof secret!=="string" || secret.length<32 || bearer.length>512)return false;
  const encode=new TextEncoder();
  const left=await crypto.subtle.digest("SHA-256",encode.encode(bearer));
  const right=await crypto.subtle.digest("SHA-256",encode.encode("Bearer "+secret));
  const a=new Uint8Array(left),b=new Uint8Array(right);
  return a.reduce((diff,x,i)=>diff|(x^b[i]),0)===0;
}

async function vehicle(request,db){
  const token=/^Bearer ([A-Za-z0-9_-]{32,128})$/.exec(request.headers.get("Authorization")||"");
  if(!token)return false;
  const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(token[1]));
  const value=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,"0")).join("");
  return !!await db.prepare("SELECT device_id FROM device_credentials WHERE token_hash=? AND revoked=0 AND scope='sync'").bind(value).first();
}

const sessionCookie="__Host-nat-ota";
const sessionAge=8*3600;
const cookieOptions="; Path=/; Secure; HttpOnly; SameSite=Strict";
async function digest(value){
  return Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value))),b=>b.toString(16).padStart(2,"0")).join("");
}
function sessionToken(request){
  return /(?:^|;\s*)__Host-nat-ota=([a-f0-9]{64})(?:;|$)/.exec(request.headers.get("Cookie")||"")?.[1];
}
async function adminAuthorized(request,env){
  if(await authorized(request,env.OTA_ADMIN_TOKEN))return true;
  const token=sessionToken(request);
  if(!token)return false;
  if(request.method!=="GET"&&request.headers.get("Origin")!==new URL(request.url).origin)return false;
  return !!await env.DB.prepare("SELECT 1 FROM ota_admin_sessions WHERE token_hash=? AND expires_ms>?").bind(await digest(token),Date.now()).first();
}
async function session(request,env){
  if(request.headers.get("Origin")!==new URL(request.url).origin)return json({error:"Origin denied"},403);
  if(request.method==="POST"){
    if(!await authorized(request,env.OTA_ADMIN_TOKEN))return json({error:"Unauthorized"},401);
    const now=Date.now(),token=crypto.randomUUID().replaceAll("-","")+crypto.randomUUID().replaceAll("-","");
    await env.DB.batch([env.DB.prepare("DELETE FROM ota_admin_sessions WHERE expires_ms<=?").bind(now),
      env.DB.prepare("INSERT INTO ota_admin_sessions VALUES (?,?)").bind(await digest(token),now+sessionAge*1000)]);
    return Response.json({ok:true},{headers:{...headers,"Set-Cookie":sessionCookie+"="+token+cookieOptions+"; Max-Age="+sessionAge}});
  }
  if(request.method==="DELETE"){
    const token=sessionToken(request);
    if(token)await env.DB.prepare("DELETE FROM ota_admin_sessions WHERE token_hash=?").bind(await digest(token)).run();
    return Response.json({ok:true},{headers:{...headers,"Set-Cookie":sessionCookie+"="+cookieOptions+"; Max-Age=0"}});
  }
  return json({error:"Method not allowed"},405);
}

async function report(url,db){
  const device=url.searchParams.get("device"),from=url.searchParams.get("from"),to=url.searchParams.get("to");
  const date=v=>typeof v==="string"&&/^\d{4}-\d{2}-\d{2}$/.test(v)&&Number.isFinite(Date.parse(v))&&new Date(v).toISOString().slice(0,10)===v;
  if(!device||device.length>128||!date(from)||!date(to)||from>to||Date.parse(to)-Date.parse(from)>366*86400000)
    return json({error:"Invalid device or date range"},422);
  const kind=url.searchParams.get("kind");
  const sql={
    daily:"SELECT driving_date,total_distance_km,net_energy_kwh,estimated_energy_cost_thb,charging_cost_thb,driving_duration_seconds,trip_count FROM daily_driving WHERE device_id=? AND driving_date BETWEEN ? AND ? ORDER BY driving_date",
    thermal:"SELECT day,COUNT(*) samples,AVG(average_c) average_c,MIN(lowest_c) lowest_c,MAX(highest_c) highest_c FROM thermal_samples WHERE device_id=? AND day BETWEEN ? AND ? GROUP BY day ORDER BY day",
    trips:"SELECT session_id,start_time,end_time,distance_km,net_energy_kwh,estimated_cost_thb,data_quality FROM driving_sessions WHERE device_id=? AND start_time>=? AND start_time<? ORDER BY start_time LIMIT 1001",
    charging:"SELECT charging_id,start_time,end_time,station_name,charging_provider,battery_start,battery_end,energy_added_kwh,electricity_price,total_cost_thb,CASE WHEN data_source='manual_bms_delta' THEN ROUND(energy_added_kwh*electricity_price,2) END AS estimated_cost_thb,data_source FROM charging_sessions WHERE device_id=? AND start_time>=? AND start_time<? ORDER BY start_time LIMIT 1001",
  }[kind];
  if(typeof sql!=="string")return json({error:"Unknown report"},422);
  const sessions=kind==="trips"||kind==="charging";
  const args=sessions?[new Date(Date.parse(from)-25200000).toISOString(),new Date(Date.parse(to)+61200000).toISOString()]:[from,to];
  const {results}=await db.prepare(sql).bind(device,...args).all();
  return json({rows:results.slice(0,1000),truncated:results.length>1000});
}

async function route(request,env) {
  const url=new URL(request.url), method=request.method, path=url.pathname;
  if(path.startsWith("/pair/"))return pair(request,env.DB,path.slice(6),()=>adminAuthorized(request,env),digest,json);
  if(path==="/session")return session(request,env);
  if(path==="/reports"&&method==="GET"){
    if(!await adminAuthorized(request,env))return json({error:"Unauthorized"},401);
    return report(url,env.DB);
  }
  if(path==="/admin"&&method==="GET")return new Response(page,{headers:{...headers,"Content-Type":"text/html; charset=utf-8","Content-Security-Policy":"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"}});
  if(path==="/admin.css"&&method==="GET")return new Response(style,{headers:{...headers,"Content-Type":"text/css; charset=utf-8"}});
  if(path==="/admin.js"&&method==="GET")return new Response(script,{headers:{...headers,"Content-Type":"text/javascript; charset=utf-8"}});
  if(path==="/v1/apk"&&method==="GET"){
    if(!await vehicle(request,env.DB))return json({error:"Unauthorized"},401);
    const row=await env.DB.prepare("SELECT * FROM ota_releases WHERE published=1 AND sha256 IS NOT NULL ORDER BY version_code DESC LIMIT 1").first();
    if(!row)return new Response(null,{status:204,headers});
    return json({version:row.version,version_code:row.version_code,sha256:row.sha256,size:row.size,min_sdk:row.min_sdk,notes:row.notes,published_ms:row.published_ms,url:url.origin+"/download/"+row.id});
  }
  if(path==="/overview"&&method==="GET"){
    if(!await adminAuthorized(request,env))return json({error:"Unauthorized"},401);
    const devices=await env.DB.prepare("SELECT device_id,label FROM devices ORDER BY label,device_id LIMIT 100").all();
    const selected=url.searchParams.get("device");
    const device=selected?devices.results.find(row=>row.device_id===selected):devices.results.length===1?devices.results[0]:null;
    const now=Date.now(),today=new Date(now+7*3600000).toISOString().slice(0,10);
    if(!device)return json({devices:devices.results,device:null,now});
    const queries=[
      ["SELECT sampled_ms,soc,speed_kmh,odometer_km,nat_release,version_code,sdk_range_km,arrival_soc,nat_range_km,learned_consumption,range_confidence FROM latest_vehicle WHERE device_id=?",device.device_id],
      ["SELECT total_distance_km,net_energy_kwh,estimated_energy_cost_thb,updated_at FROM daily_driving WHERE device_id=? AND driving_date=?",device.device_id,today],
      ["SELECT SUM(total_distance_km) distance,SUM(estimated_energy_cost_thb) cost FROM daily_driving WHERE device_id=? AND driving_date BETWEEN ? AND ?",device.device_id,today.slice(0,7)+"-01",today],
      ["SELECT sampled_ms,average_c,highest_c,lowest_c FROM thermal_samples WHERE device_id=? ORDER BY sampled_ms DESC LIMIT 1",device.device_id]
    ];
    const [live,day,month,thermal]=(await env.DB.batch(queries.map(([sql,...args])=>env.DB.prepare(sql).bind(...args)))).map(result=>result.results[0]??null);
    return json({devices:devices.results,device,now,today,live,day,month,thermal});
  }
  const parts=path.split("/");
  const id=parts[2], action=parts[3];
  if(parts[1]==="download"&&parts.length===3&&idPattern.test(id)&&method==="GET"){
    const row=await env.DB.prepare("SELECT * FROM ota_releases WHERE id=?").bind(id).first();
    if(!row || !(await authorized(request,env.OTA_VERIFIER_TOKEN) || await adminAuthorized(request,env) || (row.published && await vehicle(request,env.DB))))return json({error:"Not found"},404);
    const object=await env.APKS.get(id);
    if(!object||object.size!==row.size)return json({error:"File unavailable"},503);
    return new Response(object.body,{headers:{...headers,"Content-Type":"application/vnd.android.package-archive","Content-Length":String(object.size),"Content-Disposition":'attachment; filename="NAT-Maps.apk"'}});
  }
  if(path==="/verification-queue"&&method==="GET"){
    if(!await authorized(request,env.OTA_VERIFIER_TOKEN))return json({error:"Unauthorized"},401);
    const {results}=await env.DB.prepare("SELECT id FROM ota_releases WHERE sha256 IS NULL AND rejected=0 AND verifying_ms < ? ORDER BY created_ms LIMIT 8").bind(Date.now()-900000).all();
    return json({drafts:results});
  }
  if(parts[1]!=="releases" || parts.length>4)return json({error:"Not found"},404);
  if(!(["verify","claim","reject"].includes(action)?await authorized(request,env.OTA_VERIFIER_TOKEN):await adminAuthorized(request,env)))return json({error:"Unauthorized"},401);
  if(path==="/releases"&&method==="GET"){
    const {results}=await env.DB.prepare("SELECT * FROM ota_releases ORDER BY created_ms DESC LIMIT 200").all();
    return json({releases:results});
  }
  if(path==="/releases"&&method==="POST"){
    const key=crypto.randomUUID();
    const upload=await env.APKS.createMultipartUpload(key);
    return json({id:key,upload:upload.uploadId},201);
  }
  if(action==="parts"&&method==="PUT"&&idPattern.test(id)){
    const part=Number(url.searchParams.get("part")),size=Number(request.headers.get("Content-Length"));
    const upload=url.searchParams.get("upload");
    if(!upload || !Number.isInteger(part) || part<1 || part>32 || !request.body || size<=0 || size>8*1024*1024)
      return json({error:"Invalid part"},422);
    return json(await env.APKS.resumeMultipartUpload(id,upload).uploadPart(part,request.body));
  }
  if(action==="finish"&&method==="POST"&&idPattern.test(id)){
    if(Number(request.headers.get("Content-Length"))>8192)return json({error:"Invalid draft"},422);
    const draft=await request.json();
    if(typeof draft.notes!=="string" || draft.notes.length>2000 || typeof draft.upload!=="string" ||
       !Array.isArray(draft.parts) || !draft.parts.length || draft.parts.length>32 ||
       !draft.parts.every((part,i)=>part&&part.partNumber===i+1&&typeof part.etag==="string"))
      return json({error:"Invalid draft"},422);
    const object=await env.APKS.resumeMultipartUpload(id,draft.upload).complete(draft.parts);
    if(object.size<=0||object.size>maxSize){await env.APKS.delete(id);return json({error:"Invalid size"},422);}
    await env.DB.prepare("INSERT INTO ota_releases(id,notes,created_ms,size) VALUES(?,?,?,?)").bind(id,draft.notes,Date.now(),object.size).run();
    return json({id},201);
  }
  if(!idPattern.test(id)||method!=="POST")return json({error:"Not found"},404);
  if(action==="claim"||action==="reject"){
    const result=action==="claim"
      ?await env.DB.prepare("UPDATE ota_releases SET verifying_ms=? WHERE id=? AND sha256 IS NULL AND rejected=0 AND verifying_ms<?").bind(Date.now(),id,Date.now()-900000).run()
      :await env.DB.prepare("UPDATE ota_releases SET rejected=1,rejection_reason=COALESCE(rejection_reason,'APK verification failed') WHERE id=? AND sha256 IS NULL AND verifying_ms>0").bind(id).run();
    return json({updated:result.meta.changes===1},result.meta.changes===1?200:409);
  }
  if(action==="verify"){
    const size=Number(request.headers.get("Content-Length"));
    if(size<=0||size>2048)return json({error:"Invalid attestation"},422);
    const v=await request.json();
    if(!v||!hash.test(v.sha256)||!hash.test(v.signer)||v.signer!==env.OTA_SIGNER_SHA256||v.package!==pkg||
       !Number.isSafeInteger(v.version_code)||v.version_code<=0||
       !Number.isSafeInteger(v.min_sdk)||v.min_sdk<=0||v.min_sdk>99||
       typeof v.version!=="string"||!/^[0-9]+(?:\.[0-9]+){1,5}(?:\.[A-Za-z])?$/.test(v.version))
       return json({error:"Attestation rejected"},422);
    const duplicate=await env.DB.prepare("SELECT 1 FROM ota_releases WHERE version_code=? AND id<>?").bind(v.version_code,id).first();
    if(duplicate){
      await env.DB.prepare("UPDATE ota_releases SET rejected=1,rejection_reason=? WHERE id=? AND sha256 IS NULL AND verifying_ms>0")
        .bind("Duplicate Android versionCode "+v.version_code,id).run();
      return json({error:"Duplicate Android versionCode"},409);
    }
    const result=await env.DB.prepare("UPDATE ota_releases SET version=?,version_code=?,sha256=?,signer=?,min_sdk=? WHERE id=? AND size=? AND sha256 IS NULL AND rejected=0 AND verifying_ms>0")
      .bind(v.version,v.version_code,v.sha256,v.signer,v.min_sdk,id,v.size).run();
    return json({verified:result.meta.changes===1},result.meta.changes===1?200:409);
  }
  if(action==="publish"||action==="unpublish"){
    const result=await env.DB.prepare(action==="publish"
      ?"UPDATE ota_releases SET published=1,published_ms=? WHERE id=? AND sha256 IS NOT NULL AND version_code >= COALESCE((SELECT MAX(version_code) FROM ota_releases WHERE published=1),0)"
      :"UPDATE ota_releases SET published=0 WHERE id=?").bind(...(action==="publish"?[Date.now(),id]:[id])).run();
    return json({updated:result.meta.changes===1},result.meta.changes===1?200:409);
  }
  return json({error:"Not found"},404);
}
export default {async fetch(request,env){try{return await route(request,env);}catch{return json({error:"OTA service unavailable"},503);}}};
