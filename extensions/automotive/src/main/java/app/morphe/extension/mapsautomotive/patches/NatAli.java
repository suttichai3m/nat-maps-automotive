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
 private final View root;
 private android.widget.PopupWindow panel;
 private final Runnable hide = () -> { if(panel!=null)panel.dismiss(); };
 private final Runnable watchdog = new Runnable(){
  public void run(){
   if(closed)return;
   if(!a.hasWindowFocus()||!root.isShown()||!prefs.getBoolean("enabled",true)){panel.dismiss();return;}
   MAIN.postDelayed(this,350);
  }
 };
 private long pendingRoute;
 private Double pendingRate;
 private ProgressBar waveform;
 private static NatAli current;
 private TextView status,reply;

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
  root=a.getWindow().getDecorView();
 }
 static void show(Activity a){
  if(a==null||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;
  try {
   if(current!=null&&!current.closed){if(current.panel!=null)current.panel.dismiss();return;}
   if(!a.getSharedPreferences(PREF,0).getBoolean("enabled",true)){settings(a);return;}
   current=new NatAli(a);current.open();
  } catch(RuntimeException e){if(current!=null)current.close();Toast.makeText(a,"ALI unavailable",Toast.LENGTH_SHORT).show();}
 }
 private String tr(String th,String en){return english?en:th;}
 private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private void open(){
  boolean dark=ColorScheme.nightColors(a);
  LinearLayout box=new LinearLayout(a);
  box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(14),dp(7),dp(14),dp(7));
  android.graphics.drawable.GradientDrawable background=new android.graphics.drawable.GradientDrawable();
  background.setColor(dark?0xEE17232E:0xF5F8FAFF);
  background.setCornerRadius(dp(14));
  box.setBackground(background);
  status=new TextView(a);status.setText("ALI AI  •  Local Mode");box.addView(status);
  reply=new TextView(a);reply.setTextSize(18);reply.setMaxLines(3);
  reply.setEllipsize(android.text.TextUtils.TruncateAt.END);
  int foreground=dark?0xfff4f8ff:0xff122033;
  status.setTextColor(foreground);reply.setTextColor(foreground);
  reply.setText(tr("กดไมค์เพื่อพูดกับอาลี","Tap the microphone to speak"));box.addView(reply);
  waveform=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
  waveform.setMax(100);waveform.setVisibility(View.GONE);box.addView(waveform,new LinearLayout.LayoutParams(-1,dp(4)));
  LinearLayout row=new LinearLayout(a);box.addView(row);
  mic=new Button(a);mic.setText(tr("พูด","Speak"));row.addView(mic,new LinearLayout.LayoutParams(0,dp(48),1));
  send=new Button(a);send.setText(tr("พิมพ์","Type"));row.addView(send,new LinearLayout.LayoutParams(0,dp(48),1));
  Button close=new Button(a);close.setText("×");close.setContentDescription(tr("ปิด ALI","Close ALI"));
  row.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
  panel=new android.widget.PopupWindow(box,Math.min(dp(355),Math.max(dp(220),root.getWidth()/2)),-2,false);
  panel.setOutsideTouchable(false);
  panel.setOnDismissListener(this::close);
  mic.setOnClickListener(v->listen());
  send.setOnClickListener(v->NatUiInteraction.whenEditable(a,this::textEntry));
  close.setOnClickListener(v->panel.dismiss());
  panel.showAtLocation(root,android.view.Gravity.BOTTOM|android.view.Gravity.CENTER_HORIZONTAL,0,dp(66));
  MAIN.post(watchdog);
  expire(15000);
  try{tts=new TextToSpeech(a.getApplicationContext(),result->MAIN.post(()->{if(!closed&&tts!=null&&result==TextToSpeech.SUCCESS){int supported=tts.setLanguage(Locale.forLanguageTag(english?"en-US":"th-TH"));speechReady=supported>=0;tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());}}));}catch(RuntimeException ignored){}
 }
 private void expire(long ms){MAIN.removeCallbacks(hide);MAIN.postDelayed(hide,ms);}
 private void textEntry(){
  if(closed)return;
  String place=pendingPlace;Double rate=pendingRate;long deadline=confirmUntil, version=pendingRoute;
  panel.dismiss();
  EditText field=new EditText(a);
  field.setSingleLine(true);field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(600)});
  AlertDialog editor=NatCockpitStyle.dialog(a).setTitle("ALI AI").setView(field)
   .setNegativeButton("Cancel",null).setPositiveButton("Send",null).create();
  editor.show();
  NatUiInteraction.protectEditor(a,editor,field);
  editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   if(!NatUiInteraction.canEdit(a))return;
   String text=field.getText().toString();
   editor.dismiss();
   MAIN.postDelayed(()->{show(a);if(current!=null){current.pendingPlace=place;current.pendingRate=rate;current.confirmUntil=deadline;current.pendingRoute=version;current.submit(text);}},230);
  });
 }
 static void settings(Activity a){NatUiInteraction.whenEditable(a,()->openSettings(a));}
 private static void openSettings(Activity a){
  if(a.isFinishing()||a.isDestroyed())return;
  SharedPreferences p=a.getSharedPreferences(PREF,0);
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);int pad=Math.round(16*a.getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
  TextView note=new TextView(a);note.setText("ตั้งค่าขณะจอด • Worker HTTPS + device token (ไม่ใช่ OpenAI Key)\nคำถามทั่วไปจะถูกส่งไปยัง OpenAI เมื่อเปิด AI Cloud เท่านั้น");box.addView(note);
  EditText endpoint=new EditText(a);endpoint.setSingleLine();endpoint.setHint("https://nat-ali-ai.example.workers.dev");endpoint.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);endpoint.setText(p.getString("endpoint",""));box.addView(endpoint);
  EditText token=new EditText(a);token.setHint("ALI_DEVICE_TOKEN");token.setSingleLine();token.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);box.addView(token);
  CheckBox cloud=new CheckBox(a);cloud.setText("อนุญาตส่งคำถามให้ GPT / AI Cloud");cloud.setChecked(p.getBoolean("cloud",false));box.addView(cloud);
  CheckBox en=new CheckBox(a);en.setText("English voice");en.setChecked("en-US".equals(p.getString("language","th-TH")));box.addView(en);
  CheckBox enabled=new CheckBox(a);enabled.setText("Enable ALI");enabled.setChecked(p.getBoolean("enabled",true));box.addView(enabled,1);
  EditText timeout=number(box,"Timeout (5–35 s)",p.getInt("timeout",22));
  EditText limit=number(box,"Daily GPT requests (1–100)",p.getInt("limit",20));
  EditText volume=number(box,"Voice volume % (0–100)",p.getInt("volume",100));
  EditText speed=number(box,"Voice speed % (70–130)",p.getInt("speed",100));
  TextView usage=new TextView(a);
  usage.setText("GPT today: "+dailyCount(p)+" request(s) • "+p.getString("api_state","Not tested")+"\nModel: "+p.getString("model","server configured")+"\n"+String.format(Locale.US,"%d input / %d output tokens · est. US$%.5f%s",
   p.getLong("input_tokens",0),p.getLong("output_tokens",0),p.getLong("cost_micros",0)/1_000_000.0,
   p.getBoolean("unpriced_usage",false)?" (some models unpriced)":""));
  box.addView(usage);
  Button reset=new Button(a);reset.setText("Clear conversation");
  reset.setOnClickListener(v->{if(!NatUiInteraction.canEdit(a))return;clearConversation();Toast.makeText(a,"ALI conversation cleared",Toast.LENGTH_SHORT).show();});
  box.addView(reset);
  ScrollView scroll=new ScrollView(a);scroll.addView(box);
  AlertDialog settings=NatCockpitStyle.dialog(a).setTitle("ALI AI Settings").setView(scroll)
   .setNegativeButton("Cancel",null).setPositiveButton("Save",null)
   .setNeutralButton("Test saved API",null).create();
  settings.show();
  NatUiInteraction.protectEditor(a,settings,box);
  settings.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
   if(!NatUiInteraction.canEdit(a))return;
   settings.dismiss();
   MAIN.postDelayed(()->{show(a);if(current!=null)current.cloud("Reply OK.",true);},230);
  });
  settings.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   if(!NatUiInteraction.canEdit(a))return;
   int requestTimeout=number(timeout,5,35), requestLimit=number(limit,1,100);
   int voiceVolume=number(volume,0,100), voiceSpeed=number(speed,70,130);
   if(requestTimeout<0||requestLimit<0||voiceVolume<0||voiceSpeed<0)return;
   String url=endpoint.getText().toString().trim().replaceAll("/+$",""), next=token.getText().toString().trim();
   String old=p.getString("endpoint","");String stored=readToken(p);
   if(next.isEmpty()&&url.equals(old))next=stored;
   if(!url.isEmpty()&&!validEndpoint(url)){endpoint.setError("HTTPS workers.dev only");return;}
   if(cloud.isChecked()&&(!validEndpoint(url)||!validToken(next))){token.setError("ต้องตั้ง Worker และ device token 32+ ตัวอักษร");return;}
   if(!next.isEmpty()&&!validToken(next)){token.setError("Invalid token (not OpenAI Key)");return;}
   String encrypted;try{encrypted=sealToken(next);}catch(Exception e){token.setError("Device Keystore unavailable");return;}
   boolean saved=p.edit().putString("endpoint",url).putString("device_token_encrypted",encrypted).remove("device_token").putBoolean("enabled",enabled.isChecked()).putInt("timeout",requestTimeout).putInt("limit",requestLimit).putInt("volume",voiceVolume).putInt("speed",voiceSpeed).remove("api_state").remove("model").putBoolean("cloud",cloud.isChecked()).putString("language",en.isChecked()?"en-US":"th-TH").commit();
   if(saved&&url.equals(p.getString("endpoint",""))&&next.equals(readToken(p)))settings.dismiss();
   else token.setError("Save verification failed");
  });
 }
 private static EditText number(LinearLayout box,String label,int n){
  TextView title=new TextView(box.getContext());title.setText(label);box.addView(title);
  EditText field=new EditText(box.getContext());field.setInputType(InputType.TYPE_CLASS_NUMBER);
  field.setSingleLine(true);field.setText(Integer.toString(n));box.addView(field);return field;
 }
 private static int number(EditText field,int min,int max){
  try{int n=Integer.parseInt(field.getText().toString());if(n>=min&&n<=max)return n;}catch(NumberFormatException ignored){}
  field.setError(min+"–"+max);return -1;
 }
 private static String quotaDay(){
  java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);
  format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Bangkok"));
  return format.format(new java.util.Date());
 }
 private static int dailyCount(SharedPreferences p){
  return quotaDay().equals(p.getString("usage_day",""))?p.getInt("daily_usage",0):0;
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
  if(closed||busy)return;
  if(listening){stopRecognition();status.setText(tr("ยกเลิกรับเสียงแล้ว","Listening cancelled"));return;}
  if(tts!=null&&tts.isSpeaking()){tts.stop();status.setText("Local Mode");return;}
  if(a.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   panel.dismiss();
   try{a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQUEST);}catch(RuntimeException ignored){}
   Toast.makeText(a,tr("อนุญาตไมค์แล้วเปิด ALI อีกครั้ง","Allow microphone and reopen ALI"),Toast.LENGTH_SHORT).show();return;
  }
  if(!SpeechRecognizer.isRecognitionAvailable(a)){status.setText(tr("ไม่มีระบบรู้จำเสียง • ใช้ข้อความแทน","Speech service unavailable • type instead"));return;}
  try{
   expire(22000);
   if(tts!=null)tts.stop();
   recognizer=android.os.Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(a)
    ?SpeechRecognizer.createOnDeviceSpeechRecognizer(a):SpeechRecognizer.createSpeechRecognizer(a);
   recognizer.setRecognitionListener(new RecognitionListener(){
    public void onReadyForSpeech(Bundle p){if(!closed)status.setText(tr("กำลังฟัง…","Listening…"));}
    public void onBeginningOfSpeech(){} public void onRmsChanged(float r){if(!closed&&listening)waveform.setProgress((int)Math.max(0,Math.min(100,(r+2)*10)));} public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){if(!closed)status.setText(tr("กำลังประมวลผล","Recognizing"));}
    public void onError(int code){if(!closed){stopRecognition();status.setText(tr("รับเสียงไม่ได้ • ลองใหม่หรือพิมพ์","Speech failed • retry or type"));}}
    public void onResults(Bundle data){if(closed)return;ArrayList<String> r=data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);stopRecognition();if(r!=null&&!r.isEmpty()){submit(r.get(0));}else status.setText("No speech");}
    public void onPartialResults(Bundle b){} public void onEvent(int t,Bundle p){}
   });
   Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
   i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
   i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,english?"en-US":"th-TH");
   i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
   listening=true;waveform.setVisibility(View.VISIBLE);send.setEnabled(false);mic.setText(tr("หยุดฟัง","Stop"));recognizer.startListening(i);
   final SpeechRecognizer session=recognizer;
   MAIN.postDelayed(()->{if(!closed&&session==recognizer){stopRecognition();status.setText(tr("หมดเวลารับเสียง","Speech timed out"));}},18000);
  }catch(RuntimeException e){stopRecognition();status.setText("Speech service unavailable");}
 }
 private void stopRecognition(){SpeechRecognizer r=recognizer;recognizer=null;listening=false;if(waveform!=null)waveform.setVisibility(View.GONE);if(r!=null){try{r.cancel();}catch(RuntimeException ignored){}try{r.destroy();}catch(RuntimeException ignored){}}if(!closed){send.setEnabled(!busy);mic.setEnabled(!busy);mic.setText(tr("พูด","Speak"));}}
 private void say(String message){say(message,"Local Mode");}
 private void say(String message,String mode){
  if(closed||a.isDestroyed()||a.isFinishing())return;
  reply.setText(message);reply.announceForAccessibility(message);status.setText(mode);
  expire(confirmUntil>android.os.SystemClock.elapsedRealtime()?32000:15000);
  if(tts==null||!speechReady)return;
  try{
   Bundle options=new Bundle();options.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,prefs.getInt("volume",100)/100f);
   tts.setSpeechRate(prefs.getInt("speed",100)/100f);
   if(tts.speak(message,TextToSpeech.QUEUE_FLUSH,options,"nat-ali")==TextToSpeech.SUCCESS){
    status.setText(mode+" • Speaking");
    MAIN.postDelayed(()->{if(!closed&&status.getText().toString().endsWith(" • Speaking"))status.setText(mode);},8000);
   }
  }catch(RuntimeException ignored){}
 }
 private String unavailable(){return tr("ยังไม่มีข้อมูลรถหรือเส้นทางที่ยืนยันได้ในขณะนี้ครับ","Verified vehicle or route data is not available.");}
 private void submit(String raw){
  if(closed||busy||listening||a.isFinishing()||a.isDestroyed())return;
  String q=raw.trim();if(q.isEmpty()||q.length()>600)return;
  String s=NatAliCommand.normalize(q);
  if(pendingPlace!=null||pendingRate!=null){
   String place=pendingPlace;Double rate=pendingRate;long until=confirmUntil;
   pendingPlace=null;pendingRate=null;confirmUntil=0;
   if(NatAliCommand.matches(s,"ยกเลิก","cancel")){say(tr("ยกเลิกแล้ว","Cancelled."));return;}
   if(android.os.SystemClock.elapsedRealtime()>until){say(tr("หมดเวลายืนยัน","Confirmation expired."));return;}
   boolean yes=NatAliCommand.matches(s,"ยืนยัน","confirm","yes");
   if(rate!=null&&yes){
    say(!NatUiInteraction.canEdit(a)?tr("จอดก่อนตั้งค่าไฟ","Park safely to edit the tariff.")
      :NatV33Telemetry.saveTariff(a,rate,false)?tr("บันทึกค่าไฟแล้ว ","Saved tariff ")+NatV33Telemetry.manualTariff(a)
      :tr("บันทึกไม่ได้","Could not save tariff."));return;
   }
   if(place!=null&&pendingRoute==NatNativeGuidance.routeVersion()){
    if(NatAliCommand.matches(s,"เพิ่มจุดแวะ","เพิ่มเป็นจุดแวะ","add stop")){reviewStop(place);return;}
    if(NatAliCommand.matches(s,"เริ่มเส้นทางใหม่","new route","replace route")||(yes&&NatNativeGuidance.verifiedIdle())){
     if(!NatNativeGuidance.verifiedIdle()&&!NatUiInteraction.canEdit(a)){say(tr("จอดให้ปลอดภัยก่อนเปลี่ยนเส้นทาง","Park safely before changing the current route."));return;}
     launchPreview(NatSendToCarRoute.destinationPreview(place));return;
    }
   }
   say(tr("ยกเลิกคำสั่งที่รอยืนยัน กรุณาสั่งใหม่","Pending action cancelled. Request it again."));return;
  }
  if(NatAliCommand.has(s,"ตั้งค่าไฟ","set electricity price","set tariff")){
   double rate=NatAliCommand.tariff(s);
   if(!Double.isFinite(rate)){say(tr("ระบุราคาบาทต่อหน่วย เช่น 6.5 บาทต่อหน่วย","Say a valid price in baht per kWh."));return;}
   if(!NatUiInteraction.canEdit(a)){say(tr("จอดก่อนตั้งค่าไฟ","Park safely to edit the tariff."));return;}
   pendingRate=rate;confirmUntil=android.os.SystemClock.elapsedRealtime()+30000;
   say(tr("ตั้งค่าไฟ "+rate+" บาทต่อหน่วย พูด ยืนยัน หรือ ยกเลิก","Set "+rate+" baht per kWh? Say confirm or cancel."));return;
  }
  if(NatAliCommand.has(s,"กลับบ้าน","go home","navigate home","ไปทำงาน","ไปที่ทำงาน","go to work","navigate to work")){
   boolean home=NatAliCommand.has(s,"บ้าน","home");
   String place=a.getSharedPreferences("nat_favorites_v1",0).getString(home?"dest_0":"dest_1","");
   if(place.isEmpty())say(tr("ตั้งตำแหน่งในเมนู Favorites ก่อน","Set this place in Favorites first."));
   else confirmPlace(place);
   return;
  }
  if(NatAliCommand.has(s,"หาสถานีชาร์จ","หาที่ชาร์จ","เพิ่มจุดแวะชาร์จ","find charging","charger near","add charging stop")){
   boolean along=NatAliCommand.has(s,"ตามเส้นทาง","ระหว่างทาง","along the route","on route","เพิ่มจุดแวะชาร์จ","add charging stop");
   if(along){
    NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
    NatNavigationCard.RouteRead route=NatNavigationCard.splitRead(root,forecast);
    if(forecast!=null&&route!=null&&route.session>=0&&route.session==forecast.session&&!forecast.planned.isEmpty()){
     say(NatPrediction.chargingStopLabel(forecast.planned.get(0),forecast.capacity));return;
    }
    say(tr("ยังไม่มีรายการจุดชาร์จตามเส้นทางที่ยืนยันได้","No verified charging stops on the route."));return;
   }
   android.location.Location origin=NatNearbyStations.location(a);
   if(origin==null){say(tr("ยังไม่มีตำแหน่งล่าสุดสำหรับค้นหาสถานี","No recent location for charger search."));return;}
   NatNearbyStations.offlineNearby(a,origin,"ALL",(stations,error,age)->{
    if(closed)return;
    if(error!=null){say(error);return;}
    if(stations.isEmpty()){say(tr("ไม่พบสถานีในรัศมี 50 กิโลเมตร","No stations found within 50 km."));return;}
    NatNearbyStations.Station closest=stations.get(0);
    say(closest+" · "+closest.data.optString("chargerType")+" · "+tr("จากข้อมูลออฟไลน์","offline catalog"));
   });return;
  }
  if(NatAliCommand.has(s,"ประวัติชาร์จ","charging history")){
   panel.dismiss();
   MAIN.postDelayed(()->{if(a.hasWindowFocus()&&!a.isFinishing()&&!a.isDestroyed())NatChargingReceiptDialog.showHistory(a);},160);return;
  }
  String destination=NatAliCommand.destination(q);
  if(destination!=null){confirmPlace(destination);return;}
  String local=NatAliTelemetry.answer(a,root,s);
  if(local!=null){say(local.isEmpty()?unavailable():local);return;}
  if(s.contains("เลี้ยว")||s.contains("maneuver")||s.contains("next turn")){
   NatNativeGuidance.Snapshot n=NatNativeGuidance.fresh();
   if(n==null){say(unavailable());return;}
   // Native labels are Thai; preserve order and never create missing maneuvers.
   String current=turnLabel(n.current);if(current.isEmpty()||n.current.meters<0){say(unavailable());return;}
   StringBuilder b=new StringBuilder(current+tr(" อีก "," in ")+(english?n.current.meters+" metres":n.current.distance()));
   for(int i=0;i<Math.min(4,n.upcoming.size());i++){NatNativeGuidance.Maneuver m=n.upcoming.get(i);String label=turnLabel(m);if(label.isEmpty())break;b.append(tr(" ต่อไป ",", then ")).append(label);}
   say(b.toString());return;
  }
  if(!prefs.getBoolean("cloud",false)){say(tr("AI Cloud ยังปิดอยู่ เปิดได้ในตั้งค่า AI","AI Cloud is off. Enable it in setup."));return;}
  cloud(q,false);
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
 private void confirmPlace(String place){
  pendingPlace=place;pendingRoute=NatNativeGuidance.routeVersion();
  confirmUntil=android.os.SystemClock.elapsedRealtime()+30000;
  say(place+" • "+(NatNativeGuidance.verifiedIdle()
   ?tr("พูด ยืนยัน หรือ ยกเลิก เพื่อเปิดเส้นทาง","Say confirm or cancel to preview directions.")
   :tr("พูด เริ่มเส้นทางใหม่ เพิ่มจุดแวะ หรือ ยกเลิก","Say New route, Add stop, or Cancel.")));
 }
 private void reviewStop(String place){
  if(!NatUiInteraction.canEdit(a)){say(tr("จอดก่อนตรวจปลายทางและจุดแวะเดิม","Park to review the existing destination and stops."));return;}
  panel.dismiss();
  AlertDialog review=NatSendToCarRoute.createStopReview(a,NatSendToCarRoute.destinationPreview(place),url->{
   if(!NatUiInteraction.canEdit(a)||pendingRoute!=NatNativeGuidance.routeVersion())return false;
   launchPreview(url);return true;
  });
  review.show();
  View form=review.findViewById(android.R.id.content);
  if(form!=null)NatUiInteraction.protectEditor(a,review,form);
 }
 private void launchPreview(String url){
  panel.dismiss();
  MAIN.postDelayed(()->{
   if(a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus()||pendingRoute!=NatNativeGuidance.routeVersion())return;
   if(!NatNativeGuidance.verifiedIdle()&&!NatUiInteraction.canEdit(a))return;
   try {
    Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(url));
    i.setClassName(a.getPackageName(),"com.google.android.maps.MapsActivity");a.startActivity(i);
   }catch(RuntimeException e){Toast.makeText(a,"Native navigation unavailable",Toast.LENGTH_SHORT).show();}
  },230);
 }
 private static final java.util.ArrayDeque<String> conversation=new java.util.ArrayDeque<>();
 private static synchronized void clearConversation(){conversation.clear();}
 private static synchronized org.json.JSONArray cloudHistory(){
  org.json.JSONArray history=new org.json.JSONArray();
  for(String turn:conversation)history.put(turn);
  return history;
 }
 private static synchronized void remember(String question,String answer){
  conversation.add(question);conversation.add(answer.substring(0,Math.min(400,answer.length())));
  while(conversation.size()>4)conversation.removeFirst();
 }
 private void cloud(String q,boolean test){
  if(closed||busy||!prefs.getBoolean("cloud",false)){say(tr("เปิด AI Cloud ใน Settings ก่อน","Enable AI Cloud in Settings first."));return;}
  final String url=prefs.getString("endpoint",""),token=readToken(prefs);
  if(!validEndpoint(url)||!validToken(token)){say(tr("ยังไม่ได้ตั้งค่าการเชื่อมต่อ","Connection not configured"));return;}
  int count=dailyCount(prefs);
  if(count>=prefs.getInt("limit",20)){say(tr("ครบจำนวนคำขอ GPT วันนี้","Daily GPT limit reached."),"API Error");return;}
  if(!prefs.edit().putString("usage_day",quotaDay()).putInt("daily_usage",count+1).commit())return;
  int timeout=prefs.getInt("timeout",22);
  busy=true;expire(timeout*2000L+4000);send.setEnabled(false);mic.setEnabled(false);status.setText("GPT • Processing");
  new Thread(()->{
   String result;
   String mode="API Error";String model="";long inputTokens=0,outputTokens=0;
   try{
    HttpsURLConnection c=(HttpsURLConnection)new URL(url+"/ask").openConnection();
    synchronized(this){if(closed){c.disconnect();return;}connection=c;}
    c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(timeout*1000);c.setRequestMethod("POST");c.setDoOutput(true);
    c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
    byte[] b=new JSONObject().put("text",q).put("history",test?JSONObject.NULL:cloudHistory()).toString().getBytes(StandardCharsets.UTF_8);
    c.setFixedLengthStreamingMode(b.length);try(java.io.OutputStream os=c.getOutputStream()){os.write(b);}
    int code=c.getResponseCode();InputStream stream=code==200?c.getInputStream():c.getErrorStream();
    if(stream==null)throw new java.io.IOException("No response");
    String data;try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[1024];int n;while((n=in.read(buf))!=-1){if(out.size()+n>8192)throw new java.io.IOException("Too large");out.write(buf,0,n);}data=out.toString("UTF-8");}
    JSONObject answer=new JSONObject(data);if(code==200&&answer.optBoolean("ok")){
     result=answer.optString("reply","");mode="GPT Connected";model=answer.optString("model","");
     JSONObject usage=answer.optJSONObject("usage");
     if(usage!=null){inputTokens=tokenCount(usage,"input_tokens");outputTokens=tokenCount(usage,"output_tokens");}
    }else {
     String reason=answer.optString("error");
     result=error(reason);mode="API Error • "+reason;
    }
    if(result.isEmpty())result=tr("ไม่ได้รับคำตอบจาก GPT","No GPT reply");
   }catch(Exception e){mode="Offline";result=tr("ติดต่อ AI ไม่ได้ คำสั่งรถพื้นฐานยังใช้ได้","AI unavailable; local commands still work.");}
   finally{synchronized(this){if(connection!=null){connection.disconnect();connection=null;}}}
   final String r=result, connectionState=mode, actualModel=model;
   final long inputCount=inputTokens, outputCount=outputTokens;
   MAIN.post(()->{
    if(closed)return;
    if(!test&&"GPT Connected".equals(connectionState))remember(q,r);
    SharedPreferences.Editor changes=prefs.edit().putString("api_state",connectionState);
    if(!actualModel.isEmpty())changes.putString("model",actualModel);
    if(inputCount+outputCount>0){
     changes.putLong("input_tokens",prefs.getLong("input_tokens",0)+inputCount)
      .putLong("output_tokens",prefs.getLong("output_tokens",0)+outputCount);
     if(actualModel.equals("gpt-4.1-mini")||actualModel.matches("gpt-4\\.1-mini-\\d{4}-\\d{2}-\\d{2}"))
      changes.putLong("cost_micros",prefs.getLong("cost_micros",0)+Math.round(.40*inputCount+1.60*outputCount));
     else changes.putBoolean("unpriced_usage",true);
    }
    changes.apply();
    busy=false;send.setEnabled(true);mic.setEnabled(true);say(r,connectionState);
   });
  },"nat-ali-request").start();
 }
 private static long tokenCount(JSONObject usage,String kind){return Math.max(0,Math.min(1_000_000,usage.optLong(kind)));}
 private String error(String code){
  switch(code){case "not_configured":return tr("Worker ยังตั้งค่าไม่ครบ","Worker is not configured.");case "upstream_timeout":return tr("OpenAI ตอบเกินเวลาที่กำหนด","OpenAI did not respond in time.");case "openai_quota":return tr("เครดิต OpenAI ไม่พอ กรุณาตรวจ Billing","OpenAI quota exhausted.");case "openai_auth_or_permission":return tr("OpenAI Key หรือสิทธิ์ API ไม่ถูกต้อง","OpenAI key or permission invalid.");case "unauthorized":return tr("Device token ไม่ถูกต้อง","Invalid device token.");case "local_rate_limit":case "openai_rate_limit":return tr("เรียก AI บ่อยเกินไป ลองอีกครั้งภายหลัง","Rate limited. Try later.");default:return tr("AI ยังไม่พร้อม","AI unavailable.");}
 }
 private synchronized void close(){closed=true;MAIN.removeCallbacks(hide);MAIN.removeCallbacks(watchdog);if(current==this)current=null;stopRecognition();if(connection!=null)connection.disconnect();if(tts!=null){tts.stop();tts.shutdown();tts=null;}}
}
