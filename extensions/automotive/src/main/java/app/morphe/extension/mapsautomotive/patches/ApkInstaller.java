package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;

import app.morphe.extension.BuildConfig;
import app.morphe.extension.shared.Utils;

/**
 * In-app update (0.1.8): downloads the APK that the report server offers (UpdateCheck.Offer), checks that it is
 * this app signed with the key in BuildConfig.MAPS_CAR_APK_SIGNER and not an older build, and hands it to Android's
 * installer, which asks the user to confirm. Android installs it over this app, so the data stays, and closes the
 * app. Android also refuses an update signed with another key, whatever the server says.
 * <ul>
 * <li>Without the permission to install apps it opens Android's screen for it, or gives the ADB command when the
 * car has no such screen.</li>
 * <li>Before downloading it asks the server again, so an APK the owner withdrew is not installed.</li>
 * <li>One install at a time per process; each download has its own file, so the main process and the report
 * screen's process do not share one. Closing the dialog stops a download. A later dialog shows the running job.</li>
 * <li>Android's answer comes as a broadcast that carries a random token of the job, so another app cannot fake it
 * (the receiver is exported below Android 13). An install that waits for the user over 10 minutes, or whose
 * session is gone, is given up.</li>
 * </ul>
 */
final class ApkInstaller {
    private static final String TAG = UpdateCheck.TAG;
    private static final String DIR = "morphe_update_apk";
    private static final String ACTION_STATUS = "app.morphe.extension.mapsautomotive.INSTALL_STATUS";
    private static final String EXTRA_TOKEN = "app.morphe.extension.mapsautomotive.INSTALL_TOKEN";
    /** A Maps Car APK is about 80 MB; the server refuses files above this too. */
    static final long MAX_BYTES = 400L * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 15_000, READ_TIMEOUT_MS = 30_000;
    private static final long PROGRESS_MS = 500;
    /** An install waiting longer for the user's answer is given up. */
    private static final long CONFIRM_WAIT_MS = 10 * 60_000L;
    /** A download file older than this belongs to no running job (a process that died). */
    private static final long LEFT_OVER_MS = 60 * 60_000L;

    /** Called on the main thread with the text for the dialog's status line; [busy] while it cannot be tapped. */
    interface Listener {
        void show(String text, boolean busy);
    }

    private static final class Job {
        final String token = UUID.randomUUID().toString();
        final WeakReference<Activity> host;
        final boolean thai;
        volatile Listener listener;
        volatile boolean cancelled;
        volatile long manualExpires;
        volatile long expectedCode;
        /** Handed to Android: closing the dialog no longer stops it. */
        volatile boolean committed;
        volatile long committedAt;
        volatile int sessionId = -1;
        /** Android's confirm screen, opened again on a tap while it waits. */
        volatile Intent confirm;
        volatile BroadcastReceiver receiver;
        volatile File file;
        /** The last status, for a dialog that opens while the job runs. */
        volatile String text;
        volatile boolean busy = true;

        Job(Activity host, Listener listener, boolean thai) {
            this.host = new WeakReference<>(host);
            this.listener = listener;
            this.thai = thai;
        }
    }

    private static volatile Job current;

    private ApkInstaller() {
    }

    /** "82.4 MB". */
    static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /** The ADB command that lets this app install apps, for a car without Android's screen for it. */
    static String adbCommand(String packageName) {
        return "adb shell appops set " + packageName + " REQUEST_INSTALL_PACKAGES allow";
    }

    /** Whether an install runs in this process; one that waited too long or whose session is gone is given up here. */
    static boolean busy(Context context) {
        Job job = current;
        if (job == null) return false;
        if (job.committed && gone(context, job)) {
            done(context, job, job.thai ? "การติดตั้งไม่เสร็จ แตะ \"โหลดและติดตั้ง\" เพื่อลองใหม่"
                    : "The install did not finish. Tap Download and install to try again.", "given up (no answer from Android)", true);
            return false;
        }
        return true;
    }

    private static boolean gone(Context context, Job job) {
        if (SystemClock.elapsedRealtime() - job.committedAt > CONFIRM_WAIT_MS) return true;
        try {
            return context.getPackageManager().getPackageInstaller().getSessionInfo(job.sessionId) == null;
        } catch (RuntimeException error) {
            return false;
        }
    }

    /** A dialog that opens while a job runs: it gets the job's status and later updates. */
    static void attach(Context context, Listener listener) {
        Job job = current;
        if (job == null || !busy(context)) return;
        job.listener = listener;
        if (job.text != null) listener.show(job.text, job.busy);
    }

    /** The dialog closed: a download stops; an install Android already has goes on. */
    static void cancel() {
        Job job = current;
        if (job != null && !job.committed) job.cancelled = true;
    }

    /** From the app's start: download files of a process that died (a finished install deleted its own). */
    static void cleanUp(Context context) {
        try {
            Utils.runOnBackgroundThread(() -> {
                android.content.SharedPreferences receipt=context.getSharedPreferences("nat_ota_install",0);
                long expected=receipt.getLong("expected_code",0);
                if(expected>0&&UpdateCheck.installedCode(context)==expected){
                    receipt.edit().remove("expected_code").putLong("verified_code",expected).apply();
                    ReportLog.i(TAG,"OTA installed version verified after restart: "+expected);
                }
                File[] files = new File(context.getCacheDir(), DIR).listFiles();
                if (files == null) return;
                long now = System.currentTimeMillis();
                for (File file : files) {
                    if (now - file.lastModified() > LEFT_OVER_MS && file.delete()) {
                        ReportLog.i(TAG, "Update install: removed a left-over " + file.getName());
                    }
                }
            });
        } catch (RuntimeException error) {
            ReportLog.w(TAG, "update file not cleaned up", error);
        }
    }

    /** The dialog's "Download and install"; while Android waits for the user, a tap opens its screen again. */
    static void start(Activity host, UpdateCheck.Offer offer, boolean thai, Listener listener) {
        Context app = host.getApplicationContext();
        Job running = current;
        if (running != null && busy(app)) {
            running.listener = listener;
            Intent confirm = running.confirm;
            if (confirm != null) open(app, running, confirm);
            else if (running.text != null) listener.show(running.text, running.busy);
            return;
        }
        if (!app.getPackageManager().canRequestPackageInstalls()) {
            askPermission(host, app, thai, listener);
            return;
        }
        Job job = new Job(host, listener, thai);
        current = job;
        NatV33Telemetry.request();
        status(job, thai ? "กำลังตรวจอัปเดตกับเซิร์ฟเวอร์…" : "Asking the server…", true);
        ReportLog.i(TAG, "Update install: " + offer.version + " (" + megabytes(offer.size) + ") requested");
        try {
            Utils.runOnBackgroundThread(() -> run(app, job, offer));
        } catch (RuntimeException error) {
            done(app, job, thai ? "เริ่มไม่ได้ ลองใหม่อีกครั้ง" : "Could not start. Try again.", "not started: " + error, false);
        }
    }

    private static void askPermission(Activity host, Context app, boolean thai, Listener listener) {
        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.getPackageName()));
        boolean screen = settings.resolveActivity(app.getPackageManager()) != null;
        ReportLog.i(TAG, "Update install: no permission to install apps; " + (screen ? "opening Android's screen" : "no screen for it"));
        if (screen) {
            try {
                host.startActivity(settings);
                listener.show(thai ? "อนุญาตให้ Maps ติดตั้งแอปในหน้าที่เปิดขึ้น แล้วกลับมาแตะ \"โหลดและติดตั้ง\" อีกครั้ง"
                        : "Allow Maps to install apps on the screen that opened, then come back and tap Download and install again.", false);
                return;
            } catch (RuntimeException error) {
                ReportLog.w(TAG, "install permission screen not opened", error);
            }
        }
        listener.show(thai?"ต้องมีสิทธิ์ติดตั้งแอป · Android ไม่มีหน้าตั้งค่าสิทธิ์ให้เปิด":"PERMISSION REQUIRED · Android provides no permission screen.",false);
    }

    /** A reason for the log, and the dialog's text. */
    private static final class Failure extends Exception {
        final String text;

        Failure(String log, String text) {
            super(log);
            this.text = text;
        }
    }

    private static String tryAgain(boolean thai) {
        return thai ? " แตะ \"โหลดและติดตั้ง\" เพื่อลองใหม่" : " Tap Download and install to try again.";
    }

    private static void run(Context app, Job job, UpdateCheck.Offer offer) {
        boolean thai = job.thai;
        int priority = Process.getThreadPriority(Process.myTid());
        try {
            // Below Maps' own threads: the download, the signature check and the copy are long.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            confirmOffer(app, offer, thai);
            File dir = new File(app.getCacheDir(), DIR);
            if (!dir.isDirectory() && !dir.mkdirs()) throw new Failure("no folder " + dir, thai ? "เก็บไฟล์ไม่ได้" : "Could not store the file.");
            File file = File.createTempFile("update-", ".apk", dir);
            job.file = file;
            long started = SystemClock.elapsedRealtime();
            long size = download(offer, file, job, UpdateCheck.otaCredential(app));
            if (job.cancelled) {
                done(app, job, null, "stopped (the dialog closed)", false);
                return;
            }
            ReportLog.i(TAG, "Update install: downloaded " + megabytes(size) + " in " + (SystemClock.elapsedRealtime() - started) / 1000 + " s");
            status(job, thai ? "กำลังตรวจไฟล์…" : "Checking the file…", true);
            verify(app, file, thai, offer);
            if (job.cancelled) {
                done(app, job, null, "stopped (the dialog closed)", false);
                return;
            }
            confirmOffer(app, offer, thai);
            job.expectedCode=offer.code;
            NatOtaGate.Decision gate=decision(app,job);
            if(gate==NatOtaGate.Decision.READY)commit(app,job,file,offer);
            else if((gate==NatOtaGate.Decision.NAVIGATION_UNKNOWN||gate==NatOtaGate.Decision.VEHICLE_DATA_STALE) && FloatingMaps.otaNavigation(app)==NatOtaGate.Navigation.UNKNOWN){
                status(job,thai?"ตรวจไฟล์แล้ว · รอยืนยันการจอด":"APK verified · confirm parked state",true);
                Utils.runOnMainThread(()->manualConfirmation(app,job,file,offer));
            }else requireSafety(app,job);
        } catch (Failure failure) {
            done(app, job, failure.text, failure.getMessage(), true);
        } catch (Throwable error) {
            done(app, job, (thai ? "อัปเดตไม่สำเร็จ (" + error.getClass().getSimpleName() + ")" : "The update failed (" + error.getClass().getSimpleName() + ").")
                    + tryAgain(thai), "failed: " + error, true);
        } finally {
            try {
                Process.setThreadPriority(priority);
            } catch (RuntimeException ignored) {
                // The pool thread keeps the lower priority.
            }
        }
    }

    /** The server must still offer this APK; when it cannot be asked, the stored offer is used. */
    private static void confirmOffer(Context app, UpdateCheck.Offer offer, boolean thai) throws Failure {
        UpdateCheck.OfferResponse response = UpdateCheck.fetchNatOffer(app);
        UpdateCheck.State now = new UpdateCheck.State();
        UpdateCheck.applyOffer(now,response);
        UpdateCheck.Offer fresh = UpdateCheck.installable(now,UpdateCheck.installedCode(app),true);
        if(fresh==null || !offer.url.equals(fresh.url) || offer.code!=fresh.code
                || offer.size!=fresh.size || !offer.sha256.equals(fresh.sha256)){
            throw new Failure("release no longer verifiable",
                    thai?"ยืนยันอัปเดตที่เผยแพร่อยู่ไม่ได้ · ตรวจอีกครั้ง":"Cannot confirm that this update is still published. Check again.");
        }
    }

    private static NatOtaGate.Decision decision(Context app,Job job) {
        NatReadOnlyVehicle.Values vehicle=NatReadOnlyVehicle.read();
        NatV33Telemetry.Fast speed=NatV33Telemetry.fast();
        return NatOtaGate.authorized(vehicle==null?null:vehicle.gear,speed==null?null:speed.speed,
                FloatingMaps.otaNavigation(app),SystemClock.elapsedRealtime(),job==null?0:job.manualExpires);
    }

    static String safetyStatus(Context app,boolean thai) {return safetyText(decision(app,null),thai);}

    private static String safetyText(NatOtaGate.Decision decision,boolean thai) {
        switch(decision){
            case READY: return thai?"พร้อมติดตั้ง":"READY TO INSTALL";
            case MANUALLY_CONFIRMED_PARKED: return "MANUALLY_CONFIRMED_PARKED";
            case VEHICLE_MOVING: return thai?"รถกำลังเคลื่อนที่":"VEHICLE MOVING";
            case NOT_PARKED: return thai?"รถไม่ได้อยู่ในเกียร์ P":"GEAR IS NOT P";
            case NAVIGATION_BUSY: return thai?"พบว่ากำลังนำทางหรือยังหยุดไม่สมบูรณ์":"NAVIGATION IN PROGRESS";
            case NAVIGATION_UNKNOWN: return thai?"รถจอด · รอยืนยันการหยุดนำทาง":"PARKED · NAVIGATION UNKNOWN";
            default: return thai?"ข้อมูลสถานะรถไม่พร้อมหรือหมดอายุ":"VEHICLE DATA STALE OR UNAVAILABLE";
        }
    }

    private static void requireSafety(Context app,Job job) throws Failure {
        NatOtaGate.Decision gate=decision(app,job);
        if(job.cancelled||!NatOtaGate.allowsInstall(gate))
            throw new Failure("Install gate "+gate.name(),safetyText(gate,job.thai));
    }

    private static void manualConfirmation(Context app,Job job,File file,UpdateCheck.Offer offer){
        Activity host=job.host.get();
        if(current!=job||job.cancelled||host==null||host.isFinishing()||host.isDestroyed()){
            done(app,job,null,"confirmation unavailable",true);return;
        }
        String[] checks=job.thai?new String[]{"ฉันจอดรถในสถานที่ปลอดภัยแล้ว","ฉันหยุดการนำทางเรียบร้อยแล้ว","ฉันต้องการติดตั้ง NAT Maps รุ่นใหม่"}
            :new String[]{"I am safely parked","I have stopped navigation","I want to install this NAT Maps update"};
        boolean[] checked=new boolean[3];
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(host)
            .setTitle(job.thai?"กรุณาจอดรถ เข้าเกียร์ P และหยุดการนำทางก่อนติดตั้งซอฟต์แวร์":"Park safely in P and stop navigation")
            .setMultiChoiceItems(checks,checked,(d,i,value)->checked[i]=value)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton("CONFIRM & INSTALL",null).create();
        dialog.setOnDismissListener(d->{if(job.manualExpires==0)done(app,job,null,"manual confirmation dismissed",true);});
        dialog.show();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(current!=job||job.cancelled||!checked[0]||!checked[1]||!checked[2])return;
            if(decision(app,job)!=NatOtaGate.Decision.NAVIGATION_UNKNOWN||FloatingMaps.otaNavigation(app)!=NatOtaGate.Navigation.UNKNOWN)return;
            job.manualExpires=SystemClock.elapsedRealtime()+60_000;
            dialog.dismiss();
            status(job,safetyText(NatOtaGate.Decision.MANUALLY_CONFIRMED_PARKED,job.thai),true);
            watchSafety(app,job);
            Utils.runOnBackgroundThread(()->{
                try{requireSafety(app,job);commit(app,job,file,offer);}
                catch(Exception failure){done(app,job,failure instanceof Failure?((Failure)failure).text:
                        job.thai?"ติดตั้งไม่สำเร็จ":"Installation failed",failure.getClass().getSimpleName(),true);}
            });
        });
        refreshManual(app,job,dialog,checked);
    }

    private static void refreshManual(Context app,Job job,android.app.AlertDialog dialog,boolean[] checks){
        if(!dialog.isShowing())return;
        if(current!=job||job.cancelled){dialog.dismiss();return;}
        NatV33Telemetry.request();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setEnabled(checks[0]&&checks[1]&&checks[2]
                &&decision(app,job)==NatOtaGate.Decision.NAVIGATION_UNKNOWN&&FloatingMaps.otaNavigation(app)==NatOtaGate.Navigation.UNKNOWN);
        Utils.runOnMainThreadDelayed(()->refreshManual(app,job,dialog,checks),500);
    }

    private static void watchSafety(Context app,Job job){
        if(current!=job)return;
        NatV33Telemetry.request();
        NatOtaGate.Decision gate=decision(app,job);
        if(!NatOtaGate.allowsInstall(gate)){
            job.cancelled=true;
            if(job.committed)done(app,job,safetyText(gate,job.thai),"manual authority revoked",true);
            return;
        }
        Utils.runOnMainThreadDelayed(()->watchSafety(app,job),500);
    }

    /** Writes the APK to [file]; its size. HttpURLConnection follows redirects, but not from https to http. */
    private static long download(UpdateCheck.Offer offer, File file, Job job, String token) throws IOException, Failure {
        boolean thai = job.thai;
        status(job, downloading(0, offer.size, thai), true);
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(offer.url).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Authorization","Bearer "+token);
            connection.setUseCaches(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "MapsCar/" + UpdateCheck.installedVersion());
            int status;
            try {
                status = connection.getResponseCode();
            } catch (IOException error) {
                throw new Failure("no connection: " + error.getClass().getSimpleName(),
                        (thai ? "โหลดไม่สำเร็จ (ต่อเซิร์ฟเวอร์ไฟล์ไม่ได้)" : "Download failed (could not reach the file's server).") + tryAgain(thai));
            }
            if (status != 200) {
                throw new Failure("HTTP " + status, thai ? "โหลดไม่สำเร็จ (เซิร์ฟเวอร์ตอบ " + status + ")" : "Download failed (the server answered " + status + ").");
            }
            if (!"https".equals(connection.getURL().getProtocol())) {
                throw new Failure("redirected off https", thai ? "โหลดไม่สำเร็จ (ลิงก์ไม่ใช่ https)" : "Download failed (the link left https).");
            }
            long length = connection.getContentLengthLong();
            long total = offer.size;
            if (length >= 0 && length != total)
                throw new Failure("unexpected Content-Length",thai?"ขนาดไฟล์ไม่ตรงกับรุ่นที่เผยแพร่":"Download size differs from the published update.");
            if (total > MAX_BYTES) throw new Failure("too large: " + total, thai ? "ไฟล์ใหญ่เกินไป" : "The file is too large.");
            // The file, then Android's copy of it while installing.
            long needed = 2 * total + 50L * 1024 * 1024;
            if (file.getParentFile().getUsableSpace() < needed) {
                throw new Failure("no space: " + file.getParentFile().getUsableSpace(), thai ? "พื้นที่ไม่พอ ต้องว่างอย่างน้อย " + megabytes(needed)
                        : "Not enough space: needs " + megabytes(needed) + " free.");
            }
            long done = 0, shownAt = 0;
            int shownPercent = -1;
            long progressStart=SystemClock.elapsedRealtime();
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    if (job.cancelled) return done;
                    NatV33Telemetry.request();
                    done += read;
                    if (done > total) throw new Failure("over " + MAX_BYTES + " bytes", thai ? "ไฟล์ใหญ่เกินไป" : "The file is too large.");
                    out.write(buffer, 0, read);
                    long now = SystemClock.elapsedRealtime();
                    int percent = total > 0 ? (int) Math.min(99, done * 100 / total) : 0;
                    if (percent != shownPercent && now - shownAt >= PROGRESS_MS) {
                        shownPercent = percent;
                        shownAt = now;
                        status(job, downloading(done, total, thai)+" · "+megabytes(done*1000/Math.max(1,now-progressStart))+"/s", true);
                    }
                }
            } catch (IOException error) {
                throw new Failure("cut off after " + done + " bytes: " + error.getClass().getSimpleName(),
                        (thai ? "โหลดไม่ครบ (เน็ตหลุด?)" : "The download stopped (network lost?).") + tryAgain(thai));
            }
            if (done != total) {
                throw new Failure("got " + done + " of " + total + " bytes", (thai ? "โหลดไม่ครบ" : "The download is incomplete.") + tryAgain(thai));
            }
            return done;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String downloading(long done, long total, boolean thai) {
        if (total <= 0) return thai ? "กำลังโหลด… " + megabytes(done) : "Downloading… " + megabytes(done);
        int percent = (int) Math.min(99, done * 100 / total);
        return thai ? "กำลังโหลด… " + percent + "% จาก " + megabytes(total) : "Downloading… " + percent + "% of " + megabytes(total);
    }

    /**
     * The file must be this app (its package) signed with the expected key, and not an older build (a lower version
     * code). On Android 9 and 10 an archive's signature is read and verified only with GET_SIGNATURES, so both flags
     * are asked for.
     */
    @SuppressWarnings("deprecation")
    private static void verify(Context app, File file, boolean thai, UpdateCheck.Offer offer) throws Failure {
        try (InputStream stream = new FileInputStream(file)) {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[65536];
            int count;
            while ((count=stream.read(buffer))!=-1) digest.update(buffer,0,count);
            if (file.length()!=offer.size || !UpdateCheck.hex(digest.digest()).equals(offer.sha256))
                throw new IOException("hash or size mismatch");
        } catch (Exception error) {
            throw new Failure("APK integrity check failed",thai?"ตรวจ SHA-256 ของ APK ไม่ผ่าน":"APK SHA-256 verification failed.");
        }
        PackageManager manager = app.getPackageManager();
        PackageInfo info = manager.getPackageArchiveInfo(file.getPath(), PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES);
        if (info == null) throw new Failure("not a readable APK", (thai ? "ไฟล์เสียหรือไม่ใช่ APK" : "The file is damaged or not an APK.") + tryAgain(thai));
        if (info.applicationInfo == null || info.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT)
            throw new Failure("unsupported Android",thai?"APK ไม่รองรับ Android รุ่นนี้":"APK does not support this Android version.");
        if (!app.getPackageName().equals(info.packageName)) {
            throw new Failure("another package: " + info.packageName, thai ? "ไฟล์นี้เป็นแอปอื่น ไม่ใช่ Maps Car" : "The file is another app, not Maps Car.");
        }
        Signature[] signers = info.signingInfo != null ? info.signingInfo.getApkContentsSigners() : info.signatures;
        if (signers == null || signers.length != 1) {
            throw new Failure("signers unreadable", thai ? "อ่านลายเซ็นของไฟล์ไม่ได้" : "The file's signature is unreadable.");
        }
        try {
            PackageInfo installed = manager.getPackageInfo(app.getPackageName(),
                    PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES);
            Signature[] current = installed.signingInfo != null
                    ? installed.signingInfo.getApkContentsSigners() : installed.signatures;
            if (current == null || current.length != 1 || !current[0].equals(signers[0])) {
                throw new Failure("installed signer mismatch", thai ? "ลายเซ็นไม่ตรงกับแอปที่ติดตั้ง" : "Installed app signer differs.");
            }
            if (info.getLongVersionCode() != offer.code || info.getLongVersionCode() <= installed.getLongVersionCode()) {
                throw new Failure("version code must increase", thai ? "ต้องใช้รุ่นที่ใหม่กว่ารุ่นที่ติดตั้ง" : "Version code must increase.");
            }
        } catch (PackageManager.NameNotFoundException error) {
            throw new Failure("installed app unavailable", thai ? "ตรวจแอปที่ติดตั้งไม่ได้" : "Installed app unavailable.");
        }
        ReportLog.i(TAG, "Update install: the file is " + info.packageName + " " + info.versionName + " with the expected signer");
    }

    /** Copies the file into an install session (then deletes it) and commits; Android answers through the receiver. */
    private static void commit(Context app, Job job, File file, UpdateCheck.Offer offer) throws IOException, Failure {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        params.setSize(file.length());
        int id = installer.createSession(params);
        job.sessionId = id;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(file); OutputStream out = session.openWrite("base.apk", 0, file.length())) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
                session.fsync(out);
            }
            delete(file);
            if (job.cancelled) {
                done(app, job, null, "stopped (the dialog closed)", true);
                return;
            }
            confirmOffer(app, offer, job.thai);
            requireSafety(app,job);
            if(job.cancelled)throw new Failure("cancelled",job.thai?"ยกเลิกแล้ว":"Cancelled.");
            register(app, job, id);
            Intent status = new Intent(ACTION_STATUS).setPackage(app.getPackageName()).putExtra(EXTRA_TOKEN, job.token);
            // Android fills in the result, so the intent must be mutable (the default before Android 12).
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            if(!app.getSharedPreferences("nat_ota_install",0).edit().putLong("expected_code",offer.code).commit())
                throw new IOException("Could not save pending install version");
            requireSafety(app,job);
            job.committedAt = SystemClock.elapsedRealtime();
            job.committed = true;
            session.commit(PendingIntent.getBroadcast(app, id, status, flags).getIntentSender());
            status(job, job.thai ? "ส่งให้ Android ติดตั้งแล้ว…" : "Handing it to Android…", true);
            ReportLog.i(TAG, "Update install: handed to Android (session " + id + ")");
        } catch (IOException | RuntimeException | Failure error) {
            job.committed = false;
            throw error;
        }
    }

    private static void register(Context app, Job job, int sessionId) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // Only Android's answer through this job's own PendingIntent carries its token.
                if (!job.token.equals(intent.getStringExtra(EXTRA_TOKEN))) return;
                if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return;
                int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                Context app = context.getApplicationContext();
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    confirm(app, job, intent);
                    return;
                }
                String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                if (status == PackageInstaller.STATUS_SUCCESS) {
                    // Rarely seen: Android usually closes the app first.
                    boolean verified=UpdateCheck.installedCode(app)==job.expectedCode;
                    if(verified)app.getSharedPreferences("nat_ota_install",0).edit().remove("expected_code")
                            .putLong("verified_code",job.expectedCode).apply();
                    done(app,job,verified?(job.thai?"ติดตั้งแล้วและตรวจเลขรุ่นผ่าน":"Installed and version verified"):
                            (job.thai?"Android รายงานว่าติดตั้งแล้ว · ตรวจเลขรุ่นเมื่อเปิดใหม่":"Android reports success. Check the installed version after reopening."),"Android install success",false);
                } else {
                    done(app, job, statusText(status, message, job.thai), "Android answered " + status + (message == null ? "" : " (" + message + ")"), false);
                }
            }
        };
        job.receiver = receiver;
        IntentFilter filter = new IntentFilter(ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(receiver, filter);
    }

    /** Android's confirm screen: only a system app's activity, without URI grants or a selector. */
    @SuppressWarnings("deprecation")
    private static void confirm(Context app, Job job, Intent intent) {
        try {requireSafety(app,job);}
        catch(Failure blocked){done(app,job,blocked.text,blocked.getMessage(),true);return;}
        Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
        if (confirm != null) {
            confirm.setSelector(null);
            confirm.setFlags(confirm.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
            ResolveInfo target = app.getPackageManager().resolveActivity(confirm, 0);
            if (target == null || target.activityInfo == null || (target.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                confirm = null;
            }
        }
        if (confirm == null) {
            done(app, job, statusText(PackageInstaller.STATUS_FAILURE, null, job.thai), "no system confirm screen", true);
            return;
        }
        job.confirm = confirm;
        open(app, job, confirm);
    }

    private static void open(Context app, Job job, Intent confirm) {
        try{requireSafety(app,job);}
        catch(Failure failure){done(app,job,failure.text,failure.getMessage(),true);return;}
        Activity host = job.host.get();
        try {
            if (host != null && !host.isFinishing() && !host.isDestroyed()) host.startActivity(confirm);
            else app.startActivity(new Intent(confirm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            // Tappable again: a tap opens the screen again if it was closed some other way.
            status(job, job.thai ? "ยืนยันการติดตั้งในหน้าที่เปิดขึ้น Maps จะปิดระหว่างอัปเดต แล้วเปิดใหม่ได้เลย"
                    : "Confirm the install on the screen that opened. Maps closes while it updates; open it again afterwards.", false);
            ReportLog.i(TAG, "Update install: Android asks to confirm");
        } catch (RuntimeException error) {
            done(app, job, statusText(PackageInstaller.STATUS_FAILURE, null, job.thai), "confirm screen not opened: " + error, true);
        }
    }

    /** Android's answer as the dialog says it; [message] is Android's (INSTALL_FAILED_…), shown when it explains more. */
    static String statusText(int status, String message, boolean thai) {
        String detail = message == null || message.trim().isEmpty() ? "" : " (" + (message.length() > 120 ? message.substring(0, 120) + "…" : message.trim()) + ")";
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return thai ? "ยกเลิกการติดตั้งแล้ว" : "The install was cancelled.";
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                if (message != null && (message.contains("UPDATE_INCOMPATIBLE") || message.toLowerCase(Locale.ROOT).contains("signature"))) {
                    return thai ? "Android ไม่ยอมติดตั้งทับ เพราะแอปนี้เซ็นด้วย key อื่น ให้ patch เองด้วย Morphe Desktop"
                            : "Android refused to install over this app, which has another signing key. Patch the update with Morphe Desktop.";
                }
                return (thai ? "Android ไม่ยอมติดตั้ง" : "Android refused the install") + detail + (thai ? "" : ".");
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return thai ? "พื้นที่ไม่พอสำหรับติดตั้ง" : "Not enough space to install.";
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return thai ? "Android ไม่ให้ติดตั้ง" : "Android blocked the install.";
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return (thai ? "Android บอกว่าไฟล์ใช้ไม่ได้" : "Android says the file is invalid") + detail + (thai ? "" : ".");
            default:
                return (thai ? "ติดตั้งไม่สำเร็จ" : "The install failed") + detail + (thai ? "" : ".") + tryAgain(thai);
        }
    }

    /** Every end of a job: the receiver goes, the file goes, the session is abandoned when asked, the job clears. */
    private static void done(Context app, Job job, String text, String log, boolean abandon) {
        BroadcastReceiver receiver = job.receiver;
        job.receiver = null;
        if (receiver != null) {
            try {
                app.getApplicationContext().unregisterReceiver(receiver);
            } catch (RuntimeException ignored) {
                // Already gone.
            }
        }
        if(abandon&&job.expectedCode>0){
            android.content.SharedPreferences receipt=app.getSharedPreferences("nat_ota_install",0);
            if(receipt.getLong("expected_code",0)==job.expectedCode)receipt.edit().remove("expected_code").apply();
        }
        if (abandon && job.sessionId >= 0) {
            try {
                app.getPackageManager().getPackageInstaller().abandonSession(job.sessionId);
            } catch (RuntimeException ignored) {
                // Finished or gone already.
            }
        }
        File file = job.file;
        if (file != null) delete(file);
        job.confirm = null;
        if (current == job) current = null;
        ReportLog.i(TAG, "Update install: " + log);
        if (text != null) status(job, text, false);
    }

    private static void status(Job job, String text, boolean busy) {
        job.text = text;
        job.busy = busy;
        try {
            Utils.runOnMainThread(() -> {
                Listener listener = job.listener;
                if (listener != null) listener.show(text, busy);
            });
        } catch (RuntimeException error) {
            ReportLog.w(TAG, "update status not shown", error);
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) ReportLog.w(TAG, "update file not deleted: " + file);
    }
}
