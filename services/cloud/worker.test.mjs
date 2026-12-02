import test from "node:test";
import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {readFileSync,readdirSync} from "node:fs";
import {createHash,randomBytes} from "node:crypto";
import worker from "./worker.mjs";

function setup(){
  const sql=new DatabaseSync(":memory:");
  sql.exec("PRAGMA foreign_keys=ON");
  const directory=new URL("./migrations/",import.meta.url);
  for(const file of readdirSync(directory).sort())sql.exec(readFileSync(new URL(file,directory),"utf8"));
  const tokens={};
  for(const [device,scope] of [["one","sync"],["one","view"],["two","sync"]]){
    const token=randomBytes(32).toString("hex");
    tokens[device+scope]=token;
    sql.prepare("INSERT OR IGNORE INTO devices VALUES(?,?)").run(device,device);
    sql.prepare("INSERT INTO device_credentials VALUES(?,?,?,0)").run(createHash("sha256").update(token).digest("hex"),device,scope);
  }
  const DB={
    prepare(query){return {bind(...args){const stmt=sql.prepare(query);return {
      first:()=>stmt.get(...args),all:()=>({results:stmt.all(...args)}),execute:()=>({results:stmt.all(...args)})};}};},
    batch(statements){sql.exec("BEGIN");try{const rows=statements.map(s=>s.execute());sql.exec("COMMIT");return rows;}
      catch(error){sql.exec("ROLLBACK");throw error;}}
  };
  const req=(path,token,method="GET",body)=>worker.fetch(new Request("https://test.invalid"+path,{method,headers:{
    ...(token?{Authorization:"Bearer "+token}:{}),"Content-Type":"application/json"},body:body===undefined?undefined:JSON.stringify(body)}),{DB});
  return {req,tokens,sql};
}
const day={day:"2026-11-30",revision:1,start_odo:1200,end_odo:1208,km:8,start_soc:75,end_soc:74,net:1.4,cost:9.8,energy_pairs:12,moving_ms:120000,trips:1,rate:7};
test("scopes and device isolation",async()=>{
  const {req,tokens}=setup();
  assert.equal((await req("/v1/history")).status,401);
  assert.equal((await req("/v1/day",tokens.oneview,"PUT",day)).status,403);
  assert.equal((await req("/v1/day",tokens.onesync,"PUT",day)).status,204);
  assert.deepEqual((await(await req("/v1/history",tokens.twosync)).json()).days,[]);
  assert.equal((await(await req("/v1/history",tokens.oneview)).json()).days.length,1);
});
test("retries, revisions and same-revision conflicts",async()=>{
  const {req,tokens}=setup();
  for(const payload of [day,day,{...day,revision:2,km:9}])assert.equal((await req("/v1/day",tokens.onesync,"PUT",payload)).status,204);
  for(const payload of [day,{...day,revision:2,km:11}])assert.equal((await req("/v1/day",tokens.onesync,"PUT",payload)).status,409);
  const result=(await(await req("/v1/history",tokens.oneview)).json()).days;
  assert.equal(result.length,1);assert.equal(result[0].total_distance_km,9);assert.equal(result[0].charging_cost_thb,null);
});
test("invalid dates, bounds and unmeasured energy",async()=>{
  const {req,tokens}=setup();
  for(const payload of [{...day,day:"2026-02-30"},{...day,km:-3},{...day,revision:0},{...day,moving_ms:86400001}]){
    assert.equal((await req("/v1/day",tokens.onesync,"PUT",payload)).status,422);
  }
  assert.equal((await req("/v1/day",tokens.onesync,"PUT",{...day,energy_pairs:0,net:0,cost:0})).status,204);
  const result=(await(await req("/v1/history",tokens.oneview)).json()).days[0];
  assert.equal(result.net_energy_kwh,null);assert.equal(result.estimated_energy_cost_thb,null);
  assert.equal((await req("/v1/history?from=2026-12-01&to=2026-11-01",tokens.oneview)).status,400);
});
test("regional lookup requires sync credential and provider configuration",async()=>{
  const {req,tokens}=setup();
  assert.equal((await req("/v1/stations",tokens.oneview)).status,403);
  assert.equal((await req("/v1/stations",tokens.onesync)).status,503);
});

test("live samples respect device scope, source time, and out-of-order delivery",async()=>{
  const {req,tokens}=setup();
  const row={sampled_ms:Date.now(),soc:64,speed_kmh:null};
  assert.equal((await req("/v1/live")).status,401);
  assert.equal((await req("/v1/live",tokens.oneview,"PUT",row)).status,403);
  for(const change of [{soc:101},{sampled_ms:Date.now()-120000},{speed_kmh:-1}]){
    assert.equal((await req("/v1/live",tokens.onesync,"PUT",{...row,...change})).status,422);
  }
  for(const data of [row,row,{...row,sampled_ms:row.sampled_ms-1,soc:33}]){
    assert.equal((await req("/v1/live",tokens.onesync,"PUT",data)).status,204);
  }
  assert.deepEqual((await(await req("/v1/live",tokens.oneview)).json()).sample,{...row,odometer_km:null,nat_release:null,version_code:null,sdk_range_km:null,arrival_soc:null,nat_range_km:null,learned_consumption:null,range_confidence:null});
  assert.equal((await(await req("/v1/live",tokens.twosync)).json()).sample,null);
});

test("thermal sync validates, isolates, retries and aggregates Bangkok dates",async()=>{
  const {req,tokens,sql}=setup();
  const row={sampled_ms:Date.parse("2026-11-29T18:00:00Z"),day:"2026-11-30",average_c:32,highest_c:34,lowest_c:30};
  const put=(samples,token=tokens.onesync)=>req("/v1/thermal",token,"PUT",{samples});
  assert.equal((await req("/v1/thermal")).status,401);
  assert.equal((await put([row],tokens.oneview)).status,403);
  for(const change of [{day:"2026-11-29"},{average_c:99},{highest_c:29},{average_c:null,highest_c:null,lowest_c:null},{sampled_ms:Date.now()+600000}]){
    assert.equal((await put([{...row,...change}])).status,422);
  }
  assert.equal((await put([row,row])).status,422);
  assert.equal((await put([row])).status,204);
  assert.equal((await put([row])).status,204);
  assert.equal((await put([{...row,average_c:33}])).status,409);
  assert.equal((await put([{...row,sampled_ms:row.sampled_ms+60000,average_c:null,highest_c:36,lowest_c:29}])).status,204);
  const result=await(await req("/v1/thermal?from=2026-11-30&to=2026-11-30",tokens.oneview)).json();
  assert.deepEqual(result.days,[{day:"2026-11-30",samples:2,average_c:32,highest_c:36,lowest_c:29}]);
  assert.equal(result.latest.highest_c,36);
  assert.equal(result.latest.average_c,null);
  assert.deepEqual((await(await req("/v1/thermal",tokens.twosync)).json()).days,[]);
  assert.equal((await(await req("/v1/thermal",tokens.twosync)).json()).latest,null);
  assert.equal(sql.prepare("SELECT count(*) AS n FROM thermal_samples").get().n,2);
});

test("raw thermal backup requires sync scope and preserves sample identity",async()=>{
  const {req,tokens}=setup();
  const samples=[{sampled_ms:Date.parse("2026-11-30T17:00:00Z"),day:"2026-12-01",
    average_c:30,highest_c:null,lowest_c:28}];
  assert.equal((await req("/v1/thermal",tokens.onesync,"PUT",{samples})).status,204);
  assert.equal((await req("/v1/thermal/backup",tokens.oneview)).status,403);
  assert.deepEqual(await (await req("/v1/thermal/backup",tokens.twosync)).json(),{samples:[],next:null});
  assert.deepEqual(await (await req("/v1/thermal/backup",tokens.onesync)).json(),{samples,next:null});
  assert.deepEqual(await (await req("/v1/thermal/backup?after="+samples[0].sampled_ms,tokens.onesync)).json(),{samples:[],next:null});
});

test("manual charging retries, conflict detection, isolated backup and estimated cost",async()=>{
  const {req,tokens,sql}=setup();
  const row={id:"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",start_ms:Date.parse("2026-11-28T17:00:00Z"),end_ms:Date.parse("2026-11-28T18:00:00Z"),start_soc:50,end_soc:62,energy_kwh:9,rate:7};
  assert.equal((await req("/v1/charging",tokens.oneview,"PUT",row)).status,403);
  assert.equal((await req("/v1/charging",tokens.onesync,"PUT",{...row,rate:-1})).status,422);
  for(let i=0;i<2;i++)assert.equal((await req("/v1/charging",tokens.onesync,"PUT",row)).status,204);
  assert.equal((await req("/v1/charging",tokens.onesync,"PUT",{...row,energy_kwh:10})).status,409);
  assert.deepEqual(await (await req("/v1/charging",tokens.onesync)).json(),{sessions:[row],next:null});
  assert.deepEqual(await (await req("/v1/charging",tokens.twosync)).json(),{sessions:[],next:null});
  assert.equal(sql.prepare("SELECT total_cost_thb FROM charging_sessions").get().total_cost_thb,null);
});

test("device identity requires sync scope and never exposes credentials",async()=>{
  const {req,tokens}=setup();
  assert.equal((await req("/v1/device")).status,401);
  assert.equal((await req("/v1/device",tokens.oneview)).status,403);
  assert.deepEqual(await (await req("/v1/device",tokens.onesync)).json(),{device:{device_id:"one",label:"one"},scope:"sync"});
});

test("live SDK range and confirmed Arrival Battery are nullable and bounded",async()=>{
  const {req,tokens}=setup();
  const row={sampled_ms:Date.now(),soc:68,speed_kmh:0,sdk_range_km:375,arrival_soc:52,
    nat_range_km:299,learned_consumption:17.4,range_confidence:"estimated"};
  assert.equal((await req("/v1/live",tokens.onesync,"PUT",{...row,arrival_soc:101})).status,422);
  assert.equal((await req("/v1/live",tokens.onesync,"PUT",{...row,sdk_range_km:-1})).status,422);
  assert.equal((await req("/v1/live",tokens.onesync,"PUT",row)).status,204);
  const data=await(await req("/v1/live",tokens.oneview)).json();
  assert.equal(data.sample.sdk_range_km,375);
  assert.equal(data.sample.arrival_soc,52);
  assert.equal(data.sample.nat_range_km,299);
  assert.equal(data.sample.learned_consumption,17.4);
  assert.equal(data.sample.range_confidence,"estimated");
  assert.equal((await req("/v1/live",tokens.onesync,"PUT",{...row,learned_consumption:0})).status,422);
  assert.equal((await req("/v1/live",tokens.onesync,"PUT",{...row,range_confidence:"insufficient_data"})).status,422);
});

test("charging receipts preserve base data, zero paid, revision and device isolation",async()=>{
  const {req,tokens,sql}=setup();
  const row={id:"08154415-c1c6-4fd9-af6b-ad19cac92f19",start_ms:1764500000000,end_ms:1764503600000,start_soc:20,end_soc:60,energy_kwh:30,rate:7};
  const receipt={mode:"per_kwh",paid_cents:26625,revision:1,station:"Station A",provider:"Provider A",type:"DC",notes:"",billed:"35.5",price:"7.50",fees:"",discount:""};
  assert.equal((await req("/v1/charging",tokens.onesync,"PUT",{...row,receipt:{...receipt,paid_cents:26624}})).status,422);
  for(let attempt=0;attempt<2;attempt++){
    const res=await req("/v1/charging",tokens.onesync,"PUT",{...row,receipt});
    assert.equal(res.status,204);
    assert.equal(res.headers.get("X-NAT-Receipt-Revision"),"1");
  }
  const free={mode:"free",paid_cents:0,revision:2,station:"Station A",provider:"",type:"AC",notes:"",billed:"35.5"};
  assert.equal((await req("/v1/charging",tokens.onesync,"PUT",{...row,receipt:free})).status,204);
  assert.equal((await req("/v1/charging",tokens.onesync,"PUT",{...row,receipt})).status,409);
  assert.deepEqual((await (await req("/v1/charging",tokens.onesync)).json()).sessions,[{...row,receipt:free}]);
  assert.deepEqual((await (await req("/v1/charging",tokens.twosync)).json()).sessions,[]);
  assert.equal(sql.prepare("SELECT count(*) AS n FROM charging_sessions").get().n,1);
  assert.equal(sql.prepare("SELECT total_cost_thb FROM charging_sessions").get().total_cost_thb,null);
});

test("tariff supports free price, retries, revisions, restore and device isolation",async()=>{
  const {req,tokens}=setup();
  const row={revision:1,cents:0,receipt_rate:false};
  assert.equal((await req("/v1/tariff",tokens.oneview,"PUT",row)).status,403);
  for(let i=0;i<2;i++){
    const response=await req("/v1/tariff",tokens.onesync,"PUT",row);
    assert.equal(response.status,204);
    assert.equal(response.headers.get("X-NAT-Tariff-Revision"),"1");
  }
  assert.deepEqual(await (await req("/v1/tariff",tokens.onesync)).json(),row);
  assert.equal((await req("/v1/tariff",tokens.twosync)).status,204);
  assert.equal((await req("/v1/tariff",tokens.onesync,"PUT",{...row,cents:750})).status,409);
  assert.equal((await req("/v1/tariff",tokens.onesync,"PUT",{...row,revision:2,cents:750})).status,204);
});
