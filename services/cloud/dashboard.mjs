export const dashboard = `<!doctype html>
<html lang="th"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>ประวัติการขับขี่ · NAT Maps</title>
<style>
:root{color-scheme:light dark;font-family:system-ui,sans-serif;background:#f2f5f5;color:#192e33}*{box-sizing:border-box}
body{margin:0}main{max-width:1050px;margin:auto;padding:clamp(18px,5vw,54px)}h1{font-size:clamp(29px,4vw,42px);margin:8px 0 25px}
h2{font-size:21px}section{background:#fff;border:1px solid #cfdddd;border-radius:14px;padding:20px;margin-bottom:16px}
label{display:inline-grid;gap:5px;font-size:14px}input,select,button{min-height:46px;padding:7px 12px;border:1px solid #869c9f;border-radius:6px;font:inherit}
button{background:#095e56;color:white;cursor:pointer}.controls{display:flex;gap:12px;align-items:end;flex-wrap:wrap}
input[type=password]{max-width:100%}#metrics{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:8px}
#metrics div{padding:12px;background:#eaf3f1;border-radius:6px}strong{display:block;font-size:26px}small{font-size:13px}
table{width:100%;border-collapse:collapse}th,td{text-align:start;padding:10px;border-bottom:1px solid #acbcbc;white-space:nowrap}
.scroll{overflow:auto}canvas{width:100%;height:200px}.message{min-height:1.4em}
@media(prefers-color-scheme:dark){:root{background:#101e22;color:#edf3f2}section{background:#172a2f;border-color:#405256}#metrics div{background:#233e42}}
</style><main><header>NAT Maps Automotive<h1>ประวัติการขับขี่</h1></header>
<section id="login"><form class="controls" id="auth"><label>รหัสแดชบอร์ด<input id="token" type="password" autocomplete="off" required></label><button>เปิดประวัติ</button></form></section>
<p id="notice" role="status" class="message"></p>
<div id="content" hidden><section><h2>สัญญาณล่าสุดจากรถ</h2><p id="live" aria-live="polite"></p></section><section class="controls"><label>ช่วงเวลา<select id="preset">
<option value="today">วันนี้</option><option value="yesterday">เมื่อวาน</option><option value="week">สัปดาห์นี้</option><option value="lastweek">สัปดาห์ก่อน</option>
<option value="month" selected>เดือนนี้</option><option value="lastmonth">เดือนก่อน</option><option value="year">ปีนี้</option><option value="lastyear">ปีก่อน</option><option value="custom">กำหนดช่วง / ปฏิทิน</option><option value="all">ทั้งหมด</option></select></label>
<label>ตั้งแต่<input id="from" type="date"></label><label>ถึง<input id="to" type="date"></label><button id="refresh">แสดงผล</button><button id="logout">ออกจากระบบ</button></section>
<section><h2>Thermal Monitor • แบตเตอรี่แรงดันสูง</h2><p id="thermalLatest"></p><p id="thermalStatus" role="status"></p><canvas id="temperaturePlot" aria-label="กราฟอุณหภูมิแบตเตอรี่"></canvas><button id="thermalCsv">Thermal CSV</button> <button id="thermalJson">Thermal JSON</button><div class="scroll"><table><thead><tr><th>วันที่ (กรุงเทพฯ)</th><th>จำนวนตัวอย่าง</th><th>เฉลี่ย °C</th><th>สูงสุด °C</th><th>ต่ำสุด °C</th></tr></thead><tbody id="thermalDays"></tbody></table></div><p>ข้อมูลล่าสุดที่ซิงก์ ไม่ใช่ระบบเตือนความปลอดภัยของรถ</p></section><section><h2>สรุปช่วงที่บันทึก</h2><div id="metrics"></div></section>
<section><label>กราฟ<select id="metric"><option value="total_distance_km">ระยะทาง (กม.)</option><option value="net_energy_kwh">พลังงานสุทธิ (kWh)</option>
<option value="estimated_energy_cost_thb">ค่าไฟประมาณ (บาท)</option><option value="charging_cost_thb">ค่าชาร์จจริง (บาท)</option><option value="efficiency">อัตราสิ้นเปลือง (kWh/100 กม.)</option><option value="energy_regenerated_kwh">พลังงานคืน (kWh)</option></select></label>
<label>จัดกลุ่ม<select id="group"><option value="day">รายวัน</option><option value="month">รายเดือน</option></select></label><p id="chartStatus"></p><canvas id="plot"></canvas></section>
<section><h2>รายละเอียดรายวัน</h2><div class="scroll"><table><thead><tr><th>วันที่ (กรุงเทพฯ)</th><th>กม.</th><th>kWh สุทธิ</th><th>ค่าไฟประมาณ ฿</th><th>ค่าชาร์จจริง ฿</th><th>เที่ยว</th></tr></thead><tbody id="days"></tbody></table></div></section>
<div class="controls"><button id="csv">ดาวน์โหลด CSV</button><button id="json">ดาวน์โหลด JSON</button></div></div></main><script src="/dashboard.js"></script></html>`;

function client() {
  const el=id=>document.getElementById(id),fmt=n=>n==null?"N/A":new Intl.NumberFormat("th-TH",{maximumFractionDigits:2}).format(n);
  let token="",rows=[],temperature=[],version=0;
  const thermalColumns=["day","samples","average_c","highest_c","lowest_c"];
  const columns=["driving_date","total_distance_km","net_energy_kwh","estimated_energy_cost_thb","charging_cost_thb","trip_count"];
  function dateText(d){return d.toISOString().slice(0,10);}
  function shift(d,n){const v=new Date(d);v.setUTCDate(v.getUTCDate()+n);return v;}
  function range() {
    const now=new Date(Date.now()+7*3600000),today=new Date(dateText(now)+"T00:00:00Z");
    const p=el("preset").value;
    let f=today,t=today;
    if(p==="custom")return;
    if(p==="yesterday")f=t=shift(today,-1);
    if(p==="week"||p==="lastweek"){f=shift(today,-((today.getUTCDay()+6)%7));if(p==="lastweek"){t=shift(f,-1);f=shift(f,-7);}}
    if(p==="month"||p==="lastmonth"){f=new Date(Date.UTC(today.getUTCFullYear(),today.getUTCMonth(),1));if(p==="lastmonth"){t=shift(f,-1);f=new Date(Date.UTC(t.getUTCFullYear(),t.getUTCMonth(),1));}}
    if(p==="year")f=new Date(Date.UTC(today.getUTCFullYear(),0,1));
    if(p==="lastyear"){f=new Date(Date.UTC(today.getUTCFullYear()-1,0,1));t=new Date(Date.UTC(today.getUTCFullYear(),0,0));}
    if(p==="all")f=new Date("1970-01-01T00:00:00Z");
    el("from").value=dateText(f);el("to").value=dateText(t);
  }
  function total(list,key){const v=list.map(r=>r[key]).filter(Number.isFinite);return v.length?v.reduce((a,b)=>a+b,0):null;}
  function chart(){
    const canvas=el("plot"),ctx=canvas.getContext("2d"),key=el("metric").value,monthly=el("group").value==="month";
    const groups=new Map();
    for(const r of rows){const k=r.driving_date.slice(0,monthly?7:10);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(r);}
    const points=Array.from(groups,([day,list])=>{
      if(key!=="efficiency")return [day,total(list,key)];
      const eligible=list.filter(r=>Number.isFinite(r.net_energy_kwh)&&r.total_distance_km>0);
      const dist=total(eligible,"total_distance_km");return [day,dist>0?100*total(eligible,"net_energy_kwh")/dist:null];
    }).filter(p=>Number.isFinite(p[1]));
    canvas.width=Math.max(240,canvas.clientWidth)*devicePixelRatio;canvas.height=200*devicePixelRatio;
    ctx.scale(devicePixelRatio,devicePixelRatio);
    if(!points.length){el("chartStatus").textContent="ไม่มีค่าที่วัดได้ในช่วงนี้";return;}
    const width=canvas.width/devicePixelRatio,low=Math.min(0,...points.map(p=>p[1])),high=Math.max(0,...points.map(p=>p[1]));
    const y=v=>165-(v-low)/(high-low||1)*140,step=(width-35)/points.length;
    ctx.fillStyle="#628383";ctx.fillRect(22,y(0),width-30,1);
    ctx.fillStyle="#229986";
    points.forEach((p,i)=>ctx.fillRect(24+step*i,Math.min(y(0),y(p[1])),Math.max(1,step*.76),Math.max(1,Math.abs(y(0)-y(p[1])))));
    el("chartStatus").textContent=points[0][0]+" ถึง "+points.at(-1)[0]+" · ต่ำสุด "+fmt(low)+" · สูงสุด "+fmt(high);
  }
  function render(){
    const body=el("days");body.replaceChildren();
    for(const r of [...rows].reverse()){const tr=body.insertRow();for(const k of columns)tr.insertCell().textContent=k==="driving_date"?r[k]:fmt(r[k]);}
    const metrics=el("metrics");metrics.replaceChildren();
    for(const [k,label] of [["total_distance_km","ระยะทาง กม."],["net_energy_kwh","พลังงานสุทธิ kWh"],["estimated_energy_cost_thb","ค่าไฟประมาณ ฿"],["charging_cost_thb","ค่าชาร์จจริง ฿"]]){
      const card=document.createElement("div"),number=document.createElement("strong");number.textContent=fmt(total(rows,k));card.append(label,number);metrics.append(card);
    }
    chart();
  }
  async function refreshThermal(ticket){
    temperature=[];temperatureChart();
    el("thermalDays").replaceChildren();el("thermalLatest").textContent="";el("thermalStatus").textContent="กำลังโหลด";
    const args=new URLSearchParams({from:el("from").value,to:el("to").value});
    try{
      let after="",days=[],latest=null,server=0;
      do{
        if(after)args.set("after",after);
        const res=await fetch("/v1/thermal?"+args,{headers:{Authorization:"Bearer "+token},cache:"no-store"});
        if(!res.ok)throw Error("HTTP "+res.status);
        const data=await res.json();days.push(...data.days);latest=data.latest;server=data.server_ms;
        if(data.next&&data.next<=after)throw Error("Invalid cursor");
        after=data.next;
      }while(after&&ticket===version);
      if(ticket!==version)return;
      temperature=days;temperatureChart();
      for(const row of [...days].reverse()){
        const tr=el("thermalDays").insertRow();
        for(const key of thermalColumns)tr.insertCell().textContent=key==="day"?row[key]:fmt(row[key]);
      }
      el("thermalStatus").textContent=days.length?"มีข้อมูล "+days.length+" วัน":"ไม่มีข้อมูลอุณหภูมิในช่วงนี้";
      if(latest){
        const age=Math.max(0,Math.round((server-latest.sampled_ms)/1000));
        el("thermalLatest").textContent=(age<=180?"ล่าสุด":"ข้อมูลเก่า")+" · "+age+" วินาทีก่อน · เฉลี่ย "+fmt(latest.average_c)+" °C · สูงสุด "+fmt(latest.highest_c)+" °C";
      }else el("thermalLatest").textContent="NO SIGNAL";
    }catch(e){if(ticket===version)el("thermalStatus").textContent="อ่านอุณหภูมิไม่ได้ · "+e.message;}
  }
  async function refresh(){
    const ticket=++version;
    if(!el("from").value||!el("to").value||el("from").value>el("to").value){el("notice").textContent="ตรวจสอบช่วงวันที่";return;}
    const args=new URLSearchParams({from:el("from").value,to:el("to").value});
    try{
      let result=[],after="";
      do{if(after)args.set("after",after);const res=await fetch("/v1/history?"+args,{headers:{Authorization:"Bearer "+token},cache:"no-store"});
        if(!res.ok)throw new Error("HTTP "+res.status);const data=await res.json();result.push(...data.days);after=data.next;}while(after&&ticket===version);
      if(ticket!==version)return;
      rows=result;el("content").hidden=false;el("login").hidden=true;el("notice").textContent=rows.length?"มีข้อมูล "+rows.length+" วัน":"ยังไม่มีข้อมูลการขับขี่ในช่วงที่เลือก";render();pollLive();refreshThermal(ticket);
    }catch(e){if(ticket===version){rows=[];render();el("notice").textContent="อ่านข้อมูลไม่ได้ · "+e.message;}}
  }
  let liveTimer, liveGeneration=0;
  function stopLive(){
    clearTimeout(liveTimer); ++liveGeneration;
    el("live").textContent="";
  }
  async function pollLive(){
    stopLive();
    if(document.hidden || !token || el("content").hidden)return;
    const generation=liveGeneration;
    try{
      const res=await fetch("/v1/live",{headers:{Authorization:"Bearer "+token},cache:"no-store"});
      if(!res.ok)throw Error();
      const {sample,server_ms}=await res.json();
      if(generation!==liveGeneration)return;
      const age=sample?Math.max(0,Math.round((server_ms-sample.sampled_ms)/1000)):null;
      el("live").textContent=sample?(age<=90?"ล่าสุด":"ข้อมูลเก่า")+" · "+age+" วินาทีก่อน · SOC "+
        fmt(sample.soc)+"% · ความเร็ว "+fmt(sample.speed_kmh)+" กม./ชม.":"ยังไม่มีสัญญาณ";
    }catch{
      if(generation===liveGeneration)el("live").textContent="อ่านสัญญาณรถไม่ได้";
    }finally{
      if(generation===liveGeneration)liveTimer=setTimeout(pollLive,30000);
    }
  }
  document.addEventListener("visibilitychange",pollLive);
  function temperatureChart(){
    const canvas=el("temperaturePlot"),ctx=canvas.getContext("2d");
    const width=Math.max(240,canvas.clientWidth);
    canvas.width=width*devicePixelRatio;canvas.height=200*devicePixelRatio;
    ctx.scale(devicePixelRatio,devicePixelRatio);
    const points=temperature.filter(row=>Number.isFinite(row.average_c));
    if(!points.length)return;
    const average=points.map(row=>row.average_c);
    const lo=Math.min(...average),hi=Math.max(...average);
    const first=Date.parse(points[0].day),last=Date.parse(points.at(-1).day);
    ctx.fillStyle="#229986";
    ctx.font="12px system-ui";ctx.fillText(fmt(hi)+" °C",2,14);ctx.fillText(fmt(lo)+" °C",2,190);
    for(const row of points){
      const x=45+(Date.parse(row.day)-first)/(last-first||1)*(width-54);
      const y=180-(row.average_c-lo)/(hi-lo||1)*160;
      ctx.beginPath();ctx.arc(x,y,3,0,2*Math.PI);ctx.fill();
    }
  }
  function download(csv,dataset=rows,fields=columns,prefix="NAT"){
    const text=csv?[fields.join(","),...dataset.map(r=>fields.map(k=>r[k]??"").join(","))].join("\r\n"):JSON.stringify(dataset,null,2);
    const url=URL.createObjectURL(new Blob([text],{type:csv?"text/csv;charset=utf-8":"application/json"}));
    const a=document.createElement("a");a.href=url;a.download=prefix+"-"+el("from").value+"-"+el("to").value+(csv?".csv":".json");a.click();setTimeout(()=>URL.revokeObjectURL(url),5000);
  }
  el("auth").onsubmit=e=>{e.preventDefault();token=el("token").value.trim();el("token").value="";refresh();};
  el("logout").onclick=()=>{stopLive();++version;token="";rows=[];temperature=[];temperatureChart();render();el("thermalDays").replaceChildren();el("thermalLatest").textContent="";el("thermalStatus").textContent="";el("content").hidden=true;el("login").hidden=false;el("notice").textContent="";};
  el("preset").onchange=()=>{range();if(el("preset").value!=="custom")refresh();};
  for(const id of ["from","to"])el(id).onchange=()=>{el("preset").value="custom";};
  el("refresh").onclick=refresh;el("metric").onchange=chart;el("group").onchange=chart;
  el("csv").onclick=()=>download(true);el("json").onclick=()=>download(false);
  el("thermalCsv").onclick=()=>download(true,temperature,thermalColumns,"NAT-Thermal");
  el("thermalJson").onclick=()=>download(false,temperature,thermalColumns,"NAT-Thermal");
  window.addEventListener("resize",()=>{chart();temperatureChart();});range();
}
export const dashboardScript="("+client.toString()+")();";
