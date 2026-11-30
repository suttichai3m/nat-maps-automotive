package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class NatCloudSync {
    static final String API = "https://nat-maps-cloud-api.mahcomsci50.workers.dev";
    private static final String ALIAS = "nat-history-device-v1";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static boolean running;
    private static long next, retry=30000;
    private static volatile String status="ยังไม่ได้ซิงก์";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("nat_cloud",0);}
    static String status(Context c){return prefs(c).contains("sync_token")?status:"ปิดการซิงก์";}

    private static synchronized SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key=(SecretKey)store.getKey(ALIAS,null);
        if(key!=null)return key;
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    static synchronized void configure(Context c,String name,String value) throws Exception {
        if(!name.equals("sync_token")&&!name.equals("ev_token")) throw new IllegalArgumentException();
        if(value.isEmpty()) {
            if(!prefs(c).edit().remove(name).commit())throw new java.io.IOException();
        } else {
            if(value.length()<16 || value.length()>512 || !value.matches("[!-~]+")) throw new IllegalArgumentException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key());
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
            String enc=Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
            if(!prefs(c).edit().putString(name,iv+"."+enc).commit())throw new java.io.IOException();
        }
        next=0; retry=30000;
    }
    static String token(Context c,String name) throws Exception {
        String stored=prefs(c).getString(name,"");
        if(stored.isEmpty())return "";
        int split=stored.indexOf('.');
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(stored.substring(0,split),Base64.DEFAULT)));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(Base64.decode(stored.substring(split+1),Base64.DEFAULT)),StandardCharsets.UTF_8);
    }

    static synchronized void schedule(Context context) {
        Context app=context.getApplicationContext();
        if(running || SystemClock.elapsedRealtime()<next || !prefs(app).contains("sync_token"))return;
        running=true;
        IO.execute(()->{
            boolean success=false;
            try{
                NatHistoryStore db=NatHistoryStore.get(app);
                String token=token(app,"sync_token");
                for(int n=0;n<7;n++){
                    JSONObject row=db.record(null,true);
                    if(row==null)break;
                    HttpsURLConnection con=(HttpsURLConnection)new URL(API+"/v1/day").openConnection();
                    try{
                        con.setInstanceFollowRedirects(false);
                        con.setConnectTimeout(6000);con.setReadTimeout(8000);
                        con.setRequestMethod("PUT");con.setDoOutput(true);
                        con.setRequestProperty("Authorization","Bearer "+token);
                        con.setRequestProperty("Content-Type","application/json");
                        try(OutputStream out=con.getOutputStream()){out.write(row.toString().getBytes(StandardCharsets.UTF_8));}
                        int code=con.getResponseCode();
                        if(code!=204){status="HTTP "+code;return;}
                        db.acknowledge(row.getString("day"),row.getLong("revision"));
                    }finally{con.disconnect();}
                }
                status="ซิงก์สำเร็จ";success=true;
            }catch(Exception e){status="รอซิงก์ • "+e.getClass().getSimpleName();}
            finally{
                synchronized(NatCloudSync.class){
                    running=false;
                    next=SystemClock.elapsedRealtime()+(success?300000:retry);
                    retry=success?30000:Math.min(retry*2,1800000);
                }
            }
        });
    }
}
