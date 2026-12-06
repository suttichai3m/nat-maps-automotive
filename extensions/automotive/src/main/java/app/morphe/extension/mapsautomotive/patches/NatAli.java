package app.morphe.extension.mapsautomotive.patches;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Explicit, bounded voice session. Local data never sent automatically; no vehicle write actions. */
final class NatAli {
 private static final String PREF="nat_ali_ai";
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final int MIC_REQUEST=0x4a11;
 private final Activity a;
 private final SharedPreferences prefs;
 private final boolean english;
 private final long routeSession;
 private AlertDialog dialog;
 private TextView status,reply;
 private EditText input;
 private Button mic,send;
 private SpeechRecognizer recognizer;
 private TextToSpeech tts;
 private boolean speechReady,busy,listening;
 private volatile boolean closed;
 private HttpsURLConnection connection;
 private String pendingPlace;
 private long confirmUntil;
 private NatAli(Activity a) {
  this.a=a; prefs=a.getSharedPreferences(PREF,0);
  english="en-US".equals(prefs.getString("language","th-TH"));
  View root=a.getWindow().peekDecorView();
  NatPrediction.Snapshot f=NatPrediction.freshSnapshot();
  routeSession=root!=null&&f!=null&&NatNavigationCard.matchesForecast(root,f)?f.session:-1;
 }
 static void show(Activity a){
  if(a==null||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;
  try {new NatAli(a).open();} catch(RuntimeException e){Toast.makeText(a,"ALI unavailable",Toast.LENGTH_SHORT).show();}
 }
 private String tr(String th,String en){return english?en:th;}
 private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private void open(){
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(10),dp(18),dp(12));
  status=new TextView(a);status.setText(tr("พร้อม • กดไมค์เพื่อพูด","Ready • tap microphone"));box.addView(status);
  reply=new TextView(a);reply.setTextSize(20);reply.setPadding(0,dp(12),0,dp(12));reply.setText(tr("สวัสดีครับ ผมอาลี","Hello, I'm ALI"));box.addView(reply);
  input=new EditText(a);input.setSingleLine(true);input.setHint(tr("คำสั่งหรือคำถาม","Command or question"));input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(600)});box.addView(input);
  LinearLayout row=new LinearLayout(a);box.addView(row);
  mic=new Button(a);mic.setText(tr("พูด","Speak"));row.addView(mic,new LinearLayout.LayoutParams(0,dp(52),1));
  send=new Button(a);send.setText(tr("ส่ง","Send"));row.addView(send,new LinearLayout.LayoutParams(0,dp(52),1));
  dialog=new AlertDialog.Builder(a).setTitle("ALI • NAT Maps AI").setView(box).setNegativeButton(tr("ปิด","Close"),null).setNeutralButton(tr("ตั้งค่า AI","AI setup"),(d,w)->MAIN.postDelayed(()->settings(a),120)).create();
  dialog.setOnDismissListener(d->close());
  mic.setOnClickListener(v->listen());send.setOnClickListener(v->submit(input.getText().toString()));
  dialog.show();
  try{tts=new TextToSpeech(a.getApplicationContext(),result->MAIN.post(()->{if(!closed&&tts!=null&&result==TextToSpeech.SUCCESS){int supported=tts.setLanguage(Locale.forLanguageTag(english?"en-US":"th-TH"));speechReady=supported>=0;tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());}}));}catch(RuntimeException ignored){}
 }
 private static void settings(Activity a){
  if(a.isFinishing()||a.isDestroyed())return;
  SharedPreferences p=a.getSharedPreferences(PREF,0);
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);int pad=Math.round(16*a.getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
  TextView note=new TextView(a);note.setText("ตั้งค่าขณะจอด • Worker HTTPS + device token (ไม่ใช่ OpenAI Key)\nคำถามทั่วไปจะถูกส่งไปยัง OpenAI เมื่อเปิด AI Cloud เท่านั้น");box.addView(note);
  EditText endpoint=new EditText(a);endpoint.setSingleLine();endpoint.setHint("https://nat-ali-ai.example.workers.dev");endpoint.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);endpoint.setText(p.getString("endpoint",""));box.addView(endpoint);
  EditText token=new EditText(a);token.setHint("ALI_DEVICE_TOKEN");token.setSingleLine();token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);box.addView(token);
  CheckBox cloud=new CheckBox(a);cloud.setText("อนุญาตส่งคำถามให้ GPT / AI Cloud");cloud.setChecked(p.getBoolean("cloud",false));box.addView(cloud);
  CheckBox en=new CheckBox(a);en.setText("English voice");en.setChecked("en-US".equals(p.getString("language","th-TH")));box.addView(en);
  AlertDialog settings=new AlertDialog.Builder(a).setTitle("ALI connection").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
  settings.show();
  settings.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String url=endpoint.getText().toString().trim().replaceAll("/+$",""), next=token.getText().toString().trim();
   String old=p.getString("endpoint","");String stored=readToken(p);
   if(next.isEmpty()&&url.equals(old))next=stored;
   if(!url.isEmpty()&&!validEndpoint(url)){endpoint.setError("HTTPS workers.dev only");return;}
   if(cloud.isChecked()&&(!validEndpoint(url)||!validToken(next))){token.setError("ต้องตั้ง Worker และ device token 32+ ตัวอักษร");return;}
   if(!next.isEmpty()&&!validToken(next)){token.setError("Invalid token (not OpenAI Key)");return;}
   String encrypted;try{encrypted=sealToken(next);}catch(Exception e){token.setError("Device Keystore unavailable");return;}
   boolean saved=p.edit().putString("endpoint",url).putString("device_token_encrypted",encrypted).remove("device_token").putBoolean("cloud",cloud.isChecked()).putString("language",en.isChecked()?"en-US":"th-TH").commit();
   if(saved)settings.dismiss();else token.setError("Save failed");
  });
 }
 private static boolean validEndpoint(String s){return s.matches("https://[a-zA-Z0-9][a-zA-Z0-9.-]*\\.workers\\.dev");}
 private static boolean validToken(String s){return s.matches("[a-zA-Z0-9_-]{32,128}")&&!s.startsWith("sk-");}
 private static final String KEY_ALIAS="nat_ali_device_token_v1";
 private static javax.crypto.SecretKey localKey() throws Exception {
  java.security.KeyStore ks=java.security.KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  java.security.Key key=ks.getKey(KEY_ALIAS,null);
  if(key instanceof javax.crypto.SecretKey)return (javax.crypto.SecretKey)key;
  javax.crypto.KeyGenerator g=javax.crypto.KeyGenerator.getInstance("AES","AndroidKeyStore");
  g.init(new android.security.keystore.KeyGenParameterSpec.Builder(KEY_ALIAS,android.security.keystore.KeyProperties.PURPOSE_ENCRYPT|android.security.keystore.KeyProperties.PURPOSE_DECRYPT).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build());
  return g.generateKey();
 }
 private static String sealToken(String token)throws Exception{
  if(token.isEmpty())return "";
  javax.crypto.Cipher c=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
  c.init(javax.crypto.Cipher.ENCRYPT_MODE,localKey());
  return android.util.Base64.encodeToString(c.getIV(),android.util.Base64.NO_WRAP)+":"+android.util.Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),android.util.Base64.NO_WRAP);
 }
 private static String readToken(SharedPreferences p){
  try{
   String[] parts=p.getString("device_token_encrypted","").split(":");if(parts.length!=2)return "";
   javax.crypto.Cipher c=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
   c.init(javax.crypto.Cipher.DECRYPT_MODE,localKey(),new javax.crypto.spec.GCMParameterSpec(128,android.util.Base64.decode(parts[0],android.util.Base64.NO_WRAP)));
   return new String(c.doFinal(android.util.Base64.decode(parts[1],android.util.Base64.NO_WRAP)),StandardCharsets.UTF_8);
  }catch(Exception e){return "";}
 }
 private void listen(){
  if(closed||busy||listening)return;
  if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   try{a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQUEST);}catch(RuntimeException ignored){}
   status.setText(tr("อนุญาตไมค์แล้วกดพูดอีกครั้ง","Allow microphone and tap Speak again"));return;
  }
  if(!SpeechRecognizer.isRecognitionAvailable(a)){status.setText(tr("ไม่มีระบบรู้จำเสียง • ใช้ข้อความแทน","Speech service unavailable • type instead"));return;}
  try{
   if(tts!=null)tts.stop();
   recognizer=SpeechRecognizer.createSpeechRecognizer(a);
   recognizer.setRecognitionListener(new RecognitionListener(){
    public void onReadyForSpeech(Bundle p){if(!closed)status.setText(tr("กำลังฟัง…","Listening…"));}
    public void onBeginningOfSpeech(){} public void onRmsChanged(float r){} public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){if(!closed)status.setText(tr("กำลังประมวลผล","Recognizing"));}
    public void onError(int code){if(!closed){stopRecognition();status.setText(tr("รับเสียงไม่ได้ • ลองใหม่หรือพิมพ์","Speech failed • retry or type"));}}
    public void onResults(Bundle data){if(closed)return;ArrayList<String> r=data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);stopRecognition();if(r!=null&&!r.isEmpty()){input.setText(r.get(0));submit(r.get(0));}else status.setText("No speech");}
    public void onPartialResults(Bundle b){} public void onEvent(int t,Bundle p){}
   });
   Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
   i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
   i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,english?"en-US":"th-TH");
   i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
   listening=true;send.setEnabled(false);mic.setEnabled(false);recognizer.startListening(i);
   final SpeechRecognizer session=recognizer;
   MAIN.postDelayed(()->{if(!closed&&session==recognizer){stopRecognition();status.setText(tr("หมดเวลารับเสียง","Speech timed out"));}},18000);
  }catch(RuntimeException e){stopRecognition();status.setText("Speech service unavailable");}
 }
 private void stopRecognition(){SpeechRecognizer r=recognizer;recognizer=null;listening=false;if(r!=null){try{r.cancel();r.destroy();}catch(RuntimeException ignored){}}if(!closed){send.setEnabled(!busy);mic.setEnabled(!busy);}}
 private void say(String s){if(closed||a.isDestroyed()||a.isFinishing())return;reply.setText(s);status.setText(tr("พร้อม","Ready"));if(tts!=null&&speechReady){try{tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"nat-ali");}catch(RuntimeException ignored){}}}
 private String percent(double x){return String.format(Locale.ROOT,"%.0f%%",x);}
 private String unavailable(){return tr("ยังไม่มีข้อมูลรถหรือเส้นทางที่ยืนยันได้ในขณะนี้ครับ","Verified vehicle or route data is not available.");}
 private void submit(String raw){
  if(closed||busy||listening||a.isFinishing()||a.isDestroyed())return;
  String q=raw.trim();if(q.isEmpty()||q.length()>600)return;
  String s=q.toLowerCase(Locale.ROOT).replaceAll("[?？.!。]","").trim();
  if(pendingPlace!=null){
   String place=pendingPlace;pendingPlace=null;
   if(s.equals("ยืนยัน")||s.equals("confirm")||s.equals("yes")){if(android.os.SystemClock.elapsedRealtime()<=confirmUntil)navigate(place);else say(tr("หมดเวลายืนยัน กรุณาสั่งเส้นทางใหม่","Confirmation expired. Request the route again."));return;}
   if(s.equals("ยกเลิก")||s.equals("cancel")){say(tr("ยกเลิกแล้วครับ","Cancelled."));return;}
  }
  if(s.equals("กลับบ้าน")||s.equals("พาฉันกลับบ้าน")||s.equals("พากลับบ้าน")||s.equals("go home")||s.equals("navigate home")){confirmPlace("home");return;}
  if(s.equals("ไปทำงาน")||s.equals("พาฉันไปที่ทำงาน")||s.equals("go to work")||s.equals("navigate to work")){confirmPlace("work");return;}
  if(s.contains("หาที่ชาร์จ")||s.contains("หาสถานีชาร์จ")||s.equals("find charging stations")){
   say(tr("จะเปิดการค้นหาจุดชาร์จใน Maps โปรดยืนยันด้วยปุ่มบนหน้าจอเมื่อปลอดภัย","Open Maps charging search when safe."));
   new AlertDialog.Builder(a).setMessage(tr("เปิด Native Maps ค้นหาจุดชาร์จ?","Open native charger search?")).setNegativeButton("Cancel",null).setPositiveButton("Open",(d,w)->{dialog.dismiss();MAIN.postDelayed(()->{if(!a.isDestroyed()&&!a.isFinishing()&&a.hasWindowFocus())NatMinimalEv.nearby(a);},250);}).show();return;
  }
  if(s.contains("แบต")||s.contains("battery")||s.contains("soc")){
   if(s.contains("ปลายทาง")||s.contains("ไปถึง")||s.contains("arrival")||s.contains("destination")){
    NatPrediction.Snapshot f=NatPrediction.freshSnapshot();
    say(routeSession>=0&&f!=null&&f.session==routeSession&&!NatNativeGuidance.rerouting()&&!NatNativeGuidance.verifiedIdle()?tr("คาดว่าแบตที่ปลายทาง "+f.google+"% ครับ","Estimated destination battery "+f.google+" percent."):unavailable());return;
   }
   NatV33Telemetry.Fast f=NatV33Telemetry.fast();NatV36Daily.Energy e=NatV36Daily.energy();
   double soc=f!=null&&BydBatteryPatch.isActive()?f.soc:e==null?Double.NaN:e.soc;
   say(Double.isFinite(soc)&&soc>=0&&soc<=100?tr("แบตเตอรี่ปัจจุบัน "+percent(soc)+" ครับ","Current battery "+percent(soc)+"."):unavailable());return;
  }
  if(s.contains("เลี้ยว")||s.contains("maneuver")||s.contains("next turn")){
   NatNativeGuidance.Snapshot n=NatNativeGuidance.fresh();
   if(n==null){say(unavailable());return;}
   // Native labels are Thai; preserve order and never create missing maneuvers.
   String current=turnLabel(n.current);if(current.isEmpty()||n.current.meters<0){say(unavailable());return;}
   StringBuilder b=new StringBuilder(current+tr(" อีก "," in ")+(english?n.current.meters+" metres":n.current.distance()));
   for(int i=0;i<Math.min(4,n.upcoming.size());i++){NatNativeGuidance.Maneuver m=n.upcoming.get(i);String label=turnLabel(m);if(label.isEmpty())break;b.append(tr(" ต่อไป ",", then ")).append(label);}
   say(b.toString());return;
  }
  if(s.contains("ค่าไฟ")||s.contains("electricity price")||s.contains("charging cost")){
   double rate=NatV33Telemetry.tariff(a);
   if(s.contains("วันนี้")||s.contains("today")){NatV33Telemetry.Today t=NatV33Telemetry.today();if(t==null||t.pairs==0||!Double.isFinite(t.kwh)){say(unavailable());return;}double cost=NatDailyMath.cost(t.kwh,rate);say(Double.isFinite(cost)?tr("ค่าไฟประมาณจากพลังงานที่บันทึก "+String.format(Locale.ROOT,"%.2f",cost)+" บาท"+(t.partial?" ข้อมูลไม่ครบ":"")+".","Recorded energy cost estimate: "+String.format(Locale.ROOT,"%.2f",cost)+" baht"+(t.partial?", partial data.":".")):unavailable());}
   else say(tr("ราคาที่ตั้งไว้ "+String.format(Locale.ROOT,"%.2f",rate)+" บาทต่อหน่วย","Configured tariff "+String.format(Locale.ROOT,"%.2f",rate)+" baht per kWh."));
   return;
  }
  if(!prefs.getBoolean("cloud",false)){say(tr("AI Cloud ยังปิดอยู่ เปิดได้ในตั้งค่า AI","AI Cloud is off. Enable it in setup."));return;}
  cloud(q);
 }
 private String turnLabel(NatNativeGuidance.Maneuver m){
  if(!english)return m.label();
  String side="SIDE_LEFT".equals(m.side)?" left":"SIDE_RIGHT".equals(m.side)?" right":"";
  switch(m.kind){
   case "TURN":case "COUNTED_TURN":return "Turn"+side;
   case "UTURN":return "U-turn";
   case "STRAIGHT":return "Continue straight";
   case "FORK":return "Take fork"+side;
   case "MERGE":return "Merge";
   case "ROUNDABOUT_ENTER":return "Enter roundabout";
   case "ROUNDABOUT_EXIT":return "Exit roundabout";
   case "ROUNDABOUT_ENTER_AND_EXIT":return "Pass roundabout";
   case "ON_RAMP":return "Take on-ramp";
   case "OFF_RAMP":return "Take exit";
   case "DESTINATION":return "Arrive at destination";
   default:return "";
  }
 }
 private void confirmPlace(String place){pendingPlace=place;confirmUntil=android.os.SystemClock.elapsedRealtime()+30000;say(tr("จะเริ่มเส้นทางใหม่ไป"+("home".equals(place)?"บ้าน":"ที่ทำงาน")+" และอาจแทนเส้นทางเดิม พูด ยืนยัน หรือ ยกเลิก","Start a new route to "+place+" and possibly replace the current route? Say confirm or cancel."));}
 private void navigate(String place){
  dialog.dismiss();
  MAIN.postDelayed(()->{if(a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;try{
   Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("google.navigation:place="+place));i.setClassName(a.getPackageName(),"com.google.android.maps.MapsActivity");a.startActivity(i);
  }catch(RuntimeException e){Toast.makeText(a,"Native navigation unavailable",Toast.LENGTH_SHORT).show();}},250);
 }
 private void cloud(String q){
  final String url=prefs.getString("endpoint",""),token=readToken(prefs);
  if(!validEndpoint(url)||!validToken(token)){say(tr("ยังไม่ได้ตั้งค่าการเชื่อมต่อ","Connection not configured"));return;}
  busy=true;send.setEnabled(false);mic.setEnabled(false);status.setText("GPT • connecting…");
  new Thread(()->{
   String result;
   try{
    HttpsURLConnection c=(HttpsURLConnection)new URL(url+"/ask").openConnection();
    synchronized(this){if(closed){c.disconnect();return;}connection=c;}
    c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(22000);c.setRequestMethod("POST");c.setDoOutput(true);
    c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
    byte[] b=new JSONObject().put("text",q).toString().getBytes(StandardCharsets.UTF_8);
    c.setFixedLengthStreamingMode(b.length);try(java.io.OutputStream os=c.getOutputStream()){os.write(b);}
    int code=c.getResponseCode();InputStream stream=code==200?c.getInputStream():c.getErrorStream();
    if(stream==null)throw new java.io.IOException("No response");
    String data;try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[1024];int n;while((n=in.read(buf))!=-1){if(out.size()+n>8192)throw new java.io.IOException("Too large");out.write(buf,0,n);}data=out.toString("UTF-8");}
    JSONObject answer=new JSONObject(data);if(code==200&&answer.optBoolean("ok"))result=answer.optString("reply","");else result=error(answer.optString("error"));
    if(result.isEmpty())result=tr("ไม่ได้รับคำตอบจาก GPT","No GPT reply");
   }catch(Exception e){result=tr("ติดต่อ AI ไม่ได้ คำสั่งรถพื้นฐานยังใช้ได้","AI unavailable; local commands still work.");}
   finally{synchronized(this){if(connection!=null){connection.disconnect();connection=null;}}}
   final String r=result;MAIN.post(()->{if(!closed){busy=false;send.setEnabled(true);mic.setEnabled(true);say(r);}});
  },"nat-ali-request").start();
 }
 private String error(String code){
  switch(code){case "openai_quota":return tr("เครดิต OpenAI ไม่พอ กรุณาตรวจ Billing","OpenAI quota exhausted.");case "openai_auth_or_permission":return tr("OpenAI Key หรือสิทธิ์ API ไม่ถูกต้อง","OpenAI key or permission invalid.");case "unauthorized":return tr("Device token ไม่ถูกต้อง","Invalid device token.");case "local_rate_limit":case "openai_rate_limit":return tr("เรียก AI บ่อยเกินไป ลองอีกครั้งภายหลัง","Rate limited. Try later.");default:return tr("AI ยังไม่พร้อม","AI unavailable.");}
 }
 private synchronized void close(){closed=true;stopRecognition();if(connection!=null)connection.disconnect();if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
