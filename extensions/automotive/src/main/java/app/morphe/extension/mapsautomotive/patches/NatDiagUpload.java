package app.morphe.extension.mapsautomotive.patches;

import android.os.Build;
import app.morphe.extension.BuildConfig;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * V5.5.6 (Claude): sends one diagnostic report to the owner's own Cloudflare Worker (cloud/nat-diag).
 * The address and key are compiled in from the NAT_DIAG_URL / NAT_DIAG_KEY build secrets; without them
 * nothing is sent. Only the report the owner just exported is uploaded, once per press. Worker thread only.
 */
final class NatDiagUpload {
    private NatDiagUpload() {}

    static boolean configured() {
        return !BuildConfig.NAT_DIAG_URL.isEmpty() && !BuildConfig.NAT_DIAG_KEY.isEmpty();
    }

    /** Returns a short result for the screen: "Uploaded #12", "Upload not configured" or a failure reason. */
    static String send(String json, String txt) {
        if (!configured()) return "Cloud upload not configured";
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject().put("release", NatBuildInfo.release())
                    .put("device", Build.MANUFACTURER + " " + Build.MODEL + " · " + Build.DISPLAY)
                    .put("report", new JSONObject(json)).put("txt", txt);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            c = (HttpURLConnection) new URL(BuildConfig.NAT_DIAG_URL + "/diag").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("content-type", "application/json; charset=utf-8");
            c.setRequestProperty("authorization", "Bearer " + BuildConfig.NAT_DIAG_KEY);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
            int code = c.getResponseCode();
            if (code != 200) return "Upload failed (HTTP " + code + ")";
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] chunk = new byte[1024];
                for (int n; (n = in.read(chunk)) > 0; ) buffer.write(chunk, 0, n);
            }
            String reply = buffer.toString("UTF-8");
            return "Uploaded to cloud #" + new JSONObject(reply).optLong("id");
        } catch (Throwable error) {
            return "Upload failed (" + error.getClass().getSimpleName() + ")";
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
