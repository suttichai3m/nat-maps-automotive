# NAT Maps V5.2 · Progress

## Phase 1 · ต้นเหตุและหลักฐาน

- ไฟล์ V5.1 บน Desktop ตรงกับ APK ที่ส่งมอบ SHA-256 `2b27db96764d64b5b50d6d04557f2eabe0dbf5b02e27fa33d2ae40b085cef484` และซอร์สมาจาก `9e9b8713ecdfa7c4e7c2d32eef03cd77c9c74926`
- ซอร์ส V5.1 จำกัด Upcoming ไว้ที่หนึ่งรายการด้วย `Math.min(1,…)` และยึดความสูง timeline ไว้ 48 dp การตัดจำนวน downstream นี้ยืนยันได้จากซอร์ส ส่วนสาเหตุที่รถบางครั้งแสดงเฉพาะ Primary ยังต้องใช้ข้อมูลจาก Native Hook และ Inspector บนรถ
- DEX ของ Maps 26.10.120003.E ยืนยันว่า `nbm.k` เป็น `nby[]` และ constructor ของ `nbm` เชื่อมสมาชิกตามลำดับด้วย `nby.J/K` โปรแกรมเดิมอ่านจาก chain อย่างเดียว
- ช่องยอดจ่ายเดิมตั้งตัวกรอง numeric และแทนจุลภาคทุกตัวด้วยจุด จึงปฏิเสธค่าที่มีตัวคั่นหลักพัน โหมดเริ่มต้นเดิมยังใช้ราคาต่อ kWh ส่วนสาเหตุที่ DiLink ไม่เปิด IME ต้องทดสอบบนรถ

## Phase 2 · การแก้ไข

- ใช้ Route Array จาก Active Native Progress ก่อน chain จำกัด Upcoming ตามค่าที่บันทึกและจำนวนจริง หยุดใช้ snapshot เมื่อ reroute, GPS เปลี่ยนสถานะ, route ไม่ตรง หรือหมดอายุ
- ปรับเวกเตอร์ลูกศรจากแนวทาง Canvas Path เดิม เพิ่มเมนู Navigation Display และ Inspector พร้อมส่งออกรายงานผ่าน Android share sheet
- แก้การรับยอดจ่าย เพิ่ม numeric keypad สำรอง และเก็บใบเสร็จกลับเข้า SQLite ผ่านเส้นทางเดิม
- ให้ค่าที่อ่านอย่างเดียวแสดงต่อเนื่องตาม layout ที่บันทึกและข้อมูลที่มี จำกัดเฉพาะการแก้ไขและการสั่งงานตาม OEM UX policy

## Phase 3 · ทดสอบ

- รันทดสอบ JVM สำหรับ Route Array ที่ไม่มี chain, progress promotion, distance reference, ลำดับซ้ำ, stale, reroute และตัวเลขค่าใช้จ่ายแล้ว
- ทดสอบ Android Runtime บน BYD, เส้นทางจริงอย่างน้อยห้าจุด, IME, OEM safety และความเสถียรต่อเนื่องตามรอบที่กำหนดแยกจากผลจำลอง
