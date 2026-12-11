import { fetchRegionalStations } from "../ev-stations/worker.mjs";
import { dashboard, dashboardScript } from "./dashboard.mjs";

const baseHeaders = { "Cache-Control":"no-store", "X-Content-Type-Options":"nosniff", "Referrer-Policy":"no-referrer" };
const json=(body,status=200)=>Response.json(body,{status,headers:baseHeaders});
const dateOK=s=>typeof s==="string" && /^\d{4}-\d{2}-\d{2}$/.test(s) && Number.isFinite(Date.parse(s)) && new Date(s).toISOString().slice(0,10)===s;
const numeric=(n,min,max)=>typeof n==="number"&&Number.isFinite(n)&&n>=min&&n<=max;
const integer=(n,min,max)=>Number.isSafeInteger(n)&&numeric(n,min,max);
export function validDay(r) {
  return r && dateOK(r.day) && integer(r.revision,1,Number.MAX_SAFE_INTEGER) &&
    numeric(r.start_odo,0,9999999) && numeric(r.end_odo,0,9999999) &&
    numeric(r.start_soc,0,100) && numeric(r.end_soc,0,100) && numeric(r.km,0,6000) &&
    numeric(r.net,-6000,6000) && numeric(r.cost,-600000,600000) && numeric(r.rate,0,100) &&
    integer(r.energy_pairs,0,86400) && integer(r.moving_ms,0,86400000) && integer(r.trips,0,86400);
}
const keys=["day","revision","start_odo","end_odo","start_soc","end_soc","km","net","cost","rate","energy_pairs","moving_ms","trips"];
const columns=["device_id","driving_date","revision","start_odometer_km","end_odometer_km","battery_start_percent",
  "battery_end_percent","total_distance_km","net_energy_kwh","electricity_price_per_kwh","estimated_energy_cost_thb",
  "driving_duration_seconds","trip_count","data_quality","snapshot"];
const updates=columns.slice(2).map(c=>c+"=excluded."+c).join(",");
const upsert="INSERT INTO daily_driving("+columns.join(",")+") VALUES("+columns.map(()=>"?").join(",")+
  ") ON CONFLICT(device_id,driving_date) DO UPDATE SET "+updates+",updated_at=CURRENT_TIMESTAMP WHERE excluded.revision>daily_driving.revision";

async function payload(request){
  if(!request.headers.get("content-type")?.startsWith("application/json"))return json({error:"JSON required"},415);
  const reader=request.body?.getReader();
  if(!reader)return json({error:"Missing body"},400);
  const chunks=[];let size=0;
  while(true){const {done,value}=await reader.read();if(done)break;size+=value.length;
    if(size>8192){await reader.cancel();return json({error:"Payload too large"},413);}chunks.push(value);}
  let row;
  try{row=JSON.parse(await new Blob(chunks).text());}catch{return json({error:"Invalid JSON"},400);}
  return {row};
}
async function save(request,db,device){
  const body=await payload(request);
  if(body instanceof Response)return body;
  const {row}=body;
  if(!validDay(row))return json({error:"Invalid day"},422);
  const snapshot=JSON.stringify(Object.fromEntries(keys.map(k=>[k,row[k]])));
  const measured=row.energy_pairs>0;
  const args=[device,row.day,row.revision,row.start_odo,row.end_odo,row.start_soc,row.end_soc,row.km,
    measured?row.net:null,row.rate,measured?Math.max(0,row.cost):null,Math.floor(row.moving_ms/1000),row.trips,"observed intervals",snapshot];
  const [,stored]=await db.batch([
    db.prepare(upsert).bind(...args),
    db.prepare("SELECT snapshot FROM daily_driving WHERE device_id=? AND driving_date=?").bind(device,row.day)]);
  if(stored.results[0]?.snapshot!==snapshot)return json({error:"Revision conflict"},409);
  return new Response(null,{status:204,headers:baseHeaders});
}
async function history(url,db,device) {
  let from=url.searchParams.get("from")||"1970-01-01",to=url.searchParams.get("to")||"9999-12-31";
  const cursor=url.searchParams.get("after")||"0001-01-01";
  if(![from,to,cursor].every(dateOK)||from>to)return json({error:"Invalid dates"},400);
  const {results}=await db.prepare("SELECT driving_date,total_distance_km,net_energy_kwh,estimated_energy_cost_thb,charging_cost_thb,"
    +"energy_regenerated_kwh,driving_duration_seconds,trip_count,battery_start_percent,battery_end_percent,revision,updated_at "
    +"FROM daily_driving WHERE device_id=? AND driving_date BETWEEN ? AND ? AND driving_date>? ORDER BY driving_date LIMIT 367")
    .bind(device,from,to,cursor).all();
  const days=results.slice(0,366);
  return json({days,next:results.length>366?days.at(-1).driving_date:null});
}
async function live(request, db, device) {
  if(request.method==="GET"){
    const sample=await db.prepare("SELECT sampled_ms,soc,speed_kmh,odometer_km,nat_release,version_code,sdk_range_km,arrival_soc,nat_range_km,learned_consumption,range_confidence FROM latest_vehicle WHERE device_id=?").bind(device).first();
    return json({sample:sample??null,server_ms:Date.now()});
  }
  const body=await payload(request);
  if(body instanceof Response)return body;
  const row=body.row, now=Date.now();
  if(!row || !integer(row.sampled_ms,now-90000,now+5000) || !numeric(row.soc,0,100)
      || !(row.speed_kmh===null || numeric(row.speed_kmh,0,250)))return json({error:"Invalid live sample"},422);
  const odo=row.odometer_km??null,release=row.nat_release??null,code=row.version_code??null;
  if((odo!==null&&!numeric(odo,0,1e7))||(release!==null&&(typeof release!=="string"||!/^V[0-9]+(?:\.[0-9]+){1,3}$/.test(release)))||
     (code!==null&&!integer(code,1,2100000000)))return json({error:"Invalid vehicle metadata"},422);
  const range=row.sdk_range_km??null,arrival=row.arrival_soc??null;
  const natRange=row.nat_range_km??null,learned=row.learned_consumption??null,confidence=row.range_confidence??null;
  if((range!==null&&!numeric(range,0,1500))||(arrival!==null&&!integer(arrival,-999,100))
     ||(natRange!==null&&!numeric(natRange,0,1500))||(learned!==null&&!numeric(learned,5,80))
     ||(confidence!==null&&!["estimated","learning","insufficient_data"].includes(confidence))
     ||(natRange!==null&&(learned===null||!["estimated","learning"].includes(confidence)))
     ||(learned!==null&&!["estimated","learning"].includes(confidence)))
    return json({error:"Invalid route metrics"},422);
  const put=db.prepare("INSERT INTO latest_vehicle(device_id,sampled_ms,soc,speed_kmh,odometer_km,nat_release,version_code,sdk_range_km,arrival_soc,nat_range_km,learned_consumption,range_confidence) VALUES(?,?,?,?,?,?,?,?,?,?,?,?) "+
    "ON CONFLICT(device_id) DO UPDATE SET sampled_ms=excluded.sampled_ms,soc=excluded.soc,speed_kmh=excluded.speed_kmh,odometer_km=excluded.odometer_km,nat_release=excluded.nat_release,version_code=excluded.version_code,sdk_range_km=excluded.sdk_range_km,arrival_soc=excluded.arrival_soc,nat_range_km=excluded.nat_range_km,learned_consumption=excluded.learned_consumption,range_confidence=excluded.range_confidence "+
    "WHERE excluded.sampled_ms>latest_vehicle.sampled_ms").bind(device,row.sampled_ms,row.soc,row.speed_kmh,odo,release,code,range,arrival,natRange,learned,confidence);
  await db.batch([put]);
  return new Response(null,{status:204,headers:baseHeaders});
}
function validThermal(row,now){
  if(!row || !integer(row.sampled_ms,0,now+300000) || !dateOK(row.day)
    || new Date(row.sampled_ms+7*3600000).toISOString().slice(0,10)!==row.day)return false;
  const a=row.average_c,h=row.highest_c,l=row.lowest_c;
  return [a,h,l].every(v=>v===null||integer(v,-30,70)) && [a,h,l].some(v=>v!==null)
    && (h===null||l===null||h>=l) && (a===null||h===null||a<=h) && (a===null||l===null||a>=l);
}
async function thermal(request,url,db,device){
  if(request.method==="GET"){
    const from=url.searchParams.get("from")||"1970-01-01",to=url.searchParams.get("to")||"9999-12-31",after=url.searchParams.get("after")||"0001-01-01";
    if(![from,to,after].every(dateOK)||from>to)return json({error:"Invalid dates"},400);
    const {results}=await db.prepare("SELECT day,COUNT(*) AS samples,AVG(average_c) AS average_c,MAX(highest_c) AS highest_c,MIN(lowest_c) AS lowest_c FROM thermal_samples WHERE device_id=? AND day BETWEEN ? AND ? AND day>? GROUP BY day ORDER BY day LIMIT 367").bind(device,from,to,after).all();
    const days=results.slice(0,366);
    const latest=await db.prepare("SELECT sampled_ms,day,average_c,highest_c,lowest_c FROM thermal_samples WHERE device_id=? ORDER BY sampled_ms DESC LIMIT 1").bind(device).first();
    return json({days,next:results.length>366?days.at(-1).day:null,latest:latest??null,server_ms:Date.now()});
  }
  const body=await payload(request);if(body instanceof Response)return body;
  const rows=body.row?.samples,now=Date.now();
  if(!Array.isArray(rows)||rows.length<1||rows.length>32||!rows.every(r=>validThermal(r,now))||new Set(rows.map(r=>r.sampled_ms)).size!==rows.length)return json({error:"Invalid thermal samples"},422);
  const statements=[];
  for(const r of rows){
    statements.push(db.prepare("INSERT INTO thermal_samples(device_id,sampled_ms,day,average_c,highest_c,lowest_c) VALUES(?,?,?,?,?,?) ON CONFLICT(device_id,sampled_ms) DO NOTHING").bind(device,r.sampled_ms,r.day,r.average_c,r.highest_c,r.lowest_c));
    statements.push(db.prepare("SELECT day,average_c,highest_c,lowest_c FROM thermal_samples WHERE device_id=? AND sampled_ms=?").bind(device,r.sampled_ms));
  }
  const results=await db.batch(statements);
  for(let i=0;i<rows.length;i++){
    const saved=results[2*i+1].results[0],r=rows[i];
    if(!saved||!["day","average_c","highest_c","lowest_c"].every(k=>saved[k]===r[k]))return json({error:"Thermal sample conflict"},409);
  }
  return new Response(null,{status:204,headers:baseHeaders});
}
function chargingReceipt(value) {
  if (!value || !integer(value.revision,1,Number.MAX_SAFE_INTEGER)
      || !integer(value.paid_cents,0,100000000)
      || !["per_kwh","paid","free"].includes(value.mode)) return null;
  const receipt={mode:value.mode,paid_cents:value.paid_cents,revision:value.revision};
  for (const [key,max] of [["station",120],["provider",120],["notes",400]]) {
    if (typeof value[key]!=="string" || value[key].length>max) return null;
    receipt[key]=value[key];
  }
  if (!["","AC","DC"].includes(value.type)) return null;
  receipt.type=value.type;
  const decimal=v=>typeof v==="string" && /^[0-9]{1,7}(\.[0-9]{1,3})?$/.test(v);
  const milli=v=>{const [whole,fraction=""]=v.split("."); return BigInt(whole)*1000n+BigInt(fraction.padEnd(3,"0"));};
  if (value.billed!==undefined) {
    if (!decimal(value.billed) || Number(value.billed)<=0 || Number(value.billed)>1000) return null;
    receipt.billed=value.billed;
  }
  if (value.mode==="free" && value.paid_cents!==0) return null;
  if (value.mode==="per_kwh") {
    if (!receipt.billed || !decimal(value.price) || Number(value.price)<=0) return null;
    for (const key of ["fees","discount"]) if (value[key]!=="" && !decimal(value[key])) return null;
    const units=milli(receipt.billed)*milli(value.price)+1000n*(milli(value.fees||"0")-milli(value.discount||"0"));
    if (units<0n || (units+5000n)/10000n!==BigInt(value.paid_cents)) return null;
    Object.assign(receipt,{price:value.price,fees:value.fees,discount:value.discount});
  }
  return receipt;
}
async function charging(request,url,db,device){
  if(request.method==="GET"){
    const after=url.searchParams.get("after")||"";
    if(after&&!/^[a-f0-9-]{36}$/.test(after))return json({error:"Invalid cursor"},400);
    const {results}=await db.prepare("SELECT s.charging_id,s.snapshot,r.receipt FROM charging_sessions s LEFT JOIN charging_receipts r ON r.device_id=s.device_id AND r.charging_id=s.charging_id WHERE s.device_id=? AND s.charging_id>? AND s.snapshot IS NOT NULL ORDER BY s.charging_id LIMIT 101").bind(device,after).all();
    return json({sessions:results.slice(0,100).map(row=>({...JSON.parse(row.snapshot),...(row.receipt?{receipt:JSON.parse(row.receipt)}:{})})),next:results.length>100?results[99].charging_id:null});
  }
  const body=await payload(request);
  if(body instanceof Response)return body;
  const r=body.row;
  const soc=v=>v===null||numeric(v,0,100);
  if(!r||typeof r.id!=="string"||!/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(r.id)
      ||!integer(r.start_ms,0,Date.now()+300000)||!integer(r.end_ms,r.start_ms+1,Date.now()+300000)
      ||r.end_ms-r.start_ms>7*86400000||!soc(r.start_soc)||!soc(r.end_soc)
      ||!numeric(r.energy_kwh,0,150)||!numeric(r.rate,0,100))return json({error:"Invalid charging session"},422);
  const receipt=r.receipt===undefined?null:chargingReceipt(r.receipt);
  if(r.receipt!==undefined&&!receipt)return json({error:"Invalid charging receipt"},422);
  const snapshot=JSON.stringify({id:r.id,start_ms:r.start_ms,end_ms:r.end_ms,start_soc:r.start_soc,end_soc:r.end_soc,energy_kwh:r.energy_kwh,rate:r.rate});
  const [,stored]=await db.batch([
    db.prepare("INSERT INTO charging_sessions(device_id,charging_id,start_time,end_time,battery_start,battery_end,energy_added_kwh,electricity_price,data_source,snapshot) VALUES(?,?,?,?,?,?,?,?,?,?) ON CONFLICT(device_id,charging_id) DO NOTHING")
      .bind(device,r.id,new Date(r.start_ms).toISOString(),new Date(r.end_ms).toISOString(),r.start_soc,r.end_soc,r.energy_kwh,r.rate,"manual_bms_delta",snapshot),
    db.prepare("SELECT snapshot FROM charging_sessions WHERE device_id=? AND charging_id=?").bind(device,r.id)
  ]);
  if(stored.results[0]?.snapshot!==snapshot)return json({error:"Charging session conflict"},409);
  if(receipt){
    const encoded=JSON.stringify(receipt);
    const [,result]=await db.batch([
      db.prepare("INSERT INTO charging_receipts(device_id,charging_id,revision,paid_cents,receipt) VALUES(?,?,?,?,?) ON CONFLICT(device_id,charging_id) DO UPDATE SET revision=excluded.revision,paid_cents=excluded.paid_cents,receipt=excluded.receipt WHERE excluded.revision>charging_receipts.revision")
        .bind(device,r.id,receipt.revision,receipt.paid_cents,encoded),
      db.prepare("SELECT receipt FROM charging_receipts WHERE device_id=? AND charging_id=?").bind(device,r.id)
    ]);
    if(result.results[0]?.receipt!==encoded)return json({error:"Charging receipt revision conflict"},409);
    return new Response(null,{status:204,headers:{...baseHeaders,"X-NAT-Receipt-Revision":String(receipt.revision)}});
  }
  return new Response(null,{status:204,headers:baseHeaders});
}
async function tariff(request,db,device) {
  const select=db.prepare("SELECT revision,cents,receipt_rate FROM device_tariff WHERE device_id=?").bind(device);
  if(request.method==="GET"){
    const saved=await select.first();
    return saved?json({...saved,receipt_rate:saved.receipt_rate===1}):new Response(null,{status:204,headers:baseHeaders});
  }
  const body=await payload(request);
  if(body instanceof Response)return body;
  const row=body.row;
  if(!row||!integer(row.revision,1,Number.MAX_SAFE_INTEGER)||!integer(row.cents,0,10000)||typeof row.receipt_rate!=="boolean")
    return json({error:"Invalid tariff"},422);
  const receipt=Number(row.receipt_rate);
  const [,read]=await db.batch([
    db.prepare("INSERT INTO device_tariff(device_id,revision,cents,receipt_rate) VALUES(?,?,?,?) ON CONFLICT(device_id) DO UPDATE SET revision=excluded.revision,cents=excluded.cents,receipt_rate=excluded.receipt_rate WHERE excluded.revision>device_tariff.revision")
      .bind(device,row.revision,row.cents,receipt),
    select
  ]);
  const saved=read.results[0];
  if(!saved||saved.revision!==row.revision||saved.cents!==row.cents||saved.receipt_rate!==receipt)
    return json({error:"Tariff revision conflict"},409);
  return new Response(null,{status:204,headers:{...baseHeaders,"X-NAT-Tariff-Revision":String(row.revision)}});
}
async function trips(request,url,db,device){
  if(request.method==="GET"){
    const after=url.searchParams.get("after")||"0";
    if(!/^[0-9]{1,15}$/.test(after))return json({error:"Invalid cursor"},400);
    const {results}=await db.prepare("SELECT started_ms,place,km,minutes,battery_used FROM trip_log WHERE device_id=? AND started_ms>? ORDER BY started_ms LIMIT 200").bind(device,Number(after)).all();
    return json({trips:results});
  }
  const body=await payload(request);
  if(body instanceof Response)return body;
  const r=body.row;
  if(!r||!integer(r.t,1,32503680000000)||typeof r.p!=="string"||r.p.length>200||!numeric(r.km,0,6000)||!integer(r.min,0,10000)||!integer(r.used,-1,100))return json({error:"Invalid trip"},422);
  await db.prepare("INSERT OR IGNORE INTO trip_log(device_id,started_ms,place,km,minutes,battery_used) VALUES(?,?,?,?,?,?)").bind(device,r.t,r.p,r.km,r.min,r.used).run();
  return new Response(null,{status:204,headers:baseHeaders});
}
async function route(request,env) {
  const url=new URL(request.url),path=url.pathname,method=request.method;
  if(path==="/"&&method==="GET") return new Response(dashboard,{headers:{...baseHeaders,"Content-Type":"text/html; charset=utf-8",
    "Content-Security-Policy":"default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'"}});
  if(path==="/dashboard.js"&&method==="GET")return new Response(dashboardScript,{headers:{...baseHeaders,"Content-Type":"text/javascript; charset=utf-8"}});
  if(path==="/health"&&method==="GET")return json({service:"nat-maps-cloud-api",version:"4.1"});
  if(!["/v1/day","/v1/history","/v1/stations","/v1/backup","/v1/live","/v1/thermal","/v1/thermal/backup","/v1/charging","/v1/device","/v1/tariff","/v1/trips"].includes(path))return json({error:"Not found"},404);
  const origin=request.headers.get("Origin");
  if(origin && origin!==url.origin)return json({error:"Origin denied"},403);
  const bearer=/^Bearer ([A-Za-z0-9_-]{32,128})$/.exec(request.headers.get("Authorization")||"");
  if(!bearer)return json({error:"Unauthorized"},401);
  const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(bearer[1]));
  const hex=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,"0")).join("");
  const auth=await env.DB.prepare("SELECT device_id,scope FROM device_credentials WHERE token_hash=? AND revoked=0").bind(hex).first();
  if(!auth)return json({error:"Unauthorized"},401);
  if(path==="/v1/history"&&method==="GET")return history(url,env.DB,auth.device_id);
  if(path==="/v1/live"&&method==="GET")return live(request,env.DB,auth.device_id);
  if(path==="/v1/thermal"&&method==="GET")return thermal(request,url,env.DB,auth.device_id);
  if(auth.scope!=="sync")return json({error:"Forbidden"},403);
  if(path==="/v1/device"&&method==="GET"){
    const device=await env.DB.prepare("SELECT device_id,label FROM devices WHERE device_id=?").bind(auth.device_id).first();
    return json({device,scope:auth.scope});
  }
  if(path==="/v1/trips"&&(method==="GET"||method==="PUT"))return trips(request,url,env.DB,auth.device_id);
  if(path==="/v1/tariff"&&(method==="GET"||method==="PUT"))return tariff(request,env.DB,auth.device_id);
  if(path==="/v1/charging"&&(method==="GET"||method==="PUT"))return charging(request,url,env.DB,auth.device_id);
  if(path==="/v1/thermal/backup"&&method==="GET"){
    const cursor=url.searchParams.get("after")??"-1";
    if(!/^(?:-1|[0-9]{1,15})$/.test(cursor))return json({error:"Invalid cursor"},400);
    const {results}=await env.DB.prepare("SELECT sampled_ms,day,average_c,highest_c,lowest_c FROM thermal_samples WHERE device_id=? AND sampled_ms>? ORDER BY sampled_ms LIMIT 101").bind(auth.device_id,Number(cursor)).all();
    const samples=results.slice(0,100);
    return json({samples,next:results.length>100?samples.at(-1).sampled_ms:null});
  }
  if(path==="/v1/thermal"&&method==="PUT")return thermal(request,url,env.DB,auth.device_id);
  if(path==="/v1/live"&&method==="PUT")return live(request,env.DB,auth.device_id);
  if(path==="/v1/backup"&&method==="GET"){
    const after=url.searchParams.get("after")||"0001-01-01";
    if(!dateOK(after))return json({error:"Invalid date"},400);
    const {results}=await env.DB.prepare("SELECT driving_date,snapshot FROM daily_driving WHERE device_id=? AND driving_date>? AND snapshot IS NOT NULL ORDER BY driving_date LIMIT 101").bind(auth.device_id,after).all();
    const page=results.slice(0,100);
    return json({days:page.map(r=>JSON.parse(r.snapshot)),next:results.length>100?page.at(-1).driving_date:null});
  }
  if(path==="/v1/day"&&method==="PUT")return save(request,env.DB,auth.device_id);
  if(path==="/v1/stations"&&method==="GET"){
    if(!env.UPSTREAM_API_KEY||!env.SUPABASE_PUBLISHABLE_KEY)return json({error:"Provider not configured"},503);
    return fetchRegionalStations(url,env,json);
  }
  return json({error:"Method not allowed"},405);
}
export default {async fetch(request,env){try{return await route(request,env);}catch{return json({error:"Service unavailable"},503);}}};
