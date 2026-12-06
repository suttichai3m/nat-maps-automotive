import {test} from 'node:test';
import assert from 'node:assert/strict';
import {makeWorker} from './worker.mjs';
const token='test-device-token-not-real-1234567890';
const env={ALI_DEVICE_TOKEN:token,OPENAI_API_KEY:'test-only',ALI_LIMIT:{limit:async()=>({success:true})}};
const req=(path='/ask',body={text:'สวัสดี'},auth=token,method='POST')=>new Request('https://test.example'+path,{method,headers:{authorization:'Bearer '+auth,'content-type':'application/json'},...(method==='POST'?{body:JSON.stringify(body)}:{})});
const worker=makeWorker(async(url,opts)=>{assert.equal(url,'https://api.openai.com/v1/responses');let b=JSON.parse(opts.body);assert.equal(b.store,false);assert.equal(b.max_output_tokens,180);assert.equal(opts.redirect,'error');assert.equal(b.input,'สวัสดี');return Response.json({output:[{type:'message',content:[{type:'output_text',text:'สวัสดีครับ'}]}]});});
test('authenticated request, constrained model call',async()=>assert.deepEqual(await (await worker.fetch(req(),env)).json(),{ok:true,reply:'สวัสดีครับ',model:'gpt-4.1-mini',usage:{input_tokens:0,output_tokens:0}}));
test('missing config fails closed',async()=>assert.equal((await worker.fetch(req(),{})).status,503));
test('invalid token rejected',async()=>assert.equal((await worker.fetch(req('/ask',{},'wrong'),env)).status,401));
test('health is configuration only',async()=>assert.deepEqual(await (await worker.fetch(req('/health',null,token,'GET'),env)).json(),{ok:true,configured:true,apiVerified:false}));
test('invalid body and extra telemetry rejected',async()=>{for(const b of [{text:''},{text:'x'.repeat(601)},{text:'x',soc:88}])assert.equal((await worker.fetch(req('/ask',b),env)).status,400)});
test('oversized UTF-8 request rejected',async()=>assert.equal((await worker.fetch(req('/ask',{text:'ก'.repeat(2000)}),env)).status,400));
test('rate limiting',async()=>assert.equal((await worker.fetch(req(),{...env,ALI_LIMIT:{limit:async()=>({success:false})}})).status,429));
test('upstream quota distinguished',async()=>assert.deepEqual(await (await makeWorker(async()=>Response.json({error:{code:'insufficient_quota'}},{status:429})).fetch(req(),env)).json(),{ok:false,error:'openai_quota'}));
test('auth errors do not leak upstream detail',async()=>assert.deepEqual(await (await makeWorker(async()=>Response.json({error:{message:'secret'}},{status:401})).fetch(req(),env)).json(),{ok:false,error:'openai_auth_or_permission'}));
test('no arbitrary proxy',async()=>assert.equal((await worker.fetch(req('/anything'),env)).status,404));

test('rejects malformed conversation history',async()=>{
 for(const history of [{x:1},["unpaired"],["user","x".repeat(401)]])
  assert.equal((await worker.fetch(req("/ask",{text:"hello",history}),env)).status,400);
});
test('preserves previous turn roles and reports usage',async()=>{
 const fetcher=makeWorker(async(url,options)=>{
  assert.deepEqual(JSON.parse(options.body).input,[{role:"user",content:"Hello"},{role:"assistant",content:"Hi"},{role:"user",content:"Now translate"}]);
  return Response.json({model:"custom",usage:{input_tokens:30,output_tokens:7},output:[{type:"message",content:[{type:"output_text",text:"Answer"}]}]});
 });
 const answer=await (await fetcher.fetch(req("/ask",{text:"Now translate",history:["Hello","Hi"]}),env)).json();
 assert.deepEqual(answer,{ok:true,reply:"Answer",model:"custom",usage:{input_tokens:30,output_tokens:7}});
});
test('403, 500 and network timeout produce bounded diagnostics',async()=>{
 for(const [status,reason] of [[403,"openai_auth_or_permission"],[500,"upstream_error"]]){
  const response=await makeWorker(async()=>new Response("",{status})).fetch(req(),env);
  assert.deepEqual(await response.json(),{ok:false,error:reason});
 }
 const timed=await makeWorker(async()=>{throw new DOMException("x","TimeoutError");}).fetch(req(),env);
 assert.equal(timed.status,504);
 assert.equal((await timed.json()).error,"upstream_timeout");
});
