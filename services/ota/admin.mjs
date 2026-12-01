export const page="<!doctype html>\n<html lang=\"th\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta name=\"color-scheme\" content=\"dark\"><title>NAT Maps | OTA Control Center</title><link rel=\"stylesheet\" href=\"/admin.css?v=2\"><script defer src=\"/admin.js?v=2\"></script></head>\n<body><header class=\"top\"><div class=\"brand\"><span class=\"brand-mark\" aria-hidden=\"true\">N</span><div><strong>NAT MAPS</strong><small>SOFTWARE UPDATE CENTER</small></div></div><span class=\"private\">PRIVATE ADMIN</span></header>\n<main class=\"shell\"><section class=\"intro\"><p class=\"eyebrow\">AUTOMOTIVE SOFTWARE</p><h1>จัดการอัปเดต NAT Maps</h1><p class=\"muted\">อัปโหลด ตรวจสอบ และเผยแพร่ซอฟต์แวร์สำหรับ BYD Seal</p></section>\n<form id=\"login\" class=\"panel login\" method=\"post\" action=\"/admin\"><p class=\"eyebrow\">SECURE ACCESS</p><h2>เข้าสู่ระบบผู้ดูแล</h2><p class=\"muted\">ใช้ Admin Token ของ NAT OTA เท่านั้น</p><label for=\"secret\">รหัสผู้ดูแล</label><div class=\"password\"><input id=\"secret\" type=\"password\" autocomplete=\"off\" autocapitalize=\"none\" spellcheck=\"false\" required placeholder=\"วาง Admin Token\"><button id=\"toggleSecret\" type=\"button\" class=\"secondary\" disabled>แสดง</button></div><button id=\"loginButton\" class=\"primary full\" type=\"submit\" disabled>เข้าสู่ระบบ</button><p class=\"muted small\">รหัสใช้เพื่อยืนยันสิทธิ์กับเซิร์ฟเวอร์ ไม่ถูกจัดเก็บในเบราว์เซอร์</p></form>\n<p id=\"status\" class=\"status\" role=\"status\" aria-live=\"polite\">กำลังเริ่มระบบ… หากข้อความนี้ไม่เปลี่ยน โปรดรีเฟรชหน้า หรือเปิดด้วย Safari / Chrome โดยตรง</p><noscript><p class=\"status error\">เบราว์เซอร์ปิด JavaScript กรุณาเปิดใช้งานก่อนเข้าสู่ระบบ</p></noscript>\n<section id=\"admin\" hidden><div class=\"toolbar\"><span class=\"eyebrow\">RELEASE MANAGEMENT</span><div class=\"actions\"><button id=\"refresh\" class=\"secondary\" type=\"button\">รีเฟรช</button><button id=\"logout\" class=\"secondary\" type=\"button\">ออกจากระบบ</button></div></div>\n<div class=\"summary\"><article class=\"panel\"><span class=\"muted\">เวอร์ชันที่เผยแพร่</span><strong id=\"latest\">—</strong></article><article class=\"panel\"><span class=\"muted\">รอตรวจสอบ</span><strong id=\"pending\">—</strong></article><article class=\"panel\"><span class=\"muted\">จำนวนรายการที่แสดง</span><strong id=\"total\">—</strong></article></div>\n<div class=\"panel\"><p class=\"eyebrow\">NEW RELEASE</p><h2>อัปโหลด APK</h2><form id=\"draft\"><label id=\"drop\" class=\"drop\" for=\"apk\"><strong>เลือกไฟล์ หรือลาก APK มาวาง</strong><span id=\"fileName\" class=\"muted\">รองรับไฟล์ .apk สูงสุด 256 MiB</span><input id=\"apk\" type=\"file\" accept=\".apk\" required></label><label for=\"notes\">รายละเอียดเวอร์ชัน</label><textarea id=\"notes\" maxlength=\"2000\" rows=\"4\" placeholder=\"ฟีเจอร์ใหม่และรายการแก้ไข\"></textarea><progress id=\"progress\" max=\"100\" value=\"0\" hidden></progress><button id=\"uploadButton\" class=\"primary\" type=\"submit\">อัปโหลดฉบับร่าง</button><p class=\"muted small\">ระบบตรวจสอบลายเซ็นก่อนเปิดให้เผยแพร่ หากตัวตรวจบน Mac ออฟไลน์ ไฟล์จะยังอยู่ในคิว</p></form></div>\n<div class=\"panel\"><p class=\"eyebrow\">RELEASE HISTORY</p><h2>ประวัติเวอร์ชัน</h2><div id=\"releases\" class=\"releases\"></div></div></section></main><footer>NAT Maps Automotive · Private OTA management</footer></body></html>";
export const style=":root{font-family:system-ui,-apple-system,BlinkMacSystemFont,\"Segoe UI\",sans-serif;color:#e7eefb;background:#091321;color-scheme:dark;line-height:1.55;--muted:#9bafc8;--line:#2a3b50;--blue:#67b5ff}*{box-sizing:border-box}[hidden]{display:none!important}body{margin:0;min-height:100vh;background:radial-gradient(ellipse at 85% 0%,#173452 0%,#091321 48%)}.top{display:flex;justify-content:space-between;align-items:center;padding:18px clamp(16px,5vw,64px);border-bottom:1px solid var(--line);background:#0b1725}.brand{display:flex;align-items:center;gap:12px;letter-spacing:.06em}.brand-mark{display:grid;place-items:center;width:40px;height:40px;border-radius:12px;background:#2a75bb;font-size:23px;font-weight:800;color:white}.brand small{display:block;font-size:10px;color:var(--muted)}.private,.eyebrow{font-size:11px;font-weight:700;letter-spacing:.13em;color:var(--blue)}.shell{max-width:1080px;margin:0 auto;padding:32px 20px 54px}.intro{margin-bottom:24px}.intro h1{font-size:clamp(26px,4vw,38px);margin:0}.intro p{margin:5px 0}.panel{border:1px solid var(--line);border-radius:16px;background:#112034;padding:24px;box-shadow:0 12px 32px #0002;margin-bottom:18px}.login{max-width:480px;margin:32px auto 14px}.panel h2{margin:3px 0 12px;font-size:22px}.muted{color:var(--muted)}.small{font-size:13px}label{display:block;font-weight:600;margin:14px 0 8px}.password{display:flex;gap:8px;align-items:stretch}input,textarea{width:100%;min-width:0;padding:12px;border:1px solid #40536d;border-radius:9px;background:#0a1625;color:inherit;font:inherit}textarea{resize:vertical}button{font:inherit;font-weight:650;padding:10px 16px;min-height:44px;border:1px solid transparent;border-radius:9px;cursor:pointer;white-space:normal}button:disabled{cursor:not-allowed;opacity:.48}button:focus-visible,input:focus-visible,textarea:focus-visible{outline:2px solid #8bccff;outline-offset:3px}.primary{background:#86c6ff;color:#08192c}.primary:not(:disabled):hover{background:#b4ddff}.secondary{background:#172b42;border-color:#3b506a;color:#e1edfa}.full{width:100%;margin-top:18px}.status{padding:12px 16px;border:1px solid var(--line);background:#102036;border-radius:10px;overflow-wrap:anywhere}.status.error{color:#ffc2be;border-color:#954e55}.status.ok{color:#a4edce}.toolbar,.actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}.toolbar{justify-content:space-between;margin:20px 0 14px}.summary{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:12px}.summary .panel{padding:18px}.summary strong{display:block;font-size:clamp(20px,3vw,30px);overflow-wrap:anywhere}.drop{border:1px dashed #5e86ab;border-radius:12px;padding:20px;background:#0c1b2d;cursor:pointer}.drop span{display:block;margin:5px 0 12px;font-size:13px}.drop.active{border-color:#9bd4ff;background:#193956}.drop input{padding:8px}.drop input::file-selector-button{background:#294d72;color:#fff;border:0;border-radius:5px;padding:8px}.releases{display:grid;gap:12px}.release{border:1px solid var(--line);border-radius:12px;background:#0d1a2b;padding:16px;overflow-wrap:anywhere}.release h3{margin:0;font-size:19px}.release p{margin:8px 0;white-space:pre-wrap}.release .actions{margin-top:12px}.state{display:inline-block;border-radius:6px;padding:3px 8px;border:1px solid #51647b;font-size:12px;font-weight:700;color:#d4e3f3}.state.ready{color:#a4edce;border-color:#397b61}.state.failed{color:#ffc2be;border-color:#954e55}progress{display:block;width:100%;margin:12px 0;accent-color:#67b5ff}footer{text-align:center;color:var(--muted);font-size:12px;padding:20px;border-top:1px solid var(--line)}@media(max-width:600px){.top{padding:14px}.private{font-size:9px}.shell{padding:20px 14px}.panel{padding:18px}.summary{grid-template-columns:1fr}.summary .panel{margin-bottom:0}.summary{margin-bottom:16px}.actions button{flex:1}.login{margin-top:20px}}";
function admin(doc=document, request=fetch, schedule=setInterval) {
  const el=id=>doc.getElementById(id);
  let token="",generation=0,busy=false;
  const draft=el("draft"),file=el("apk"),status=el("status");
  function message(text,type=""){status.textContent=text;status.className="status"+(type?" "+type:"");}
  function controls(value){busy=value;for(const id of ["loginButton","logout","refresh","uploadButton","toggleSecret"])el(id).disabled=value;el("secret").disabled=value;}
  function explain(error){if(error.status===401)return "รหัสผู้ดูแลไม่ถูกต้อง หรือสิทธิ์หมดอายุ กรุณาคัดลอก Admin Token ใหม่";if(error.status===403)return "ไม่มีสิทธิ์ดำเนินการ";if(error.status===409)return "สถานะรายการเปลี่ยนแล้ว กรุณารีเฟรช";if(error.status===503)return "บริการ OTA ไม่พร้อมใช้งาน กรุณาลองใหม่";return error.message||"เชื่อมต่อเซิร์ฟเวอร์ไม่ได้";}
  async function api(path, options={}) {
    let res;
    try{res=await request(path,{...options,cache:"no-store",headers:{...options.headers,Authorization:"Bearer "+token}});}
    catch{throw Error("เชื่อมต่อเซิร์ฟเวอร์ไม่ได้ กรุณาตรวจอินเทอร์เน็ตหรือเปิด Safari / Chrome โดยตรง");}
    if(!res.ok){const error=Error("HTTP "+res.status);error.status=res.status;throw error;}
    return res.json();
  }
  function element(tag,text,klass){const item=doc.createElement(tag);if(text!==undefined)item.textContent=String(text);if(klass)item.className=klass;return item;}
  function action(text,fn,primary=false){const button=element("button",text,primary?"primary":"secondary");button.type="button";button.onclick=fn;return button;}
  function mb(size){return Number.isFinite(Number(size))?(Number(size)/1048576).toFixed(1)+" MiB":"—";}
  function fileLabel(){const apk=file.files[0];el("fileName").textContent=apk?apk.name+" · "+mb(apk.size):"รองรับไฟล์ .apk สูงสุด 256 MiB";}
  async function refresh(ticket){
    const data=await api("/releases");
    if(ticket!==generation)return;
    if(!Array.isArray(data.releases))throw Error("ข้อมูลจากเซิร์ฟเวอร์ไม่ถูกต้อง");
    const rows=data.releases;
    const published=rows.filter(row=>row.published).sort((a,b)=>Number(b.version_code)-Number(a.version_code));
    el("latest").textContent=published[0]?.version||"ยังไม่เผยแพร่";
    el("pending").textContent=String(rows.filter(row=>!row.sha256&&!row.rejected).length);
    el("total").textContent=String(rows.length);
    el("releases").replaceChildren();
    if(!rows.length)el("releases").append(element("p","ยังไม่มีไฟล์ APK","muted"));
    for(const row of rows){
      const card=element("article",undefined,"release");
      const state=row.published?"PUBLISHED":row.sha256?"VERIFIED":row.rejected?"REJECTED":row.verifying_ms&&Date.now()-row.verifying_ms<900000?"VERIFYING":"PENDING VERIFICATION";
      card.append(element("h3",row.version||"ฉบับร่าง"),element("span",state,"state"+(row.sha256?" ready":row.rejected?" failed":"")));
      card.append(element("p",mb(row.size)+(row.version_code?" · Build "+row.version_code:""),"muted"),element("p",row.notes||"ไม่มีรายละเอียด"));
      if(row.sha256)card.append(element("p","SHA-256: "+row.sha256,"muted small"));
      const actions=element("div",undefined,"actions");
      actions.append(action("ดาวน์โหลด APK",()=>run(async()=>{
        const response=await request("/download/"+row.id,{headers:{Authorization:"Bearer "+token},cache:"no-store"});
        if(!response.ok){const error=Error("ดาวน์โหลดไม่สำเร็จ · HTTP "+response.status);error.status=response.status;throw error;}
        const url=URL.createObjectURL(await response.blob());const link=doc.createElement("a");link.href=url;link.download="NAT-Maps.apk";doc.body.append(link);link.click();link.remove();setTimeout(()=>URL.revokeObjectURL(url),30000);
      },"ดาวน์โหลดไฟล์…")));
      if(row.sha256)actions.append(action(row.published?"ยกเลิกเผยแพร่":"เผยแพร่",()=>run(()=>api("/releases/"+row.id+(row.published?"/unpublish":"/publish"),{method:"POST"}),"กำลังเปลี่ยนสถานะ…"),!row.published));
      card.append(actions);el("releases").append(card);
    }
    el("admin").hidden=false;el("login").hidden=true;
  }
  async function run(before=async()=>{},label="กำลังโหลดข้อมูล…"){
    if(busy)return;
    const ticket=++generation;controls(true);message(label);
    try{await before();if(ticket!==generation)return;await refresh(ticket);if(ticket===generation)message("พร้อมใช้งาน · เชื่อมต่อ OTA สำเร็จ","ok");}
    catch(error){if(ticket===generation){if(error.status===401){token="";el("admin").hidden=true;el("login").hidden=false;el("releases").replaceChildren();}message(explain(error),"error");}}
    finally{if(ticket===generation)controls(false);}
  }
  el("login").addEventListener("submit",async e=>{
    e.preventDefault();if(busy)return;
    const candidate=el("secret").value.trim();
    if(candidate.length<32||candidate.length>500||!/^[\x21-\x7e]+$/.test(candidate)){message("กรุณาวาง Admin Token ที่ถูกต้อง ไม่มีช่องว่างหรืออักขระพิเศษ","error");return;}
    token=candidate;el("secret").value="";el("secret").type="password";el("toggleSecret").textContent="แสดง";
    await run(undefined,"กำลังตรวจสอบสิทธิ์…");
  });
  el("toggleSecret").onclick=()=>{const input=el("secret");input.type=input.type==="password"?"text":"password";el("toggleSecret").textContent=input.type==="password"?"แสดง":"ซ่อน";};
  el("refresh").onclick=()=>run();
  el("logout").onclick=()=>{if(busy)return;++generation;token="";el("releases").replaceChildren();draft.reset();fileLabel();el("progress").hidden=true;el("admin").hidden=true;el("login").hidden=false;message("ออกจากระบบแล้ว");};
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
      await api("/releases/"+id+"/finish",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({upload,parts,notes})});draft.reset();fileLabel();
    },"กำลังอัปโหลด…");
    progress.hidden=true;
  });
  schedule(()=>{if(token&&!busy&&!el("admin").hidden)run(undefined,"กำลังอัปเดตสถานะการตรวจ APK…");},15000);
  controls(false);message("พร้อมเข้าสู่ระบบ");
}
export const script='('+admin.toString()+')();';
