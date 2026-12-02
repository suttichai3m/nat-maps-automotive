import test from "node:test";
import assert from "node:assert/strict";
import {readFileSync,readdirSync} from "node:fs";
import {DatabaseSync} from "node:sqlite";
import worker from "./worker.mjs";

function setup(){
  const sql=new DatabaseSync(":memory:");
  const directory=new URL("../cloud/migrations/",import.meta.url);
  for(const file of readdirSync(directory).sort())sql.exec(readFileSync(new URL(file,directory),"utf8"));
  const admin="a".repeat(48),verifier="b".repeat(48),signer="c".repeat(64);
  const DB={
    prepare(query){
      const stmt=sql.prepare(query);
      const bind=(...args)=>({first:()=>stmt.get(...args),all:()=>({results:stmt.all(...args)}),run:()=>({meta:stmt.run(...args)})});
      return {...bind(),bind};
    },
    batch(queries){return queries.map(query=>query.run());}
  };
  const origin="https://ota.invalid";
  function call(path,{method="GET",token,cookie,body,code,device,source=origin}={}){
    const headers={Origin:source};
    if(token)headers.Authorization="Bearer "+token;
    if(cookie)headers.Cookie=cookie;
    if(code)headers["X-Pairing-Code"]=code;
    if(device)headers["X-Device-ID"]=device;
    if(body){body=JSON.stringify(body);headers["Content-Length"]=String(body.length);}
    return worker.fetch(new Request(origin+path,{method,headers,body}),{DB,OTA_ADMIN_TOKEN:admin,OTA_VERIFIER_TOKEN:verifier,OTA_SIGNER_SHA256:signer});
  }
  return {sql,call,admin,verifier,signer};
}

test("admin session stays on the same origin, authorizes reports, and is revoked by logout",async()=>{
  const {sql,call,admin,verifier}=setup();
  sql.prepare("INSERT INTO devices VALUES(?,?)").run("one","Test device");
  const path="/reports?device=one&from=2026-12-01&to=2026-12-01&kind=charging";
  assert.equal((await call(path)).status,401);
  assert.equal((await call(path,{token:verifier})).status,401);
  assert.equal((await call("/session",{method:"POST",token:"bad"})).status,401);
  const login=await call("/session",{method:"POST",token:admin});
  assert.equal(login.status,200);
  const header=login.headers.get("Set-Cookie");
  assert.match(header,/Secure; HttpOnly; SameSite=Strict/);
  const cookie=header.split(";")[0];
  assert.deepEqual(await (await call(path,{cookie})).json(),{rows:[],truncated:false});
  assert.equal((await call("/session",{method:"DELETE",cookie,source:"https://other.invalid"})).status,403);
  assert.equal((await call("/session",{method:"DELETE",cookie})).status,200);
  assert.equal((await call(path,{cookie})).status,401);
});

test("duplicate Android version is rejected without replacing or publishing either draft",async()=>{
  const {sql,call,verifier,signer}=setup();
  const known=crypto.randomUUID(),draft=crypto.randomUUID();
  sql.prepare("INSERT INTO ota_releases(id,notes,created_ms,size,version_code,sha256) VALUES(?,?,?,?,?,?)").run(known,"",1,3,10,signer);
  sql.prepare("INSERT INTO ota_releases(id,notes,created_ms,size,verifying_ms) VALUES(?,?,?,?,?)").run(draft,"",2,3,Date.now());
  const body={version:"26.10.120003.E",version_code:10,size:3,min_sdk:29,package:"app.morphe.android.apps.maps.automotive",signer,sha256:signer};
  const response=await call("/releases/"+draft+"/verify",{method:"POST",token:verifier,body});
  assert.equal(response.status,409);
  assert.deepEqual({...sql.prepare("SELECT rejected,rejection_reason,published FROM ota_releases WHERE id=?").get(draft)},
    {rejected:1,rejection_reason:"Duplicate Android versionCode 10",published:0});
  assert.equal(sql.prepare("SELECT sha256 FROM ota_releases WHERE id=?").get(known).sha256,signer);
});


test("pairing requires admin approval and activates only the initiating credential",async()=>{
  const {sql,call,admin}=setup();
  sql.prepare("INSERT INTO devices VALUES(?,?)").run("one","Existing vehicle");
  const proof="d".repeat(43);
  const begin=await call("/pair/begin",{method:"POST",token:proof});
  assert.equal(begin.status,201);
  const {code}=await begin.json();
  const approve={method:"POST",code,device:"one"};
  assert.equal((await call("/pair/approve",approve)).status,401);
  assert.equal((await call("/pair/approve",{...approve,token:admin,source:"https://other.invalid"})).status,401);
  assert.equal((await call("/pair/claim",{method:"POST",token:proof})).status,202);
  assert.equal((await call("/pair/approve",{...approve,token:admin})).status,200);
  assert.equal((await call("/pair/approve",{...approve,token:admin})).status,409);
  assert.equal((await call("/pair/claim",{method:"POST",token:"e".repeat(43)})).status,410);
  assert.deepEqual(await (await call("/pair/claim",{method:"POST",token:proof})).json(),{device_id:"one"});
  assert.equal((await call("/pair/claim",{method:"POST",token:proof})).status,200);
  assert.equal(sql.prepare("SELECT COUNT(*) AS count FROM device_credentials").get().count,1);
  assert.equal((await call("/v1/apk",{token:proof})).status,204);
  assert.equal((await call("/pair/revoke",{method:"POST",token:proof})).status,200);
  assert.equal((await call("/v1/apk",{token:proof})).status,401);
});

test("expired and cancelled codes cannot be approved",async()=>{
  const {sql,call,admin}=setup();
  sql.prepare("INSERT INTO devices VALUES(?,?)").run("one","Existing vehicle");
  for (const cancel of [false,true]) {
    const token=(cancel?"w":"z").repeat(43);
    const {code}=await (await call("/pair/begin",{method:"POST",token})).json();
    if(cancel)assert.equal((await call("/pair/cancel",{method:"POST",token})).status,200);
    else sql.exec("UPDATE device_pairing SET expires_ms=0");
    assert.equal((await call("/pair/approve",{method:"POST",token:admin,code,device:"one"})).status,409);
    assert.equal((await call("/pair/claim",{method:"POST",token})).status,410);
  }
});
