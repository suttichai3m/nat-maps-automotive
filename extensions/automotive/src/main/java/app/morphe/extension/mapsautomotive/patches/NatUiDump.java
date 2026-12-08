package app.morphe.extension.mapsautomotive.patches;

import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * V5.5.6: read-only picture of Maps' own views (class, id, text, bounds) for the diagnostic report, so the turn banner,
 * the trip card and the "new destination" popup can be restyled against their real structure. No view is changed.
 */
final class NatUiDump {
    private static final int MAX_NODES = 350, MAX_DEPTH = 14, WATCH_MS = 400;
    private static final String[] POPUP_TEXT = {"ปลายทางใหม่", "new destination", "New destination", "อาจถูกแทนที่"};
    private static volatile JSONObject popup;
    private static volatile long popupAt;
    private static boolean watching;

    private NatUiDump() {}

    static void start() {
        if (watching) return;
        watching = true;
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            @Override public void run() {
                try { scan(); } catch (Throwable ignored) { /* diagnostic only */ }
                main.postDelayed(this, WATCH_MS);
            }
        }, WATCH_MS);
    }

    @SuppressWarnings("unchecked")
    private static List<View> roots() throws Exception {
        Class<?> type = Class.forName("android.view.WindowManagerGlobal");
        Object global = type.getMethod("getInstance").invoke(null);
        Field field = type.getDeclaredField("mViews");
        field.setAccessible(true);
        return new ArrayList<>((List<View>) field.get(global));
    }

    private static void scan() throws Exception {
        for (View root : roots()) {
            if (root == null || !root.isShown()) continue;
            TextView hit = find(root, 0);
            if (hit == null) continue;
            View card = hit;
            for (int i = 0; i < 4 && card.getParent() instanceof View; i++) card = (View) card.getParent();
            int[] budget = {MAX_NODES};
            if (popup == null || System.currentTimeMillis() - popupAt > 5000) {
                popup = node(card, 0, budget);
                popupAt = System.currentTimeMillis();
            }
            restyle(root, hit);
            return;
        }
    }

    private static final WeakHashMap<View, Boolean> STYLED = new WeakHashMap<>();

    /** The popup's own panel: the highest ancestor of the text that is still narrower than 90% of its window. */
    private static View panel(View root, TextView hit) {
        View card = hit;
        int limit = Math.round(root.getWidth() * 0.9f);
        for (int i = 0; i < 4 && card.getParent() instanceof View && card.getParent() != root; i++) {
            View parent = (View) card.getParent();
            if (parent.getWidth() > limit || parent.getWidth() <= 0) break;
            card = parent;
        }
        return card;
    }

    /** Cosmetic only: a quiet rounded surface in the cockpit palette, day or night, with clear type. */
    private static void restyle(View root, TextView hit) {
        View card = panel(root, hit);
        if (STYLED.containsKey(card)) return;
        STYLED.put(card, Boolean.TRUE);
        boolean dark = ColorScheme.nightColors(card.getContext());
        android.content.Context c = card.getContext();
        int radius = NatCockpitStyle.dp(c, 20);
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(dark ? 0xf0141c24 : 0xf5ffffff);
        surface.setCornerRadius(radius);
        surface.setStroke(NatCockpitStyle.dp(c, 1), dark ? 0x40ffffff : 0x1a000000);
        card.setBackground(surface);
        card.setClipToOutline(true);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        card.setElevation(NatCockpitStyle.dp(c, 8));
        int pad = NatCockpitStyle.dp(c, 18);
        card.setPadding(Math.max(card.getPaddingLeft(), pad), Math.max(card.getPaddingTop(), NatCockpitStyle.dp(c, 12)),
                Math.max(card.getPaddingRight(), pad), Math.max(card.getPaddingBottom(), NatCockpitStyle.dp(c, 12)));
        style(card, hit, dark);
    }

    private static void style(View view, TextView title, boolean dark) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            boolean main = text == title;
            text.setTextColor(main ? NatCockpitStyle.primary(dark) : NatCockpitStyle.secondary(dark));
            text.setTypeface(android.graphics.Typeface.create("sans-serif", main ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL));
            text.setShadowLayer(0, 0, 0, 0);
            text.setBackground(null);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) style(group.getChildAt(i), title, dark);
        }
    }

    private static TextView find(View view, int depth) {
        if (depth > 24) return null;
        if (view instanceof TextView && view.getVisibility() == View.VISIBLE) {
            CharSequence text = ((TextView) view).getText();
            if (text != null) {
                String s = text.toString();
                for (String key : POPUP_TEXT) if (s.contains(key)) return (TextView) view;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String id(View view) {
        if (view.getId() == View.NO_ID) return "";
        try { return view.getResources().getResourceEntryName(view.getId()); }
        catch (RuntimeException unknown) { return "#" + Integer.toHexString(view.getId()); }
    }

    private static JSONObject node(View view, int depth, int[] budget) throws JSONException {
        budget[0]--;
        Rect bounds = new Rect();
        view.getGlobalVisibleRect(bounds);
        JSONObject json = new JSONObject().put("c", view.getClass().getName()).put("id", id(view))
                .put("vis", view.getVisibility()).put("b", bounds.flattenToString());
        if (view.getBackground() != null) json.put("bg", view.getBackground().getClass().getSimpleName());
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            json.put("t", text == null ? "" : text.toString().substring(0, Math.min(60, text.length())));
            json.put("sz", ((TextView) view).getTextSize());
        }
        if (view instanceof ViewGroup && depth < MAX_DEPTH) {
            ViewGroup group = (ViewGroup) view;
            JSONArray children = new JSONArray();
            for (int i = 0; i < group.getChildCount() && budget[0] > 0; i++) children.put(node(group.getChildAt(i), depth + 1, budget));
            if (children.length() > 0) json.put("k", children);
        }
        return json;
    }

    /** All visible windows (shallow, capped) plus the last "new destination" popup seen. Main thread. */
    static JSONObject snapshot() {
        JSONObject out = new JSONObject();
        try {
            JSONArray windows = new JSONArray();
            for (View root : roots()) {
                if (root == null || !root.isShown()) continue;
                windows.put(node(root, 0, new int[]{MAX_NODES}));
            }
            out.put("windows", windows);
            out.put("new_destination_popup", popup == null ? JSONObject.NULL : popup);
            out.put("new_destination_popup_wall_ms", popupAt);
        } catch (Throwable error) {
            try { out.put("error", String.valueOf(error)); } catch (JSONException ignored) { /* none */ }
        }
        return out;
    }
}
