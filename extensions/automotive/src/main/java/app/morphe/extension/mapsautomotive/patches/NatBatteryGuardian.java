package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;

/** NAT-owned work only. No alarms, wake locks, vendor service changes or periodic wake probes. */
final class NatBatteryGuardian {
    private static volatile boolean interactive = true;
    private static volatile boolean verifiedOff;
    private static volatile boolean low;
    private static volatile String reason = "Power state not sampled";
    private static Handler worker;
    private static Context app;
    private static Runnable pause, resume;

    private NatBatteryGuardian() {}

    static void install(Context context, Handler handler, Runnable onPause, Runnable onResume) {
        if (worker != null) return;
        Context application = context.getApplicationContext();
        if (!(application instanceof Application)) return;
        app = application; worker = handler; pause = onPause; resume = onResume;
        PowerManager power = app.getSystemService(PowerManager.class);
        interactive = power == null || power.isInteractive();
        BroadcastReceiver screen = new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent event) {
                if (Intent.ACTION_SCREEN_OFF.equals(event.getAction())) {
                    interactive = false;
                    worker.post(() -> reconcile("Display suspended"));
                } else if (Intent.ACTION_SCREEN_ON.equals(event.getAction())) {
                    interactive = true;
                    worker.post(NatBatteryGuardian::foregroundProbe);
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(screen, filter);
        ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                if (interactive && verifiedOff && activity.getClass().getName().equals("com.google.android.maps.MapsActivity"))
                    worker.post(NatBatteryGuardian::foregroundProbe);
            }
            @Override public void onActivityCreated(Activity activity, Bundle state) {}
            @Override public void onActivityStarted(Activity activity) {}
            @Override public void onActivityPaused(Activity activity) {}
            @Override public void onActivityStopped(Activity activity) {}
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
            @Override public void onActivityDestroyed(Activity activity) {}
        });
        if (!interactive) reconcile("Display suspended at startup");
    }

    private static void foregroundProbe() {
        if (!interactive) return;
        verifiedOff = false;
        NatVehicleData.resumeVehicleSources();
        reason = "Foreground power sample pending";
        resume.run();
    }

    private static int offStreak;

    static boolean interactive() { return interactive; }

    static void observe(boolean offNow, String lowStatus) {
        // V5.5.6: one OFF sample is not "off". Sleep only after OFF in 3 samples in a row, and wake as soon as one is not.
        offStreak = offNow ? offStreak + 1 : 0;
        boolean off = offNow && (verifiedOff || offStreak >= 3);
        boolean wasSleep = telemetryPaused();
        // Keep an OEM Low warning latched across missing/stale frames until OEM Normal returns.
        boolean changed = off != verifiedOff;
        verifiedOff = off;
        boolean wasLow = low;
        if ("LOW".equals(lowStatus)) low = true;
        else if ("NORMAL".equals(lowStatus)) low = false;
        if (changed || wasLow != low) reconcile(off ? "ACC OFF and vehicle not READY" : low ? "OEM 12V LOW" : "Vehicle active");
        if (wasSleep && interactive && !telemetryPaused()) {
            NatVehicleData.resumeVehicleSources();
            resume.run();
        }
    }

    private static void reconcile(String status) {
        reason = status;
        if (optionalPaused()) {
            NatCloudSync.pauseBackground();
            NatSignalRecorder.pauseForPower();
            NatTripTimeline.pauseForPower();
            new Handler(android.os.Looper.getMainLooper()).post(NatSystemDiagnostics::pauseForPower);
        }
        if (telemetryPaused()) {
            if(verifiedOff)BydDriveLog.powerOffCheckpoint();
            NatV33Telemetry.stop();
            NatV33Telemetry.fast(null);
            NatVehicleData.pauseVehicleSources();
            pause.run();
        }
    }

    static boolean telemetryPaused() {
        return NatBatteryRules.decide(interactive, verifiedOff, low) == NatBatteryRules.Mode.SLEEP;
    }

    static boolean optionalPaused() {
        return NatBatteryRules.decide(interactive, verifiedOff, low) != NatBatteryRules.Mode.ACTIVE;
    }

    static String status() { return NatBatteryRules.decide(interactive, verifiedOff, low) + " · " + reason; }
}
