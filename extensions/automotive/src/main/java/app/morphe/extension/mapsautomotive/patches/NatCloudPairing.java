package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.widget.Toast;
import app.morphe.extension.shared.Utils;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class NatCloudPairing {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean parked() {
        NatV33Telemetry.Fast sample = NatV33Telemetry.fast();
        NatReadOnlyVehicle.Values vehicle = NatReadOnlyVehicle.read();
        return !NatHistoryScreen.moving() && sample != null && sample.speed == 0
                && vehicle != null && "P".equals(vehicle.gear);
    }

    static void show(Activity activity, Runnable complete) {
        if (!parked()) {
            Toast.makeText(activity,"เข้าเกียร์ P และจอดรถก่อนจับคู่",Toast.LENGTH_LONG).show();
            return;
        }
        new NatCloudPairing(activity, complete).start();
    }

    private final Activity activity;
    private final Context app;
    private final Runnable complete;
    private final String proof;
    private AlertDialog dialog;
    private volatile boolean closed;
    private boolean paired;
    private long expires;

    private NatCloudPairing(Activity activity, Runnable complete) {
        this.activity = activity;
        this.app = activity.getApplicationContext();
        this.complete = complete;
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        proof = Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private void start() {
        dialog = new AlertDialog.Builder(activity).setTitle("Pair with Phone")
                .setMessage("กำลังขอรหัสจับคู่…").setNegativeButton("ยกเลิก", null).create();
        dialog.setOnDismissListener(ignored -> {
            closed = true;
            if (!paired) Utils.runOnBackgroundThread(() -> { try { request("cancel"); } catch (Exception ignoredError) {} });
        });
        dialog.show();
        expires = SystemClock.elapsedRealtime() + 300000;
        MAIN.postDelayed(this::watchParking, 1000);
        Utils.runOnBackgroundThread(() -> {
            try {
                JSONObject response = request("begin");
                String code = response.getString("code");
                if (!code.matches("[a-f0-9]{16}")) throw new IllegalStateException();
                MAIN.post(() -> {
                    if (closed) return;
                    dialog.setMessage("เปิด NAT Control Center บนโทรศัพท์ เลือกจับคู่รถ แล้วกรอกรหัสนี้ภายใน 5 นาที\n\n" + code);
                    MAIN.postDelayed(this::poll, 3000);
                });
            } catch (Exception error) {
                MAIN.post(() -> { if (!closed) dialog.setMessage("ขอรหัสจับคู่ไม่ได้ กรุณาปิดแล้วลองใหม่"); });
            }
        });
    }

    private void watchParking() {
        if (closed) return;
        if (!parked() || activity.isFinishing() || activity.isDestroyed()) dialog.dismiss();
        else if (SystemClock.elapsedRealtime() >= expires) dialog.dismiss();
        else MAIN.postDelayed(this::watchParking, 1000);
    }

    private void poll() {
        if (closed || !parked()) return;
        Utils.runOnBackgroundThread(() -> {
            try {
                if (closed) return;
                JSONObject response = request("claim");
                if (response.has("device_id") && !closed) {
                    NatCloudSync.configure(app,"sync_token",proof);
                    MAIN.post(() -> {
                        paired = true;
                        if (!closed) dialog.dismiss();
                        NatCloudSync.connect(app,complete);
                    });
                    return;
                }
            } catch (Exception ignored) { /* Retry while the dialog and request are active. */ }
            MAIN.postDelayed(this::poll, 5000);
        });
    }

    private JSONObject request(String action) throws Exception {
        HttpsURLConnection connection=(HttpsURLConnection)new URL(UpdateCheck.NAT_OTA+"/pair/"+action).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Authorization","Bearer "+proof);
            int status=connection.getResponseCode();
            if(status<200 || status>=300) throw new java.io.IOException("Pairing HTTP "+status);
            try(InputStream input=connection.getInputStream()){
                ByteArrayOutputStream response=new ByteArrayOutputStream();
                byte[] buffer=new byte[512];
                int count;
                while((count=input.read(buffer))!=-1){
                    if(response.size()+count>4096)throw new java.io.IOException("Pairing response too large");
                    response.write(buffer,0,count);
                }
                return new JSONObject(new String(response.toByteArray(),StandardCharsets.UTF_8));
            }
        } finally { connection.disconnect(); }
    }
}
