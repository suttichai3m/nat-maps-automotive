package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;

/**
 * V5.5.5 SI (Claude): the same read-only permission answer BydGear, BydEnergyReader, BydBatteryHealth and
 * BydLightReader give the BYD SDK, for the named GET permissions only. It grants no Android platform
 * permission and writes nothing to the car.
 */
final class NatSdkReadContext extends ContextWrapper {
    private final String[] accepted;

    NatSdkReadContext(Context base, String... accepted) {
        super(base);
        this.accepted = accepted;
    }

    @Override public Context getApplicationContext() { return this; }

    @Override public void enforceCallingOrSelfPermission(String permission, String message) {
        if (!allowed(permission)) super.enforceCallingOrSelfPermission(permission, message);
    }

    @Override public void enforcePermission(String permission, int pid, int uid, String message) {
        if (!allowed(permission)) super.enforcePermission(permission, pid, uid, message);
    }

    @Override public int checkCallingOrSelfPermission(String permission) {
        return allowed(permission) ? PackageManager.PERMISSION_GRANTED : super.checkCallingOrSelfPermission(permission);
    }

    @Override public int checkSelfPermission(String permission) {
        return allowed(permission) ? PackageManager.PERMISSION_GRANTED : super.checkSelfPermission(permission);
    }

    @Override public int checkPermission(String permission, int pid, int uid) {
        return allowed(permission) ? PackageManager.PERMISSION_GRANTED : super.checkPermission(permission, pid, uid);
    }

    private boolean allowed(String permission) {
        if (permission == null || !permission.endsWith("_GET") && !permission.endsWith("_COMMON")) return false;
        for (String name : accepted) if (name.equals(permission)) return true;
        return false;
    }
}
