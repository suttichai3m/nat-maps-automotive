package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Utils;

/**
 * Send to car: opens trips sent from phone Maps.
 * <p>
 * A trip arrives as a maps.app.goo.gl link. Maps expands such links with Firebase Dynamic Links in
 * Play services; MicroG-RE 7.2.2 answers without data (MicroG-RE #329), so the trip was dropped
 * without a message. The short link is a plain HTTPS redirect to a Google Maps URL. Maps' intent
 * processor asks {@link #expand} first: this class follows that one redirect on a worker thread and
 * hands the Maps URL to the processor's own continuation after Dynamic Links ({@link Target}, added
 * by the patch), on the main thread, with the original intent and its extras. No account data is
 * sent; the request is the one the link itself asks for.
 * <p>
 * Maps keeps a sent trip and shows it again at each start until the route preview opened for it is
 * closed, but it watches for that only when it parses the intent itself, not for a link. On a car
 * where every start is a cold start the trip came back each time. Once a sent trip's link is open,
 * Maps' own clear call forgets it; a trip that was not opened (notification not tapped, or a link
 * that could not be expanded) is still shown at the next start.
 * <p>
 * From 0.1.7: a link is retried for up to 30 s (a cold start right after the car wakes may have no network yet);
 * a link whose expansion failed in an unexpected way no longer blocks the same link until the app restarts; and
 * when the Maps screen that asked for the link is gone by the time it is expanded, the trip goes to the new
 * screen, else it is neither opened on the old one nor forgotten.
 */
@SuppressWarnings("unused")
public final class SendToCarLinks {
    private static final String TAG = "MorpheSendToCar";
    private static final String SHORT_LINK_HOST = "maps.app.goo.gl";
    private static final String ORIGINAL_PACKAGE = "com.google.android.apps.maps";
    private static final int TIMEOUT_MS = 6000;
    // A link sent from the phone a moment ago can answer 404 for a few seconds, and a cold start right after the
    // car wakes may have no network yet: retry for up to 30 s, 1, 2, then every 4 s.
    static final long RETRY_UNTIL_MS = 30_000, FIRST_RETRY_MS = 1000, MAX_RETRY_MS = 4000;
    /**
     * A link being expanded blocks the same link for at most this long from when the worker took it up (a try takes
     * up to 12 s, the last starts before 30 s), whatever happened to its expansion.
     */
    static final long EXPANDING_MS = 120_000;
    private static final Pattern GOOGLE_SUFFIX = Pattern.compile("[a-z]{2,3}(\\.[a-z]{2,3})?");
    /** Maps' extra for a sent trip and its values in 120003.E (its enum of how the trip is shown). */
    private static final String SEND_TO_CAR_EXTRA = "SEND_TO_CAR_INTENT";
    private static final Set<String> SEND_TO_CAR_TYPES = new HashSet<>(Arrays.asList("NONE", "NOTIFICATION_TAP",
            "FIRST_SHOW_ON_ACTIVITY_RESUME", "FIRST_SHOW_ACTIVITY_IN_FOREGROUND", "FIRST_SHOW_ACTIVITY_IN_BACKGROUND",
            "FIRST_SHOW_AFTER_RESTART", "RESHOW"));
    /** Ours, on a trip handed to a new Maps screen, so it is handed on only once. */
    private static final String HANDED_ON = "morphe_send_to_car_handed_on";
    /** The links being expanded and their entries. Guarded by itself. */
    private static final Map<String, InFlight> expanding = new HashMap<>();
    private static ExecutorService worker;
    private static Handler main;

    /** Implemented by Maps' intent processor (added by the patch). */
    public interface Target {
        /** Maps' continuation after Dynamic Links, with the expanded Maps URL. */
        void morpheOpenMapsLink(Intent intent, Uri referrer, String mapsUrl);

        /** Maps' clear call for the saved sent trip (the one its route-preview observer makes). */
        void morpheClearSentTrip();
    }

    private SendToCarLinks() {
    }

    /**
     * Injection point: each package name GnpSdk puts into its registration and device-info requests.
     * Google accepts them only under the package MicroG-RE signs Maps in as (its SPOOFED_PACKAGE_NAME);
     * with Send to car switched off GnpSdk keeps this app's own package, as before Send to car existed.
     */
    public static String chimePackage(String own) {
        return SafeMode.on(SafeMode.SEND_TO_CAR) ? ORIGINAL_PACKAGE : own;
    }

    /**
     * Injection point: just before Maps asks Dynamic Links about a maps.app.goo.gl link. Returns true
     * when this class handles the link; Maps then skips Dynamic Links.
     */
    public static boolean expand(Object processor, Intent intent, Uri referrer) {
        try {
            if (!(processor instanceof Target) || intent == null || !SafeMode.on(SafeMode.SEND_TO_CAR)) return false;
            String action = intent.getAction();
            if (!Intent.ACTION_VIEW.equals(action) && !"android.nfc.action.NDEF_DISCOVERED".equals(action)) return false;
            String link = intent.getDataString();
            if (!isShortLink(intent.getData())) return false;
            InFlight entry = startExpanding(expanding, link, SystemClock.elapsedRealtime());
            if (entry == null) {
                ReportLog.i(TAG, "short link already being expanded");
                return true;
            }
            try {
                Target target = (Target) processor;
                // The Maps screen asking now, if it is alive; null when Send to car's activity watch is not running.
                Activity screen = SendToCarPush.mapsActivity();
                if (screen != null && (screen.isFinishing() || screen.isDestroyed())) screen = null;
                WeakReference<Activity> asking = screen == null ? null : new WeakReference<>(screen);
                boolean sentTrip = intent.hasExtra(SEND_TO_CAR_EXTRA);
                // A sent trip reached Maps' screen: Send to car's status no longer calls a newer trip push unopened.
                if (sentTrip) SendToCarStatus.recordTripSeen(Utils.getContext());
                ReportLog.i(TAG, "expanding a " + SHORT_LINK_HOST + " link"
                        + sendToCarSuffix(sentTrip, sentTrip ? intent.getStringExtra(SEND_TO_CAR_EXTRA) : null));
                worker().execute(() -> {
                    entry.since = SystemClock.elapsedRealtime();
                    Result result;
                    try {
                        result = resolve(link);
                    } catch (Throwable error) {
                        result = new Result(null, error.getClass().getSimpleName());
                    }
                    Result resolved = result;
                    if (!mainHandler().post(() -> deliver(target, asking, intent, referrer, link, entry, resolved))) {
                        finishExpanding(expanding, link, entry);
                    }
                });
                return true;
            } catch (Throwable error) {
                // Not handed to the worker: the same link must not stay blocked.
                finishExpanding(expanding, link, entry);
                throw error;
            }
        } catch (Throwable error) {
            ReportLog.w(TAG, "short link left to Dynamic Links", error);
            return false;
        }
    }

    /** Long Maps URLs reach the parser before the Firebase short-link branch. */
    public static boolean queueDirectTrip(Object processor, Intent intent, Uri referrer) {
        try {
            if (!(processor instanceof Target) || intent == null || !SafeMode.on(SafeMode.SEND_TO_CAR)
                    || !Intent.ACTION_VIEW.equals(intent.getAction()) || !intent.hasExtra(SEND_TO_CAR_EXTRA)) return false;
            String type = intent.getStringExtra(SEND_TO_CAR_EXTRA);
            String url = intent.getDataString();
            if (type == null || "NONE".equals(type) || url == null || !isMapsUrl(url)) return false;
            Target target = (Target) processor;
            return mainHandler().post(() -> queueTrip(target, SendToCarPush.mapsActivity(), intent, referrer,
                    new Result(url, "direct Maps URL"), intentType(type)));
        } catch (RuntimeException failure) {
            ReportLog.w(TAG, "sent Maps URL left with its native handler", failure);
            return false;
        }
    }

    /** A link's expansion: when it was queued, then when the worker took it up (SystemClock.elapsedRealtime). */
    static final class InFlight {
        volatile long since;

        InFlight(long since) {
            this.since = since;
        }
    }

    /**
     * A new entry when [link] may be expanded now: not already being expanded, or its entry is older than
     * {@link #EXPANDING_MS} (an expansion that never finished); else null. Plain Java.
     */
    static InFlight startExpanding(Map<String, InFlight> links, String link, long nowMs) {
        synchronized (links) {
            InFlight current = links.get(link);
            if (current != null && nowMs - current.since >= 0 && nowMs - current.since < EXPANDING_MS) return null;
            InFlight entry = new InFlight(nowMs);
            links.put(link, entry);
            return entry;
        }
    }

    /** Removes [link]'s entry if it is still [entry] (a later expansion of the same link keeps its own). Plain Java. */
    static void finishExpanding(Map<String, InFlight> links, String link, InFlight entry) {
        synchronized (links) {
            if (links.get(link) == entry) links.remove(link);
        }
    }

    private static boolean promptScheduled;

    private static final String DESTINATIONS = "nat_send_to_car_inbox";
    private static final long RECENTLY_HANDLED_MS = 120_000;
    private static PendingRoute pendingRoute;
    private static String deferredPrompt;
    private static android.app.AlertDialog routeDialog;

    private static final class PendingRoute {
        final WeakReference<Target> target;
         final Intent intent;
        final Uri referrer;
        final Result result;
        final String type;
        PendingRoute(Target target, Intent intent, Uri referrer, Result result, String type) {
            this.target = new WeakReference<>(target);
            this.intent = new Intent(intent);
            this.referrer = referrer;
            this.result = result;
            this.type = type;
        }
    }

    private static android.content.SharedPreferences preferences() {
        return Utils.getContext().getSharedPreferences(DESTINATIONS, Context.MODE_PRIVATE);
    }

    private static NatSentTripInbox inbox() {
        return new NatSentTripInbox(preferences().getString("pending", ""));
    }

    private static boolean restorePending() {
        if (pendingRoute != null) return true;
        NatSentTripInbox queue=inbox();
        String url=queue.next();
        while (url!=null && !isMapsUrl(url)) {
            queue.remove(url);
            url=queue.next();
        }
        if (url==null) return false;
        pendingRoute=new PendingRoute(null,new Intent(Intent.ACTION_VIEW,Uri.parse(url)),
                null,new Result(url,"stored destination"),"RESHOW");
        return true;
    }

    static boolean hasPendingRoute() { return pendingRoute!=null||inbox().next()!=null; }

    static void onMapsResumed() {
        if (restorePending()) scheduleRoutePrompt();
    }

    private static boolean routeChangeAllowed(Activity screen) {
        return NatUiInteraction.canEdit(screen);
    }

    private static void scheduleRoutePrompt() {
        if (promptScheduled || !SendToCarPush.screenVisible() || !restorePending()) return;
        promptScheduled = mainHandler().postDelayed(() -> {
            promptScheduled = false;
            if (!hasPendingRoute()) {
                if (routeDialog != null) routeDialog.dismiss();
                return;
            }
            Activity screen = SendToCarPush.mapsActivity();
            if (screen == null || !SendToCarPush.screenVisible() || !SafeMode.on(screen, SafeMode.SEND_TO_CAR)) {
                if (routeDialog != null) routeDialog.dismiss();
            } else {
                boolean allowed = routeChangeAllowed(screen);
                if (routeDialog != null && !allowed) routeDialog.dismiss();
                if (routeDialog == null && screen.hasWindowFocus() && allowed
                        && !pendingRoute.result.url.equals(deferredPrompt)) showPendingRoute(screen);
            }
            scheduleRoutePrompt();
        }, 750);
    }

    static void showPendingRoute(Activity screen) {
        if (!restorePending() || SendToCarPush.mapsActivity() != screen || screen.isDestroyed() || screen.isFinishing()
                || !SafeMode.on(screen, SafeMode.SEND_TO_CAR)) return;
        if (routeDialog != null) return;
        if (!screen.hasWindowFocus() || !routeChangeAllowed(screen)) {
            Toast.makeText(screen,NatUiInteraction.reason(),Toast.LENGTH_SHORT).show();
            return;
        }
        PendingRoute shown = pendingRoute;
        String place = NatSendToCarRoute.sentPlace(shown.result.url);
        Uri destination = Uri.parse(shown.result.url);
        boolean directDestination = !place.isEmpty() && destination.getQueryParameter("waypoints")==null;
        boolean hasNativeSession=!NatNativeGuidance.verifiedIdle();
        boolean hasActiveGuidance=FloatingMaps.guidanceText(screen)!=null || NatNativeGuidance.hasRouteIdentity();
        boolean dark=ColorScheme.nightColors(screen);
        Context ui=NatCockpitStyle.dialogContext(screen);
        android.widget.LinearLayout body=new android.widget.LinearLayout(ui);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        int inset=NatCockpitStyle.dp(ui,22);
        body.setPadding(inset,inset,inset,inset);
        tripLabel(body,"Received from Phone",15,NatCockpitStyle.secondary(dark),false);
        tripLabel(body,place.isEmpty()?"ปลายทางจากโทรศัพท์":place,26,NatCockpitStyle.primary(dark),true);
        if (hasActiveGuidance)
            tripLabel(body,"มีเส้นทางอยู่ · เปิดเส้นทางใหม่เมื่อยืนยัน",15,NatCockpitStyle.secondary(dark),false);
        android.app.AlertDialog prompt=NatCockpitStyle.dialog(screen).setTitle("Send to Car").setView(body).create();
        int primary=NatBatteryColor.resolve(100,dark,0);
        tripButton(body,hasActiveGuidance?"➤  เริ่มการเดินทาง (แทนเส้นเดิม)":directDestination?"➤  START NAVIGATION":"เปิดเส้นทางใน Maps",primary,
                dark?0xff10241b:0xff0b2115,0,()->{
            if (!maySubmit(screen,shown)) return;
            Runnable start=()->{
                if (!maySubmit(screen,shown)) return;
                String uri=directDestination?"google.navigation:q="+Uri.encode(place):shown.result.url;
                if (handOff(screen,shown,uri,directDestination,true)) prompt.dismiss();
            };
            // V5.5.9 (Claude): this popup already asks replace vs add stop; replace is the default, no second confirm.
            // Replace really ends the old route first, otherwise Maps would add the place as one more stop.
            if (hasActiveGuidance || hasNativeSession) NatTeslaCards.replaceRoute(screen,start);
            else start.run();
        });
        if (directDestination) tripButton(body,"PREVIEW ROUTE",NatCockpitStyle.surface(dark),NatCockpitStyle.primary(dark),
                NatCockpitStyle.divider(dark),()->{
            if (!maySubmit(screen,shown)) return;
            String url=NatSendToCarRoute.destinationPreview(place);
            Runnable preview=()->{if (handOff(screen,shown,url,false,false)) prompt.dismiss();};
            if (hasNativeSession || !NatNativeGuidance.verifiedIdle())
                confirmReplacement(screen,shown,prompt,preview,"ดูเส้นทางใหม่ใน Maps");
            else preview.run();
        });
        if (hasActiveGuidance) tripButton(body,"เพิ่มเป็นจุดแวะ",NatCockpitStyle.surface(dark),
                NatCockpitStyle.primary(dark),NatCockpitStyle.divider(dark),()->{
            if (!maySubmit(screen,shown)) return;
            // V5.6.0 (Claude): one tap adds the place as a stop (Maps adds a new destination to a running route);
            // no form to fill in while driving. Multi-stop links still get the review screen.
            if (directDestination) {
                if (handOff(screen,shown,"google.navigation:q="+Uri.encode(place),false,true)) prompt.dismiss();
                return;
            }
            prompt.dismiss();
            mainHandler().post(()->openStopReview(screen,shown));
        });
        tripButton(body,"CANCEL",NatCockpitStyle.surface(dark),NatCockpitStyle.primary(dark),0,()->{
            if (maySubmit(screen,shown)) { cancelPending(shown); prompt.dismiss(); }
        });
        prompt.setOnCancelListener(dialog->deferredPrompt=shown.result.url);
        ReportLog.i(TAG,"destination confirmation displayed");
        showRouteDialog(prompt);
    }

    private static void tripLabel(android.widget.LinearLayout parent,String label,int size,int color,boolean bold) {
        android.widget.TextView view=new android.widget.TextView(parent.getContext());
        view.setText(label);view.setTextSize(size);view.setTextColor(color);view.setMaxLines(3);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        parent.addView(view,new android.widget.LinearLayout.LayoutParams(-1,-2));
    }

    private static void tripButton(android.widget.LinearLayout parent,String title,int background,int text,int border,
                                   Runnable action) {
        Context ui=parent.getContext();
        android.widget.Button button=new android.widget.Button(ui);
        button.setAllCaps(false);button.setText(title);button.setTextSize(16);button.setTextColor(text);
        button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000),
                NatCockpitStyle.rounded(ui,background,border,12),null));
        android.widget.LinearLayout.LayoutParams row=new android.widget.LinearLayout.LayoutParams(-1,NatCockpitStyle.dp(ui,52));
        row.topMargin=NatCockpitStyle.dp(ui,8);parent.addView(button,row);
        button.setOnClickListener(v->action.run());
    }

    private static void confirmReplacement(Activity screen,PendingRoute shown,android.app.AlertDialog prompt,
                                           Runnable proceed,String title) {
        long generation=NatNativeGuidance.routeVersion();
        prompt.dismiss();
        android.app.AlertDialog confirmation=NatCockpitStyle.dialog(screen).setTitle(title)
                .setMessage("เส้นทางปัจจุบันอาจถูกแทนที่")
                .setNegativeButton("กลับ",null)
                .setPositiveButton("ยืนยัน",(dialog,which)->{
                    if (generation==NatNativeGuidance.routeVersion() && maySubmit(screen,shown)) proceed.run();
                    else Toast.makeText(screen,"ตรวจเส้นทางปัจจุบันอีกครั้ง",Toast.LENGTH_SHORT).show();
                }).create();
        deferredPrompt=shown.result.url;
        showRouteDialog(confirmation);
    }

    private static boolean finishPending(PendingRoute shown) {
        NatSentTripInbox queue=inbox();
        queue.remove(shown.result.url);
        if (!preferences().edit().putString("pending",queue.encode()).putString("handled",shown.result.url)
                .putLong("handled_at",System.currentTimeMillis()).commit()) {
            ReportLog.w(TAG,"destination acknowledgement could not be persisted");
            return false;
        }
        if (pendingRoute==shown) pendingRoute=null;
        deferredPrompt=null;
        return true;
    }

    private static boolean handOff(Activity screen,PendingRoute shown,String uri,boolean start,boolean consume) {
        if (!maySubmit(screen,shown)) return false;
        try {
            screen.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(uri)).setPackage(screen.getPackageName()));
            ReportLog.i(TAG,start?"destination confirmed · navigation start requested":
                    consume?"destination confirmed · itinerary handed to Maps":"destination confirmed · route preview requested");
            if (consume) {
                NatNativeGuidance.invalidate();
                if (finishPending(shown)) {
                    Target target=shown.target.get();
                    if (target!=null) target.morpheClearSentTrip();
                } else deferredPrompt=shown.result.url;
            } else deferredPrompt=shown.result.url;
            return true;
        } catch (RuntimeException failure) {
            ReportLog.w(TAG,"destination hand-off failed; destination retained",failure);
            Toast.makeText(screen,"เปิดเส้นทางไม่ได้ · เก็บปลายทางไว้แล้ว",Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private static void showRouteDialog(android.app.AlertDialog dialog) {
        routeDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (routeDialog == dialog) routeDialog = null;
        });
        dialog.show();
    }

    private static void cancelPending(PendingRoute shown) {
        if (pendingRoute != shown) return;
        ReportLog.i(TAG,"destination rejected");
        if (!finishPending(shown)) return;
        Target target = shown.target.get();
        if (target == null) return;
        try {
            target.morpheClearSentTrip();
        } catch (RuntimeException failure) {
            ReportLog.w(TAG, "could not clear canceled sent trip", failure);
        }
    }

    private static boolean maySubmit(Activity screen, PendingRoute shown) {
        return pendingRoute == shown && SendToCarPush.mapsActivity() == screen
                && !screen.isFinishing() && !screen.isDestroyed()
                && SafeMode.on(screen, SafeMode.SEND_TO_CAR)
                && SendToCarPush.screenVisible() && routeChangeAllowed(screen);
    }

    private static void openStopReview(Activity screen, PendingRoute shown) {
        if (!maySubmit(screen, shown) || routeDialog != null) return;
        if (FloatingMaps.guidanceText(screen) == null) {
            Toast.makeText(screen, "เริ่มนำทางใน Maps ก่อนเพิ่มจุดแวะให้เส้นทางเดิม", Toast.LENGTH_LONG).show();
            return;
        }
        android.app.AlertDialog review = NatSendToCarRoute.createStopReview(screen, shown.result.url, url -> {
            if (!maySubmit(screen, shown) || FloatingMaps.guidanceText(screen) == null) {
                Toast.makeText(screen, "ตรวจว่ารถหยุดและตรวจเส้นทางปัจจุบันอีกครั้ง", Toast.LENGTH_LONG).show();
                return false;
            }
            return handOff(screen,shown,url,false,true);
        });
        showRouteDialog(review);
    }

    private static void deliver(Target target, WeakReference<Activity> asking, Intent intent, Uri referrer, String link,
                                InFlight entry, Result result) {
        synchronized(expanding){
            if(expanding.get(link)!=entry){ReportLog.i(TAG,"Superseded link result ignored");return;}
            finishExpanding(expanding,link,entry);
        }
        // For Send to car's status; the extras were already read in expand.
        boolean sentTrip;
        String type;
        try {
            sentTrip = intent.hasExtra(SEND_TO_CAR_EXTRA);
            type = sentTrip ? intentType(intent.getStringExtra(SEND_TO_CAR_EXTRA)) : null;
        } catch (RuntimeException error) {
            sentTrip = false;
            type = null;
        }
        if (result.url == null) {
            ReportLog.w(TAG, "short link not expanded: " + result.detail);
            if (sentTrip) SendToCarStatus.recordTrip(Utils.getContext(), type, SendToCarStatus.LINK_FAILED + result.detail);
            toast();
            return;
        }
        if (sentTrip) {
            queueTrip(target, SendToCarPush.mapsActivity(), intent, referrer, result, type);
            return;
        }
        // The screen that asked is gone (closed, or recreated by a configuration change Maps does not handle): its
        // processor would open the trip on nothing, and the trip would then be forgotten.
        Activity screen = asking == null ? null : asking.get();
        if (asking != null && (screen == null || screen.isFinishing() || screen.isDestroyed())) {
            if (handToNewScreen(screen, intent)) {
                ReportLog.i(TAG, "Maps' screen changed while the link was expanded; the trip went to the new screen");
            } else {
                ReportLog.w(TAG, "Maps' screen closed before the link was expanded; the trip was not opened and is kept");
                if (sentTrip) SendToCarStatus.recordTrip(Utils.getContext(), type, SendToCarStatus.SCREEN_CLOSED);
            }
            return;
        }
        openResolved(target, intent, referrer, result, false, type);
    }

    private static void queueTrip(Target target, Activity screen, Intent intent, Uri referrer, Result result, String type) {
        SendToCarStatus.recordTripSeen(Utils.getContext());
        ReportLog.i(TAG,"destination received and link parsed · "+type);
        android.content.SharedPreferences storage=preferences();
        long age=System.currentTimeMillis()-storage.getLong("handled_at",-1);
        if (result.url.equals(storage.getString("handled","")) && age>=0 && age<RECENTLY_HANDLED_MS) {
            ReportLog.i(TAG,"duplicate recently handled destination ignored");
            return;
        }
        NatSentTripInbox queue=inbox();
        if (queue.offer(result.url) && !storage.edit().putString("pending",queue.encode()).commit()) {
            ReportLog.w(TAG,"destination storage write failed; native saved trip retained");
        }
        if (pendingRoute==null && result.url.equals(queue.next()))
            pendingRoute=new PendingRoute(target,intent,referrer,result,type);
        if (screen!=null && !screen.isDestroyed() && !screen.isFinishing() && screen.hasWindowFocus()
                && routeDialog==null && routeChangeAllowed(screen) && !result.url.equals(deferredPrompt))
            showPendingRoute(screen);
        scheduleRoutePrompt();
    }

    private static boolean openResolved(Target target, Intent intent, Uri referrer, Result result,
                                     boolean sentTrip, String type) {
        try {
            ReportLog.i(TAG, "short link expanded (" + result.detail + "), opening it in Maps");
            target.morpheOpenMapsLink(intent, referrer, result.url);
        } catch (Throwable error) {
            ReportLog.w(TAG, "Maps did not open the expanded link", error);
            if (sentTrip) SendToCarStatus.recordTrip(Utils.getContext(), type, SendToCarStatus.MAPS_FAILED);
            toast();
            return false;
        }
        if (sentTrip) SendToCarStatus.recordTrip(Utils.getContext(), type, SendToCarStatus.HANDED_TO_MAPS);
        String sendToCar = intent.getStringExtra(SEND_TO_CAR_EXTRA);
        if (sendToCar == null || "NONE".equals(sendToCar)) return true;
        try {
            target.morpheClearSentTrip();
            ReportLog.i(TAG, "sent trip handed to Maps; pending notification cleared");
        } catch (Throwable error) {
            ReportLog.w(TAG, "sent trip not cleared", error);
        }
        return true;
    }

    /**
     * The trip to the Maps screen that replaced [gone] (MapsActivity is single-task, so the intent reaches its
     * onNewIntent and is expanded again there), once per trip, and only while a Maps screen is in view: Android 10
     * drops a screen started from the background without an error. False when the trip was not handed on.
     */
    private static boolean handToNewScreen(Activity gone, Intent intent) {
        try {
            Activity now = SendToCarPush.mapsActivity();
            if (now == null || now == gone || now.isFinishing() || now.isDestroyed() || !SendToCarPush.screenVisible()
                    || intent.getBooleanExtra(HANDED_ON, false)) {
                return false;
            }
            Intent again = new Intent(intent).putExtra(HANDED_ON, true);
            if (again.getComponent() == null && again.getPackage() == null) again.setPackage(now.getPackageName());
            now.startActivity(again);
            return true;
        } catch (Throwable error) {
            ReportLog.w(TAG, "trip not handed to the new screen", error);
            return false;
        }
    }

    /**
     * How Maps opened a sent trip, for the log: one of its own values (when the activity was in the
     * foreground, after a notification tap, a show again at a start, ...), else "other". Any app can put
     * this extra into an intent, so nothing else from it is logged (REPORT-API section 26). Plain Java.
     */
    static String intentType(String value) {
        return value != null && SEND_TO_CAR_TYPES.contains(value) ? value : "other";
    }

    /** The "expanding" line's end: " (send to car, TYPE)" for a sent trip, else nothing. Plain Java. */
    static String sendToCarSuffix(boolean sentTrip, String value) {
        return sentTrip ? " (send to car, " + intentType(value) + ")" : "";
    }

    static boolean isShortLink(Uri uri) {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme())) return false;
        String path = uri.getPath();
        return SHORT_LINK_HOST.equalsIgnoreCase(uri.getHost()) && path != null && path.length() > 1;
    }

    /** https://maps.google.<suffix>/..., https://(www.)google.<suffix>/maps... */
    static boolean isMapsUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            if (host.startsWith("maps.google.")) return GOOGLE_SUFFIX.matcher(host.substring(12)).matches();
            if (host.startsWith("www.")) host = host.substring(4);
            String path = uri.getPath() == null ? "" : uri.getPath();
            return host.startsWith("google.") && GOOGLE_SUFFIX.matcher(host.substring(7)).matches()
                    && (path.equals("/maps") || path.startsWith("/maps/"));
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static final class Result {
        final String url;
        final String detail;

        Result(String url, String detail) {
            this.url = url;
            this.detail = detail;
        }
    }

    /** One redirect, not followed further; retried while the link is not yet known or the network fails. */
    private static Result resolve(String link) {
        long start = SystemClock.elapsedRealtime();
        long delay = FIRST_RETRY_MS;
        List<String> attempts = new ArrayList<>();
        while (true) {
            HttpURLConnection connection = null;
            boolean retry;
            try {
                connection = (HttpURLConnection) new URL(link).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(TIMEOUT_MS);
                connection.setReadTimeout(TIMEOUT_MS);
                int code = connection.getResponseCode();
                String location = connection.getHeaderField("Location");
                attempts.add("HTTP " + code);
                if (code >= 300 && code < 400 && location != null) {
                    return isMapsUrl(location)
                            ? new Result(location, attemptsText(attempts))
                            : new Result(null, attemptsText(attempts) + " to another site");
                }
                retry = code == 404 || code == 408 || code == 429 || code >= 500;
            } catch (Exception error) {
                attempts.add(error.getClass().getSimpleName());
                retry = true;
            } finally {
                if (connection != null) connection.disconnect();
            }
            long elapsed = SystemClock.elapsedRealtime() - start;
            if (!retry || elapsed + delay > RETRY_UNTIL_MS) {
                return new Result(null, attemptsText(attempts) + ", gave up after " + elapsed + " ms");
            }
            SystemClock.sleep(delay);
            delay = nextDelay(delay);
        }
    }

    /** The wait before the next try: doubled, at most {@link #MAX_RETRY_MS}. Plain Java. */
    static long nextDelay(long delay) {
        return Math.min(delay * 2, MAX_RETRY_MS);
    }

    /** The tries joined by ", ", a run of the same answer as one with "x3": "HTTP 404 x2, HTTP 302". Plain Java. */
    static String attemptsText(List<String> attempts) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < attempts.size(); ) {
            String attempt = attempts.get(i);
            int run = 1;
            while (i + run < attempts.size() && attempts.get(i + run).equals(attempt)) run++;
            if (text.length() > 0) text.append(", ");
            text.append(attempt);
            if (run > 1) text.append(" x").append(run);
            i += run;
        }
        return text.toString();
    }

    private static void toast() {
        try {
            Context context = Utils.getContext();
            if (context == null) return;
            boolean thai = "th".equals(Locale.getDefault().getLanguage());
            Toast.makeText(context, thai
                    ? "เปิดลิงก์ maps.app.goo.gl ไม่ได้"
                    : "Couldn't open the maps.app.goo.gl link", Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }

    private static synchronized ExecutorService worker() {
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "MorpheSendToCar");
                thread.setDaemon(true);
                return thread;
            });
        }
        return worker;
    }

    private static synchronized Handler mainHandler() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main;
    }
}
