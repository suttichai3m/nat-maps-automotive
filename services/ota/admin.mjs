export const page=`<!doctype html><html lang="th"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>NAT Software Updates</title>
<main><h1>จัดการอัปเดต NAT Maps</h1><form id="login"><label>รหัสผู้ดูแล <input id="secret" type="password" autocomplete="off" required></label><button>เข้าสู่ระบบ</button></form>
<p id="status" role="status" aria-live="polite"></p><section id="admin" hidden><button id="logout">ออกจากระบบ</button>
<h2>บันทึกฉบับร่าง</h2><form id="draft"><label>ไฟล์ APK <input id="apk" type="file" accept=".apk" required></label><p><label>รายละเอียดรุ่น<br><textarea id="notes" maxlength="2000" rows="5"></textarea></label></p><button>อัปโหลดฉบับร่าง</button></form>
<h2>ประวัติเวอร์ชัน</h2><ul id="releases"></ul></section></main><script src="/admin.js"></script></html>`;
function admin(){
  const el=id=>document.getElementById(id);
  let token="", generation=0;
  async function api(path, options={}) {
    const res=await fetch(path,{...options,headers:{...options.headers,Authorization:"Bearer "+token}});
    if(!res.ok)throw Error("HTTP "+res.status);
    return res.json();
  }
  async function refresh(ticket){
    const data=await api("/releases");
    if(ticket!==generation)return;
    el("admin").hidden=false;el("login").hidden=true;el("releases").replaceChildren();
    for(const row of data.releases){
      const li=document.createElement("li");
      li.textContent=(row.version||row.id)+" · "+(row.published?"เผยแพร่แล้ว":row.sha256?"VERIFIED":row.rejected?"REJECTED":Date.now()-row.verifying_ms<900000?"VERIFYING":"PENDING VERIFICATION")+" · "+row.notes+" · "+row.size+" bytes"+(row.sha256?" · build "+row.version_code+" · SHA-256 "+row.sha256:"")+" ";
      const download=document.createElement("button");download.textContent="ดาวน์โหลด APK";download.onclick=async()=>{
        const response=await fetch("/download/"+row.id,{headers:{Authorization:"Bearer "+token}});
        if(!response.ok){el("status").textContent="HTTP "+response.status;return;}
        const url=URL.createObjectURL(await response.blob());const link=document.createElement("a");link.href=url;link.download="NAT-Maps.apk";link.click();setTimeout(()=>URL.revokeObjectURL(url),30000);
      };li.append(download);
      if(row.sha256){
        const button=document.createElement("button");button.textContent=row.published?"ยกเลิกเผยแพร่":"เผยแพร่";
        button.onclick=()=>run(async()=>{await api("/releases/"+row.id+(row.published?"/unpublish":"/publish"),{method:"POST"});});
        li.append(button);
      }
      el("releases").append(li);
    }
  }
  async function run(before=async()=>{}){
    const ticket=++generation;el("status").textContent="กำลังดำเนินการ";
    try{await before();if(ticket!==generation)return;await refresh(ticket);if(ticket===generation)el("status").textContent="พร้อม";}
    catch(error){if(ticket===generation)el("status").textContent=error.message;}
  }
  el("login").onsubmit=e=>{e.preventDefault();token=el("secret").value;el("secret").value="";run();};
  el("logout").onclick=()=>{++generation;token="";el("releases").replaceChildren();el("draft").reset();el("admin").hidden=true;el("login").hidden=false;el("status").textContent="";};
  const draft=el("draft"),file=el("apk");
  draft.ondragover=e=>e.preventDefault();
  draft.ondrop=e=>{e.preventDefault();if(e.dataTransfer.files.length===1)file.files=e.dataTransfer.files;};
  setInterval(()=>{if(token&&!el("admin").hidden&&!draft.querySelector("button").disabled)refresh(generation).catch(()=>{});},15000);
  el("draft").onsubmit=e=>{e.preventDefault();const button=el("draft").querySelector("button");if(button.disabled)return;button.disabled=true;
    run(async()=>{
      const apk=el("apk").files[0], notes=el("notes").value, chunk=8*1024*1024;
      if(!apk||apk.size===0||apk.size>32*chunk)throw Error("รองรับ APK สูงสุด 256 MiB");
      const {id,upload}=await api("/releases",{method:"POST"});
      const parts=[];
      for(let offset=0;offset<apk.size;offset+=chunk){
        const part=parts.length+1;
        parts.push(await api("/releases/"+id+"/parts?"+new URLSearchParams({upload,part}),{
          method:"PUT",body:apk.slice(offset,offset+chunk)
        }));
        el("status").textContent="อัปโหลด "+Math.min(100,Math.round((offset+chunk)*100/apk.size))+"%";
      }
      await api("/releases/"+id+"/finish",{method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({upload,parts,notes})});
      el("draft").reset();
    }).finally(()=>{button.disabled=false;});
  };
}
export const script="("+admin.toString()+")();";
