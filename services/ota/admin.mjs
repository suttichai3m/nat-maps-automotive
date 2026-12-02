export const page="<!doctype html>\n<html lang=\"th\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta name=\"color-scheme\" content=\"dark\"><title>NAT Maps | OTA Control Center</title><link rel=\"stylesheet\" href=\"/admin.css?v=3\"><script defer src=\"/admin.js?v=3\"></script></head>\n<body><header class=\"top\"><div class=\"brand\"><span class=\"brand-mark\" aria-hidden=\"true\">N</span><div><strong>NAT MAPS</strong><small>SOFTWARE UPDATE CENTER</small></div></div><div class=\"header-end\"><span class=\"private\">PRIVATE ADMIN</span><span id=\"sessionState\" class=\"pill\" hidden>ADMIN SESSION</span><button id=\"theme\" type=\"button\" class=\"secondary\" hidden>☀ / ☾</button></div></header>\n<main class=\"shell\"><section class=\"intro\"><p class=\"eyebrow\">AUTOMOTIVE SOFTWARE</p><h1>จัดการอัปเดต NAT Maps</h1><p class=\"muted\">อัปโหลด ตรวจสอบ และเผยแพร่ซอฟต์แวร์สำหรับ BYD Seal</p></section>\n<form id=\"login\" class=\"panel login\" method=\"post\" action=\"/admin\"><p class=\"eyebrow\">SECURE ACCESS</p><h2>เข้าสู่ระบบผู้ดูแล</h2><p class=\"muted\">ใช้ Admin Token ของ NAT OTA เท่านั้น</p><label for=\"secret\">รหัสผู้ดูแล</label><div class=\"password\"><input id=\"secret\" type=\"password\" autocomplete=\"off\" autocapitalize=\"none\" spellcheck=\"false\" required placeholder=\"วาง Admin Token\"><button id=\"toggleSecret\" type=\"button\" class=\"secondary\" disabled>แสดง</button></div><button id=\"loginButton\" class=\"primary full\" type=\"submit\" disabled>เข้าสู่ระบบ</button><p class=\"muted small\">รหัสใช้เพื่อยืนยันสิทธิ์กับเซิร์ฟเวอร์ ไม่ถูกจัดเก็บในเบราว์เซอร์</p></form>\n<p id=\"status\" class=\"status\" role=\"status\" aria-live=\"polite\">กำลังเริ่มระบบ… หากข้อความนี้ไม่เปลี่ยน โปรดรีเฟรชหน้า หรือเปิดด้วย Safari / Chrome โดยตรง</p><noscript><p class=\"status error\">เบราว์เซอร์ปิด JavaScript กรุณาเปิดใช้งานก่อนเข้าสู่ระบบ</p></noscript>\n<section id=\"admin\" class=\"admin-layout\" hidden><nav class=\"sidebar\" aria-label=\"เมนูจัดการ OTA\"><p class=\"eyebrow\">SOFTWARE UPDATE</p><button id=\"navOverview\" class=\"nav active\" type=\"button\">◈ ภาพรวม / Dashboard</button><button id=\"navUpload\" class=\"nav\" type=\"button\">＋ อัปโหลด APK</button><button id=\"navHistory\" class=\"nav\" type=\"button\">▤ ประวัติเวอร์ชัน</button><button id=\"navVerify\" class=\"nav\" type=\"button\">✓ ตรวจสอบ APK</button><button id=\"navPublished\" class=\"nav\" type=\"button\">⬇ เวอร์ชันเผยแพร่</button><button id=\"report-daily\" type=\"button\" class=\"nav\">Daily Report</button><button id=\"report-monthly\" type=\"button\" class=\"nav\">Monthly Report</button><button id=\"report-annual\" type=\"button\" class=\"nav\">Annual Report</button><div class=\"nav-divider\"></div><p class=\"eyebrow\">NAT MAPS CLOUD</p><a class=\"nav-link\" href=\"https://nat-maps-cloud-api.mahcomsci50.workers.dev/\" target=\"_blank\" rel=\"noopener noreferrer\">☁ Cloud Dashboard ↗</a><button id=\"report-live\" type=\"button\" class=\"nav\">Live Vehicle Dashboard</button><button id=\"report-trips\" type=\"button\" class=\"nav\">Trip History</button><button id=\"report-energy\" type=\"button\" class=\"nav\">Energy Report</button><button id=\"report-charging\" type=\"button\" class=\"nav\">Charging History</button><button id=\"report-thermalLive\" type=\"button\" class=\"nav\">Thermal Monitor</button><button id=\"report-thermal\" type=\"button\" class=\"nav\">Thermal History</button><button id=\"report-sync\" type=\"button\" class=\"nav\">Cloud Sync</button><details class=\"nav-note\"><summary>Backup / Restore</summary>กู้คืนใน Daily History บนรถด้วยสิทธิ์ซิงก์</details><details class=\"nav-note\"><summary>System Diagnostics</summary>ตรวจ SDK และ GPS จากเมนู Diagnostics บนรถ</details><details class=\"nav-note\"><summary>Settings</summary>สลับธีมจากแถบด้านบน</details><small class=\"muted nav-note\">รายงานขับขี่และอุณหภูมิอยู่ใน Cloud Dashboard</small></nav><div class=\"workspace\"><div class=\"toolbar\"><div><span class=\"eyebrow\">RELEASE MANAGEMENT</span><h2 id=\"viewTitle\">Software Update Center</h2><p id=\"viewDesc\" class=\"muted\">ภาพรวมเวอร์ชันและสถานะการตรวจสอบ APK</p></div><div class=\"actions\"><button id=\"refresh\" class=\"secondary\" type=\"button\">รีเฟรช</button><button id=\"logout\" class=\"secondary\" type=\"button\">ออกจากระบบ</button></div></div>\n<section id=\"vehiclePanel\" class=\"panel\"><h3>ข้อมูลรถจาก Cloud</h3><label>รถ <select id=\"vehicleSelect\"><option value=\"\">เลือกรถ</option></select></label><p id=\"vehicleStatus\" role=\"status\" class=\"muted\"></p><div id=\"vehicleMetrics\" class=\"summary\"></div></section>\n<section id=\"reportPanel\" class=\"panel\" hidden><label>รถ <select id=\"reportDevice\"></select></label> <label>ตั้งแต่ <input type=\"date\" id=\"reportFrom\"></label> <label>ถึง <input type=\"date\" id=\"reportTo\"></label> <button id=\"reportLoad\">แสดงผล</button> <button id=\"reportCsv\">CSV</button> <button id=\"reportJson\">JSON</button><p id=\"reportStatus\" role=\"status\"></p><div id=\"reportTable\"></div></section>\n<div id=\"summary\" class=\"summary\"><article class=\"panel\"><span class=\"muted\">เวอร์ชันที่เผยแพร่</span><strong id=\"latest\">—</strong></article><article class=\"panel\"><span class=\"muted\">รอตรวจสอบ</span><strong id=\"pending\">—</strong></article><article class=\"panel\"><span class=\"muted\">ตรวจสอบผ่าน</span><strong id=\"verified\">—</strong></article><article class=\"panel\"><span class=\"muted\">จำนวนรายการที่แสดง</span><strong id=\"total\">—</strong></article></div>\n<div id=\"uploadPanel\" class=\"panel\" hidden><p class=\"eyebrow\">NEW RELEASE</p><h2>อัปโหลด APK</h2><form id=\"draft\"><label id=\"drop\" class=\"drop\" for=\"apk\"><strong>เลือกไฟล์ หรือลาก APK มาวาง</strong><span id=\"fileName\" class=\"muted\">รองรับไฟล์ .apk สูงสุด 256 MiB</span><input id=\"apk\" type=\"file\" accept=\".apk\" required></label><label for=\"notes\">รายละเอียดเวอร์ชัน</label><textarea id=\"notes\" maxlength=\"2000\" rows=\"4\" placeholder=\"ฟีเจอร์ใหม่และรายการแก้ไข\"></textarea><progress id=\"progress\" max=\"100\" value=\"0\" hidden></progress><button id=\"uploadButton\" class=\"primary\" type=\"submit\">อัปโหลดฉบับร่าง</button><p class=\"muted small\">ระบบตรวจสอบลายเซ็นก่อนเปิดให้เผยแพร่ หากตัวตรวจบน Mac ออฟไลน์ ไฟล์จะยังอยู่ในคิว</p></form></div>\n<div id=\"releasePanel\" class=\"panel\"><p class=\"eyebrow\">RELEASE HISTORY</p><h2 id=\"releaseTitle\">รายการเวอร์ชันล่าสุด</h2><div id=\"releases\" class=\"releases\"></div></div><div id=\"safetyNote\" class=\"notice\"><strong>การอัปเดตบน BYD Seal</strong><p>เผยแพร่ได้เฉพาะ APK ที่ตรวจสอบผ่าน การติดตั้งบนรถยังขึ้นอยู่กับสิทธิ์ Android และการยืนยันว่ารถจอดอย่างปลอดภัยและไม่มีการนำทาง ระบบนี้ไม่รายงานผลการติดตั้งบนรถจนกว่าจะมีข้อมูลจริง</p></div></div></section></main><footer>NAT Maps Automotive · Private OTA management</footer></body></html>";
const baseStyle=":root{font-family:system-ui,-apple-system,BlinkMacSystemFont,\"Segoe UI\",sans-serif;color:#e7eefb;background:#091321;color-scheme:dark;line-height:1.55;--muted:#9bafc8;--line:#2a3b50;--blue:#67b5ff}*{box-sizing:border-box}[hidden]{display:none!important}body{margin:0;min-height:100vh;background:radial-gradient(ellipse at 85% 0%,#173452 0%,#091321 48%)}.top{display:flex;justify-content:space-between;align-items:center;padding:18px clamp(16px,5vw,64px);border-bottom:1px solid var(--line);background:#0b1725}.brand{display:flex;align-items:center;gap:12px;letter-spacing:.06em}.brand-mark{display:grid;place-items:center;width:40px;height:40px;border-radius:12px;background:#2a75bb;font-size:23px;font-weight:800;color:white}.brand small{display:block;font-size:10px;color:var(--muted)}.private,.eyebrow{font-size:11px;font-weight:700;letter-spacing:.13em;color:var(--blue)}.shell{max-width:1080px;margin:0 auto;padding:32px 20px 54px}.intro{margin-bottom:24px}.intro h1{font-size:clamp(26px,4vw,38px);margin:0}.intro p{margin:5px 0}.panel{border:1px solid var(--line);border-radius:16px;background:#112034;padding:24px;box-shadow:0 12px 32px #0002;margin-bottom:18px}.login{max-width:480px;margin:32px auto 14px}.panel h2{margin:3px 0 12px;font-size:22px}.muted{color:var(--muted)}.small{font-size:13px}label{display:block;font-weight:600;margin:14px 0 8px}.password{display:flex;gap:8px;align-items:stretch}input,textarea{width:100%;min-width:0;padding:12px;border:1px solid #40536d;border-radius:9px;background:#0a1625;color:inherit;font:inherit}textarea{resize:vertical}button{font:inherit;font-weight:650;padding:10px 16px;min-height:44px;border:1px solid transparent;border-radius:9px;cursor:pointer;white-space:normal}button:disabled{cursor:not-allowed;opacity:.48}button:focus-visible,input:focus-visible,textarea:focus-visible{outline:2px solid #8bccff;outline-offset:3px}.primary{background:#86c6ff;color:#08192c}.primary:not(:disabled):hover{background:#b4ddff}.secondary{background:#172b42;border-color:#3b506a;color:#e1edfa}.full{width:100%;margin-top:18px}.status{padding:12px 16px;border:1px solid var(--line);background:#102036;border-radius:10px;overflow-wrap:anywhere}.status.error{color:#ffc2be;border-color:#954e55}.status.ok{color:#a4edce}.toolbar,.actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.toolbar{justify-content:space-between;margin:20px 0 14px}.summary{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px}.summary .panel{padding:18px}.summary strong{display:block;font-size:clamp(20px,3vw,30px);overflow-wrap:anywhere}.drop{border:1px dashed #5e86ab;border-radius:12px;padding:20px;background:#0c1b2d;cursor:pointer}.drop span{display:block;margin:5px 0 12px;font-size:13px}.drop.active{border-color:#9bd4ff;background:#193956}.drop input{padding:8px}.drop input::file-selector-button{background:#294d72;color:#fff;border:0;border-radius:5px;padding:8px}.releases{display:grid;gap:12px}.release{border:1px solid var(--line);border-radius:12px;background:#0d1a2b;padding:16px;overflow-wrap:anywhere}.release h3{margin:0;font-size:19px}.release p{margin:8px 0;white-space:pre-wrap}.release .actions{margin-top:12px}.state{display:inline-block;border-radius:6px;padding:3px 8px;border:1px solid #51647b;font-size:12px;font-weight:700;color:#d4e3f3}.state.ready{color:#a4edce;border-color:#397b61}.state.failed{color:#ffc2be;border-color:#954e55}progress{display:block;width:100%;margin:12px 0;accent-color:#67b5ff}footer{text-align:center;color:var(--muted);font-size:12px;padding:20px;border-top:1px solid var(--line)}@media(max-width:600px){.top{padding:14px}.private{font-size:9px}.shell{padding:20px 14px}.panel{padding:18px}.summary{grid-template-columns:1fr}.summary .panel{margin-bottom:0}.summary{margin-bottom:16px}.actions button{flex:1}.login{margin-top:20px}}\n/* Reference: NAT Maps V4.3 automotive dark dashboard */\nbody.authenticated{background:#09111e}.authenticated .top{position:sticky;top:0;z-index:5;background:#111e30;border-color:#29445e;padding:15px 22px}.header-end{display:flex;align-items:center;gap:12px;flex-wrap:wrap}.pill{border:1px solid #48637a;border-radius:22px;padding:5px 10px;font-size:12px;color:#63e6a3}.authenticated .shell{max-width:none;padding:0}.authenticated .intro{display:none}.authenticated .status{margin:12px 20px 0}.admin-layout{display:grid;grid-template-columns:215px minmax(0,1fr);min-height:calc(100vh - 145px)}.sidebar{background:#101b2a;border-right:1px solid #29445e;padding:18px 12px;display:flex;flex-direction:column;gap:6px}.sidebar .eyebrow{padding:0 10px;margin:8px 0}.sidebar .nav,.nav-link{font-size:14px;text-align:left;border:0;background:transparent;color:#e8f1fc;padding:11px 12px;border-radius:9px;text-decoration:none}.sidebar .nav.active{background:#164e87;color:white}.sidebar .nav:hover,.nav-link:hover{background:#244963}.nav-divider{border-top:1px solid #29445e;margin:12px 0}.nav-note{padding:10px;line-height:1.6}.workspace{padding:20px;min-width:0}.workspace .toolbar{margin-top:0;align-items:flex-start}.workspace .toolbar h2{font-size:27px;margin:4px 0}.workspace .toolbar p{margin:0}.workspace .panel{background:#111f31;border:1px solid #29445e;border-radius:13px;box-shadow:none;padding:16px}.workspace .summary{grid-template-columns:repeat(4,minmax(0,1fr));margin:16px 0}.workspace .summary .panel{margin:0}.workspace .summary strong{font-size:clamp(20px,3vw,34px);margin-top:8px;color:#e8f1fc}.workspace #latest{color:#63e6a3}.workspace #pending{color:#ffcb76}.workspace .primary{background:#1266bd;border-color:#48a1f6;color:white}.workspace .primary:not(:disabled):hover{background:#247bcf}.workspace .release{background:#101b2a;border-color:#29445e}.workspace .state.ready{color:#63e6a3}.workspace .state.failed{color:#ff8585}.notice{border-left:3px solid #ffca70;background:#272a31;padding:11px 14px;border-radius:5px;margin:16px 0}.notice p{margin:4px 0;color:#b9c8d7;font-size:13px}.light{color-scheme:light}.light.authenticated{background:#e4edf6;color:#172b40}.light .top,.light .sidebar,.light .workspace .panel,.light .workspace .release{background:#fff;color:#172b40}.light .muted,.light small{color:#526c83}.light .sidebar .nav,.light .nav-link{color:#172b40}.light .sidebar .nav.active{background:#b8d9fa}.light .secondary,.light input,.light textarea,.light .drop{background:#dbe9f7;color:#172b40}.light .workspace .summary strong{color:#172b40}.light .workspace #latest,.light .workspace .state.ready,.light .pill{color:#087e47}.light .workspace #pending{color:#986000}.light .workspace .state.failed{color:#b51e2c}.light .status{background:#fff;color:#172b40}.light .status.error{color:#b51e2c}.light .status.ok{color:#087e47}.light .notice{background:#fff0d5}.light .notice p{color:#526c83}.light .state{color:#172b40}.light .sidebar .nav:hover,.light .nav-link:hover{background:#dbe9f7}\n@media(max-width:850px){.admin-layout{grid-template-columns:1fr}.sidebar{flex-direction:row;overflow:auto;align-items:center;padding:10px 12px;border-right:0;border-bottom:1px solid #29445e}.sidebar .nav,.nav-link{white-space:nowrap;flex-shrink:0}.sidebar .eyebrow,.nav-divider,.nav-note{display:none}.workspace{padding:12px}.workspace .summary{grid-template-columns:repeat(2,minmax(0,1fr))}.authenticated .status{margin:10px 12px}.authenticated .top{flex-wrap:wrap;gap:8px;padding:12px}.header-end{gap:8px}.private{font-size:10px}}";
export const style=baseStyle+"#reportTable{overflow:auto}#reportTable table{border-collapse:collapse;width:100%}#reportTable td,#reportTable th{padding:.55rem;border-bottom:1px solid var(--line);text-align:start;white-space:nowrap}";
function admin(doc=document, request=fetch, schedule=setInterval) {
  const el=id=>doc.getElementById(id);
  let sessionActive=false,generation=0,busy=false,view="overview",reportView=null,reportRows=[];
  const views={overview:["navOverview","Software Update Center","ภาพรวมเวอร์ชันและสถานะการตรวจสอบ APK","รายการเวอร์ชันล่าสุด"],upload:["navUpload","Upload APK","เพิ่มไฟล์ APK ที่สร้างจาก Morphe และรอตรวจสอบ",""],history:["navHistory","Release History","รายการเวอร์ชันทั้งหมดจากระบบ OTA","ประวัติเวอร์ชัน"],verify:["navVerify","APK Verification","รายการรอตรวจ กำลังตรวจ หรือไม่ผ่านการตรวจ","สถานะการตรวจสอบ"],published:["navPublished","Published Releases","เวอร์ชันที่เผยแพร่ให้รถตรวจสอบและดาวน์โหลด","เวอร์ชันที่เผยแพร่"]};
  function session(active){doc.body.classList.toggle("authenticated",active);el("sessionState").hidden=!active;el("theme").hidden=!active;if(!active){doc.body.classList.remove("light");}}
  function selectView(name){if(!views[name])return;reportView=null;el("reportPanel").hidden=true;view=name;for(const [key,entry] of Object.entries(views)){const item=el(entry[0]);item.classList.toggle("active",key===view);item.setAttribute("aria-current",key===view?"page":"false");}const selected=views[view];el("viewTitle").textContent=selected[1];el("viewDesc").textContent=selected[2];el("releaseTitle").textContent=selected[3];el("summary").hidden=view!=="overview";el("vehiclePanel").hidden=view!=="overview";el("uploadPanel").hidden=view!=="upload";el("releasePanel").hidden=view==="upload";el("safetyNote").hidden=view!=="overview"&&view!=="published";}
  const draft=el("draft"),file=el("apk"),status=el("status");
  function message(text,type=""){status.textContent=text;status.className="status"+(type?" "+type:"");}
  function controls(value){busy=value;for(const id of ["loginButton","logout","refresh","uploadButton","toggleSecret"])el(id).disabled=value;el("secret").disabled=value;}
  function explain(error){if(error.status===401)return "รหัสผู้ดูแลไม่ถูกต้อง หรือสิทธิ์หมดอายุ กรุณาคัดลอก Admin Token ใหม่";if(error.status===403)return "ไม่มีสิทธิ์ดำเนินการ";if(error.status===409)return "สถานะรายการเปลี่ยนแล้ว กรุณารีเฟรช";if(error.status===503)return "บริการ OTA ไม่พร้อมใช้งาน กรุณาลองใหม่";return error.message||"เชื่อมต่อเซิร์ฟเวอร์ไม่ได้";}
  async function api(path, options={}) {
    let res;
    try{res=await request(path,{...options,cache:"no-store",headers:{...options.headers},credentials:"same-origin"});}
    catch{throw Error("เชื่อมต่อเซิร์ฟเวอร์ไม่ได้ กรุณาตรวจอินเทอร์เน็ตหรือเปิด Safari / Chrome โดยตรง");}
    if(!res.ok){const error=Error("HTTP "+res.status);error.status=res.status;throw error;}
    return res.json();
  }
  function element(tag,text,klass){const item=doc.createElement(tag);if(text!==undefined)item.textContent=String(text);if(klass)item.className=klass;return item;}
  function action(text,fn,primary=false){const button=element("button",text,primary?"primary":"secondary");button.type="button";button.onclick=fn;return button;}
  function mb(size){return Number.isFinite(Number(size))?(Number(size)/1048576).toFixed(1)+" MiB":"—";}
  function fileLabel(){const apk=file.files[0];el("fileName").textContent=apk?apk.name+" · "+mb(apk.size):"รองรับไฟล์ .apk สูงสุด 256 MiB";}
  const vehicleSelect=el("vehicleSelect"),vehicleMetrics=el("vehicleMetrics"),vehicleStatus=el("vehicleStatus");
  const bangkok=new Intl.DateTimeFormat("th-TH",{timeZone:"Asia/Bangkok",dateStyle:"medium",timeStyle:"short"});
  function measure(value,unit){return Number.isFinite(value)?new Intl.NumberFormat("th-TH",{maximumFractionDigits:2}).format(value)+" "+unit:"N/A";}
  async function refreshVehicle(ticket){
    try{
      const selected=vehicleSelect.value;
      const data=await api("/overview?"+new URLSearchParams({device:selected}));
      if(ticket!==generation||view!=="overview")return;
      vehicleSelect.replaceChildren(new Option("เลือกรถ",""));
      for(const row of data.devices)vehicleSelect.append(new Option(row.label,row.device_id));
      vehicleSelect.value=data.device?.device_id??"";
      vehicleMetrics.replaceChildren();
      if(!data.device){vehicleStatus.textContent=data.devices.length?"เลือกรถเพื่อดูข้อมูล":"ยังไม่มีรถในระบบ";return;}
      const fresh=(sample,seconds)=>sample&&data.now>=sample.sampled_ms&&data.now-sample.sampled_ms<=seconds*1000;
      const live=fresh(data.live,90)?data.live:null,thermal=fresh(data.thermal,180)?data.thermal:null;
      vehicleStatus.textContent=data.live?(live?"ONLINE · ข้อมูลล่าสุด ":"DATA STALE · ข้อมูลเก่า ")+bangkok.format(data.live.sampled_ms)+" · เวลาไทย":"NEVER SYNCED · ยังไม่มีข้อมูลรถ ตรวจ Device Token และสัญญาณ BYD จาก Smart EV → Cloud Sync";
      const rangeConfidence={estimated:"Estimated",learning:"Learning",insufficient_data:"Insufficient Data"};
      for(const [label,value] of [
        ["NAT Real Range",measure(live?.nat_range_km,"กม.")],
        ["Learned Consumption",measure(live?.learned_consumption,"kWh/100 กม.")],
        ["Data Confidence",rangeConfidence[live?.range_confidence]??"N/A"],
        ["รุ่นที่รายงานจากรถ",data.live?.nat_release&&data.live?.version_code?data.live.nat_release+" · "+data.live.version_code:"N/A"],["ODO",measure(live?.odometer_km,"กม.")],["SOC",measure(live?.soc,"%")],["ความเร็ว",measure(live?.speed_kmh,"กม./ชม.")],["ระยะคงเหลือ · BYD SDK",measure(live?.sdk_range_km,"กม.")],["แบตเมื่อถึง · Maps จากซิงก์ล่าสุด",measure(live?.arrival_soc,"%")],
        ["ระยะวันนี้",measure(data.day?.total_distance_km,"กม.")],["พลังงานสุทธิวันนี้",measure(data.day?.net_energy_kwh,"kWh")],
        ["ค่าไฟประมาณวันนี้",measure(data.day?.estimated_energy_cost_thb,"บาท")],["ระยะเดือนนี้",measure(data.month?.distance,"กม.")],
        ["ค่าไฟประมาณเดือนนี้",measure(data.month?.cost,"บาท")],["แบตแรงดันสูงเฉลี่ย",measure(thermal?.average_c,"°C")],
        ["อุณหภูมิมอเตอร์","N/A"],["สัญญาณอุณหภูมิ",thermal?"ล่าสุด":data.thermal?"ข้อมูลเก่า":"NO SIGNAL"],
        ["ประวัติวันนี้อัปเดต",data.day?.updated_at?bangkok.format(new Date(data.day.updated_at.replace(" ","T")+"Z")):"N/A"]
      ]){
        const card=element("article",undefined,"panel");
        card.append(element("span",label,"muted"),element("strong",value));
        vehicleMetrics.append(card);
      }
    }catch(error){if(ticket===generation){vehicleMetrics.replaceChildren();vehicleStatus.textContent=explain(error);}}
  }
  vehicleSelect.onchange=()=>run();
  async function refresh(ticket){
    const data=await api("/releases");
    if(ticket!==generation)return;
    if(!Array.isArray(data.releases))throw Error("ข้อมูลจากเซิร์ฟเวอร์ไม่ถูกต้อง");
    const rows=data.releases;
    const published=rows.filter(row=>row.published).sort((a,b)=>Number(b.version_code)-Number(a.version_code));
    el("latest").textContent=published[0]?.version||"ยังไม่เผยแพร่";
    el("pending").textContent=String(rows.filter(row=>!row.sha256&&!row.rejected).length);
    el("total").textContent=String(rows.length);
    el("verified").textContent=String(rows.filter(row=>row.sha256&&!row.rejected).length);
    const visible=view==="verify"?rows.filter(row=>!row.sha256):view==="published"?published:view==="overview"?rows.slice(0,6):rows;
    el("releases").replaceChildren();
    if(!visible.length)el("releases").append(element("p","ยังไม่มีรายการในหน้านี้","muted"));
    for(const row of visible){
      const card=element("article",undefined,"release");
      const state=row.published?"PUBLISHED":row.sha256?(row.published_ms?"UNPUBLISHED":"VERIFIED"):row.rejected?"REJECTED":row.verifying_ms&&Date.now()-row.verifying_ms<900000?"VERIFYING":"PENDING VERIFICATION";
      card.append(element("h3",row.version||"ฉบับร่าง"),element("span",state,"state"+(row.sha256?" ready":row.rejected?" failed":"")));
      card.append(element("p",mb(row.size)+(row.version_code?" · Build "+row.version_code:""),"muted"),element("p",row.notes||"ไม่มีรายละเอียด"));
      if(row.rejected&&row.rejection_reason)card.append(element("p",row.rejection_reason,"muted small"));
      if(row.sha256)card.append(element("p","SHA-256: "+row.sha256,"muted small"),element("p","ลายเซ็นผ่านการตรวจ · Android API "+row.min_sdk+(row.published_ms?" · "+bangkok.format(row.published_ms):""),"muted small"));
      const actions=element("div",undefined,"actions");
      actions.append(action("ดาวน์โหลด APK",()=>run(async()=>{
        const response=await request("/download/"+row.id,{credentials:"same-origin",cache:"no-store"});
        if(!response.ok){const error=Error("ดาวน์โหลดไม่สำเร็จ · HTTP "+response.status);error.status=response.status;throw error;}
        const url=URL.createObjectURL(await response.blob());const link=doc.createElement("a");link.href=url;link.download="NAT-Maps.apk";doc.body.append(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),30000);
      },"ดาวน์โหลดไฟล์…")));
      if(row.sha256)actions.append(action(row.published?"ยกเลิกเผยแพร่":"เผยแพร่",()=>run(()=>api("/releases/"+row.id+(row.published?"/unpublish":"/publish"),{method:"POST"}),"กำลังเปลี่ยนสถานะ…"),!row.published));
      card.append(actions);el("releases").append(card);
    }
    el("admin").hidden=false;el("login").hidden=true;session(true);
    if(reportView)await loadReport(ticket);else if(view==="overview")await refreshVehicle(ticket);
  }
  async function run(before=async()=>{},label="กำลังโหลดข้อมูล…"){
    if(busy)return;
    const ticket=++generation;controls(true);message(label);
    try{await before();if(ticket!==generation)return;await refresh(ticket);if(ticket===generation)message("พร้อมใช้งาน · เชื่อมต่อ OTA สำเร็จ","ok");}
    catch(error){if(ticket===generation){if(error.status===401){sessionActive=false;el("admin").hidden=true;el("login").hidden=false;el("releases").replaceChildren();session(false);selectView("overview");}message(explain(error),"error");}}
    finally{if(ticket===generation)controls(false);}
  }
  el("login").addEventListener("submit",async e=>{
    e.preventDefault();if(busy)return;
    const candidate=el("secret").value.trim();
    if(candidate.length<32||candidate.length>500||!/^[\x21-\x7e]+$/.test(candidate)){message("กรุณาวาง Admin Token ที่ถูกต้อง ไม่มีช่องว่างหรืออักขระพิเศษ","error");return;}
    el("secret").value="";el("secret").type="password";el("toggleSecret").textContent="แสดง";
    await run(async()=>{await api("/session",{method:"POST",headers:{Authorization:"Bearer "+candidate}});sessionActive=true;},"กำลังตรวจสอบสิทธิ์…");
  });
  el("toggleSecret").onclick=()=>{const input=el("secret");input.type=input.type==="password"?"text":"password";el("toggleSecret").textContent=input.type==="password"?"แสดง":"ซ่อน";};
  const pairingPanel=element("form");
  const pairingCode=element("input");
  pairingCode.placeholder="รหัสจับคู่จากรถ";
  pairingCode.setAttribute("aria-label","รหัสจับคู่จากรถ");
  pairingCode.maxLength=16;
  pairingCode.required=true;
  const pairingDevice=element("select");
  pairingDevice.setAttribute("aria-label","รถที่ลงทะเบียน");
  const pairingSubmit=element("button","อนุมัติจับคู่");
  pairingPanel.append(pairingCode,pairingDevice,pairingSubmit);
  pairingPanel.hidden=true;
  const pairingOpen=element("button","จับคู่รถ");
  pairingOpen.type="button";
  el("refresh").after(pairingOpen,pairingPanel);
  pairingOpen.onclick=async()=>{
    try{
      const {devices}=await api("/pair/devices");
      pairingDevice.replaceChildren(...devices.map(device=>{
        const option=element("option",device.label);
        option.value=device.device_id;
        return option;
      }));
      pairingPanel.hidden=false;
    }catch(error){message(explain(error),"error");}
  };
  pairingPanel.onsubmit=async event=>{
    event.preventDefault();
    const code=pairingCode.value.trim().toLowerCase();
    if(!/^[a-f0-9]{16}$/.test(code)||!pairingDevice.value)return;
    pairingSubmit.disabled=true;
    try{
      await api("/pair/approve",{method:"POST",headers:{"X-Pairing-Code":code,"X-Device-ID":pairingDevice.value}});
      pairingCode.value="";
      pairingPanel.hidden=true;
      message("อนุมัติแล้ว · รถจะเชื่อมต่อโดยอัตโนมัติ","ok");
    }catch(error){message(explain(error),"error");}
    finally{pairingSubmit.disabled=false;}
  };
  el("refresh").onclick=()=>run();
  for(const [name,entry] of Object.entries(views))el(entry[0]).onclick=()=>{if(!busy){selectView(name);run();}};
  el("theme").onclick=()=>doc.body.classList.toggle("light");
  el("logout").onclick=async()=>{if(busy)return;controls(true);try{await api("/session",{method:"DELETE"});}catch(error){message(explain(error),"error");return;}finally{controls(false);}++generation;sessionActive=false;el("releases").replaceChildren();el("reportTable").replaceChildren();reportRows=[];vehicleMetrics.replaceChildren();vehicleStatus.textContent="";vehicleSelect.replaceChildren(new Option("เลือกรถ",""));draft.reset();fileLabel();el("progress").hidden=true;el("admin").hidden=true;el("login").hidden=false;session(false);selectView("overview");message("ออกจากระบบแล้ว");};
  const reports={"live": ["Live Vehicle Dashboard", "daily"], "trips": ["Trip History", "trips"], "daily": ["Daily Report", "daily"], "monthly": ["Monthly Report", "daily"], "annual": ["Annual Report", "daily"], "energy": ["Energy Report", "daily"], "charging": ["Charging History", "charging"], "thermalLive": ["Thermal Monitor", "thermal"], "thermal": ["Thermal History", "thermal"], "sync": ["Cloud Sync", "daily"]};
  const dates=()=>new Date(Date.now()+25200000).toISOString().slice(0,10);
  const reportDevice=el("reportDevice"),from=el("reportFrom"),to=el("reportTo");
  async function loadReport(ticket){
    const active=reportView;
    const devices=await api("/overview");
    if(ticket!==generation||active!==reportView)return;
    const previous=reportDevice.value||vehicleSelect.value;
    reportDevice.replaceChildren(new Option("เลือกรถ",""));
    for(const row of devices.devices)reportDevice.append(new Option(row.label,row.device_id));
    reportDevice.value=devices.devices.some(row=>row.device_id===previous)?previous:devices.device?.device_id??"";
    const tableHost=el("reportTable"),status=el("reportStatus");
    tableHost.replaceChildren();reportRows=[];
    if(!reportDevice.value){status.textContent="เลือกรถเพื่อดูรายงาน";return;}
    if(["live","thermalLive","sync"].includes(active)){
      vehicleSelect.value=reportDevice.value;
      await refreshVehicle(ticket);
      return;
    }
    const data=await api("/reports?"+new URLSearchParams({device:reportDevice.value,from:from.value,to:to.value,kind:reports[active][1]}));
    if(ticket!==generation||active!==reportView)return;
    reportRows=data.rows;
    status.textContent=reportRows.length?reportRows.length+" รายการ · Asia/Bangkok"+(data.truncated?" · เลือกช่วงให้แคบลงเพื่อดูเพิ่ม":""):"NO DATA";
    if(!reportRows.length)return;
    const labels={driving_date:"วันที่",day:"วันที่",total_distance_km:"ระยะทาง กม.",net_energy_kwh:"พลังงานสุทธิ kWh",estimated_energy_cost_thb:"ค่าไฟประมาณ ฿",charging_cost_thb:"ค่าชาร์จที่บันทึก ฿",trip_count:"เที่ยว",average_c:"เฉลี่ย °C",highest_c:"สูงสุด °C",lowest_c:"ต่ำสุด °C",start_time:"เวลาเริ่ม",end_time:"เวลาสิ้นสุด",station_name:"สถานี",energy_added_kwh:"พลังงานเพิ่ม kWh"};
    const table=element("table"),head=table.createTHead().insertRow(),body=table.createTBody(),fields=Object.keys(reportRows[0]);
    for(const k of fields)head.append(element("th",labels[k]??k));
    for(const row of reportRows){
      const tr=body.insertRow();
      for(const k of fields){
        const value=row[k];
        tr.insertCell().textContent=value==null?(k==="station_name"?"UNKNOWN":"N/A"):typeof value==="number"?new Intl.NumberFormat("th-TH",{maximumFractionDigits:2}).format(value):k.endsWith("_time")&&Number.isFinite(Date.parse(value))?bangkok.format(new Date(value)):value;
      }
    }
    tableHost.append(table);
  }
  for(const [key,[title]] of Object.entries(reports))el("report-"+key).onclick=()=>{
    if(busy)return;
    selectView("overview");reportView=key;
    el("viewTitle").textContent=title;el("viewDesc").textContent="ข้อมูลที่บันทึกใน Cloud · เวลาไทย";
    el("reportPanel").hidden=false;el("summary").hidden=true;el("releasePanel").hidden=true;el("safetyNote").hidden=true;
    el("vehiclePanel").hidden=!["live","thermalLive","sync"].includes(key);
    from.value=key==="annual"?dates().slice(0,4)+"-01-01":key==="daily"?dates():dates().slice(0,7)+"-01";
    to.value=dates();run();
  };
  el("reportLoad").onclick=()=>run();
  reportDevice.onchange=()=>run();
  function exportReport(csv){
    if(!reportRows.length)return;
    const fields=Object.keys(reportRows[0]);
    const cell=value=>{const text=String(value??"");return '"'+((typeof value==="string"&&/^[=+@\-\t\r]/.test(text)?"'":"")+text.replaceAll('"','""'))+'"';};
    const output=csv?[fields.map(cell).join(","),...reportRows.map(row=>fields.map(k=>cell(row[k])).join(","))].join("\r\n"):JSON.stringify(reportRows,null,2);
    const link=element("a");link.href=URL.createObjectURL(new Blob([output],{type:csv?"text/csv":"application/json"}));link.download="NAT-"+reportView+(csv?".csv":".json");doc.body.append(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(link.href),30000);
  }
  el("reportCsv").onclick=()=>exportReport(true);
  el("reportJson").onclick=()=>exportReport(false);
  const drop=el("drop");drop.ondragover=e=>{e.preventDefault();drop.classList.add("active");};drop.ondragleave=()=>drop.classList.remove("active");
  drop.ondrop=e=>{e.preventDefault();drop.classList.remove("active");if(busy)return;if(e.dataTransfer.files.length===1){try{file.files=e.dataTransfer.files;fileLabel();}catch{message("โปรดเลือกไฟล์ด้วยปุ่มเลือกไฟล์","error");}}};
  file.onchange=fileLabel;
  draft.addEventListener("submit",async e=>{
    e.preventDefault();if(busy)return;
    const apk=file.files[0],notes=el("notes").value,chunk=8*1024*1024,progress=el("progress");
    if(!apk||!/\.apk$/i.test(apk.name)||apk.size===0||apk.size>32*chunk){message("กรุณาเลือกไฟล์ APK ขนาดไม่เกิน 256 MiB","error");return;}
    progress.hidden=false;progress.value=0;
    await run(async()=>{
      const {id,upload}=await api("/releases",{method:"POST"});const parts=[];
      for(let offset=0;offset<apk.size;offset+=chunk){const part=parts.length+1;parts.push(await api("/releases/"+id+"/parts?"+new URLSearchParams({upload,part}),{method:"PUT",body:apk.slice(offset,offset+chunk)}));progress.value=Math.min(100,Math.round((offset+chunk)*100/apk.size));message("อัปโหลด "+progress.value+"%");}
      await api("/releases/"+id+"/finish",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({upload,parts,notes})});draft.reset();fileLabel();selectView("verify");
    },"กำลังอัปโหลด…");
    progress.hidden=true;
  });
  schedule(()=>{if(sessionActive&&!busy&&!el("admin").hidden)run(undefined,"กำลังอัปเดตสถานะการตรวจ APK…");},15000);
  selectView("overview");session(false);controls(false);message("พร้อมเข้าสู่ระบบ");
  api("/releases").then(()=>{if(!busy&&!sessionActive){sessionActive=true;run();}}).catch(()=>{});
}
export const script='('+admin.toString()+')();';
