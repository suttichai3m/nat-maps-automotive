package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * V5.5.6: Tesla-style navigation cards drawn over the map: the next turn with the one after it (and the lane to take when
 * Maps names one), and a trip card with arrival time, duration, distance and the battery on arrival. Display only: it reads
 * what NatNativeGuidance and the native ETA card already gave and never touches a control.
 *
 * Lane text, when present, is "L,S*,R": one token per lane from the left, L/S/R for the arrows it allows, a trailing "*" on
 * the lane(s) to take. Today the native reader supplies no lane text, so the strip stays hidden until it does.
 */
final class NatTeslaCards {
    private static final String TAG = "nat_tesla_cards";
    private NatTeslaCards() {}

    private static final class Layer extends FrameLayout {
        final NatLuxury.DragCard turn, eta, speed;
        final NatLuxury.Sign sign;
        final TextView speedText, chargeBtn;
        final View backdrop;
        final GlowImage arrow, arrow2;
        final LinearLayout actions, steps;
        final TextView toggle;
        final TextView dist, street, dist2, street2, laneLabel, etaTime, etaMeta, etaPlace, etaBattery, endLabel, moreLabel;
        final BatteryIcon batteryIcon;
        final TripBar progress;
        final View divider;
        final ImageView lanes;
        final TextView laneHint;
        Layer(Context c) {
            super(c);
            setTag(TAG);
            setClickable(false);
            setFocusable(false);
            // V5.8.0 (Claude): right-hand column backdrop (Tesla layout when the BYD dashboard is open)
            backdrop = new View(c);
            backdrop.setClickable(true);
            backdrop.setVisibility(View.GONE);
            addView(backdrop, new LayoutParams(0, -1, Gravity.TOP | Gravity.END));
            turn = new NatLuxury.DragCard(c, "turn");
            turn.setOrientation(LinearLayout.VERTICAL);
            LinearLayout row1 = new LinearLayout(c);
            row1.setGravity(Gravity.CENTER_VERTICAL);
            arrow = new GlowImage(c);
            row1.addView(arrow, new LinearLayout.LayoutParams(dp(c, 66), dp(c, 72)));
            LinearLayout text = new LinearLayout(c);
            text.setOrientation(LinearLayout.VERTICAL);
            text.setPadding(dp(c, 14), 0, 0, 0);
            dist = text(c, 40, false);
            street = text(c, 21, false);
            text.addView(dist);
            text.addView(street);
            row1.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            turn.addView(row1);
            lanes = new ImageView(c);
            lanes.setAdjustViewBounds(true);
            lanes.setScaleType(ImageView.ScaleType.FIT_CENTER);
            lanes.setMinimumHeight(dp(c, 84));
            laneLabel = null;
            LinearLayout.LayoutParams laneParams = new LinearLayout.LayoutParams(-1, -2);
            laneParams.topMargin = dp(c, 8);
            laneParams.bottomMargin = dp(c, 8);
            turn.addView(lanes, laneParams);
            // V5.9.23: when Maps draws no lane picture, say the lane in words from Maps' own instruction (e.g. "ใช้ช่องทางซ้าย")
            laneHint = text(c, 21, true);
            laneHint.setVisibility(View.GONE);
            laneHint.setPadding(0, 0, 0, dp(c, 6));
            turn.addView(laneHint, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout row2 = new LinearLayout(c);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            row2.setTag("then");
            arrow2 = new GlowImage(c);
            row2.addView(arrow2, new LinearLayout.LayoutParams(dp(c, 26), dp(c, 28)));
            street2 = text(c, 20, false);
            street2.setPadding(dp(c, 12), 0, 0, 0);
            row2.addView(street2, new LinearLayout.LayoutParams(0, -2, 1));
            dist2 = text(c, 20, false);
            row2.addView(dist2);
            turn.addView(row2);
            // V5.7.1 (Claude): tap the turn card -> every upcoming turn, Tesla style
            steps = new LinearLayout(c);
            steps.setOrientation(LinearLayout.VERTICAL);
            steps.setVisibility(View.GONE);
            turn.addView(steps, new LinearLayout.LayoutParams(-1, -2));
            turn.setClickable(true);

            eta = new NatLuxury.DragCard(c, "eta");
            eta.setOrientation(LinearLayout.VERTICAL);
            LinearLayout r1 = new LinearLayout(c);
            r1.setGravity(Gravity.CENTER_VERTICAL);
            etaTime = text(c, 26, true);
            r1.addView(etaTime, new LinearLayout.LayoutParams(0, -2, 1));
            etaMeta = text(c, 20, false);
            r1.addView(etaMeta);
            eta.addView(r1);
            LinearLayout r2 = new LinearLayout(c);
            r2.setGravity(Gravity.CENTER_VERTICAL);
            r2.setPadding(0, dp(c, 6), 0, 0);
            etaPlace = text(c, 19, false);
            r2.addView(etaPlace, new LinearLayout.LayoutParams(0, -2, 1));
            batteryIcon = new BatteryIcon(c);
            r2.addView(batteryIcon, new LinearLayout.LayoutParams(dp(c, 26), dp(c, 14)));
            etaBattery = text(c, 20, false);
            etaBattery.setPadding(dp(c, 6), 0, 0, 0);
            r2.addView(etaBattery);
            eta.addView(r2);
            progress = new TripBar(c);
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(-1, dp(c, 10));
            barParams.topMargin = dp(c, 8);
            eta.addView(progress, barParams);
            chargeBtn = text(c, 15, false);
            chargeBtn.setText("\u26A1  แวะชาร์จ");
            chargeBtn.setGravity(Gravity.CENTER);
            chargeBtn.setMinHeight(dp(c, 42));
            chargeBtn.setVisibility(View.GONE);
            chargeBtn.setClickable(true);
            chargeBtn.setOnClickListener(v -> { if (c instanceof Activity) chargePlan((Activity) c); });
            LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, -2);
            cbp.topMargin = dp(c, 8);
            eta.addView(chargeBtn, cbp);
            divider = new View(c);
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, 1);
            lineParams.topMargin = dp(c, 6);
            eta.addView(divider, lineParams);
            LinearLayout r3 = new LinearLayout(c);
            r3.setGravity(Gravity.CENTER_VERTICAL);
            endLabel = text(c, 18, false);
            endLabel.setText("สิ้นสุด");
            endLabel.setMinHeight(dp(c, 44));
            endLabel.setGravity(Gravity.CENTER);
            r3.addView(new View(c), new LinearLayout.LayoutParams(dp(c, 44), 1));
            r3.addView(endLabel, new LinearLayout.LayoutParams(0, -2, 1));
            moreLabel = text(c, 20, false);
            moreLabel.setText("\u22EF");
            moreLabel.setMinWidth(dp(c, 44));
            moreLabel.setMinHeight(dp(c, 44));
            moreLabel.setGravity(Gravity.CENTER);
            r3.addView(moreLabel);
            // V5.6.3 (Claude): fold/unfold Maps' own action row
            toggle = text(c, 18, false);
            toggle.setMinWidth(dp(c, 44));
            toggle.setMinHeight(dp(c, 44));
            toggle.setGravity(Gravity.CENTER);
            toggle.setContentDescription("แสดง/ซ่อนปุ่ม");
            toggle.setVisibility(View.GONE);
            r3.addView(toggle);
            eta.addView(r3);
            actions = new LinearLayout(c);
            actions.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
            ap.topMargin = dp(c, 4);
            eta.addView(actions, ap);
            addView(turn, new LayoutParams(dp(c, 372), -2, Gravity.TOP | Gravity.END));
            addView(eta, new LayoutParams(dp(c, 372), -2, Gravity.BOTTOM | Gravity.END));
            // V5.5.7 (Claude): Maps hides its search box while navigating; owner asked for a search button here.
            // V5.7.0 (Claude): Tesla-style "search along route" box above the turn card
            search = new TextView(c);
            search.setText("ค้นหาตามเส้นทาง");
            search.setTextSize(18);
            search.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            searchIcon = new Magnifier(dp(c, 20));
            search.setCompoundDrawablesRelativeWithIntrinsicBounds(searchIcon, null, null, null);
            search.setCompoundDrawablePadding(dp(c, 12));
            search.setGravity(Gravity.CENTER_VERTICAL);
            search.setPadding(dp(c, 18), 0, dp(c, 18), 0);
            search.setSingleLine(true);
            search.setContentDescription("ค้นหาสถานที่");
            search.setClickable(true);
            search.setOnClickListener(v -> { if (c instanceof Activity) teslaSearch((Activity) c); });
            search.setOnTouchListener(searchMove);
            addView(search, new LayoutParams(dp(c, 372), dp(c, 56), Gravity.TOP | Gravity.END));
            // V5.8.0 (Claude): speed limit sign + current speed
            speed = new NatLuxury.DragCard(c, "speed");
            speed.setGravity(Gravity.CENTER_VERTICAL);
            sign = new NatLuxury.Sign(c);
            speed.addView(sign, new LinearLayout.LayoutParams(dp(c, 84), dp(c, 84)));
            speedText = text(c, 34, false);
            speedText.setPadding(dp(c, 12), 0, dp(c, 4), 0);
            speedText.setVisibility(View.GONE);   // V5.9.31: the round sign shows the speed itself
            speed.addView(speedText);
            speed.setVisibility(View.GONE);
            addView(speed, new LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        }
        TextView search;
        Magnifier searchIcon;
        final NatLuxury.Mover searchMove = new NatLuxury.Mover("search");
    }

    /** Thin Tesla-style magnifier, drawn (an emoji would be coloured). */
    private static final class Magnifier extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;
        private int color = 0xff4a5560;
        Magnifier(int size) { this.size = size; p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); }
        void tint(int c) { if (c != color) { color = c; invalidateSelf(); } }
        @Override public void draw(Canvas c) {
            float s = size, r = s * .30f, cx = s * .42f, cy = s * .42f;
            p.setColor(color);
            p.setStrokeWidth(Math.max(2f, s * .09f));
            c.drawCircle(cx, cy, r, p);
            c.drawLine(cx + r * .72f, cy + r * .72f, s * .88f, s * .88f, p);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static TextView text(Context c, int sp, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
        return t;
    }

    private static int dp(Context c, int v) { return NatCockpitStyle.dp(c, v); }

    private static long offSince = 0L;

    /** Called from the navigation update on the main thread. */
    private static String box(FrameLayout.LayoutParams p) {
        return p.width + "," + p.height + "," + p.gravity + "," + p.leftMargin + "," + p.topMargin + "," + p.rightMargin + "," + p.bottomMargin;
    }

    static void update(Activity a, NatNativeGuidance.Maneuver current, NatNativeGuidance.Maneuver then,
                       NatNavigationCard.RouteRead route) {
        try {
            ViewGroup content = a.findViewById(android.R.id.content);
            if (content == null) return;
            View found = content.findViewWithTag(TAG);
            boolean on = NatNavigationDisplay.read(a).tesla && (current != null || route != null);
            // V5.9.13 (Claude): opening Maps' route search makes the route/ETA read go null for a moment; switching the
            // cards off and on again each time is the flicker. Only treat "off" as real after it has lasted 2.5 s.
            long nowMs = android.os.SystemClock.elapsedRealtime();
            if (!on && found != null && found.getVisibility() == View.VISIBLE) {
                if (offSince == 0L) offSince = nowMs;
                if (nowMs - offSince < 2500L) return;
            }
            if (on) offSince = 0L;
            if (!on) {
                arrived(a, found);
                if (found != null) found.setVisibility(View.GONE);
                coverNative(a, false, route);
                return;
            }
            Layer layer = found instanceof Layer ? (Layer) found : null;
            if (layer == null) {
                layer = new Layer(a);
                content.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            }
            layer.setVisibility(View.VISIBLE);
            autoNavigation(a);
            android.content.SharedPreferences lp0 = a.getSharedPreferences("nat_luxury", 0);
            if (!lp0.getBoolean("layout_v5915", false)) {
                NatLuxury.resetPositions(a); lp0.edit().putBoolean("layout_v5915", true).apply();
                // the NAT avoid switches were removed in V5.9.12; make sure none of them is left switched on with no way to see it
                a.getSharedPreferences("nat_tesla_cards", 0).edit().remove("avoid_tolls").remove("avoid_highways").remove("avoid_ferries").apply();
            }
            boolean dark = ColorScheme.nightColors(a);
            style(layer, dark);
            bindTurn(a, layer, current, then, dark);
            // V5.5.9 (Claude): turn card only while Maps itself is guiding (its turn banner is up), not on the
            // route preview / stop editor where the last maneuver would show as a stale "0 m".
            View root = a.getWindow().peekDecorView();
            View banner = root == null ? null : findNative(root, "TurnCardContainerLayout", 0);
            if (banner == null || banner.getWidth() <= 0 || banner.getHeight() <= 0) layer.turn.setVisibility(View.GONE);
            bindTrip(a, layer, route, dark);
            coverNative(a, true, route);
            bindSpeed(a, layer, dark);
            // V5.8.0 (Claude): three layouts — m1 map only, m3 Tesla column over the BYD panel, m4 cards beside it
            int W = content.getWidth(), mr = mapRight(content);
            boolean panelOpen = mr < W - dp(a, 120);
            boolean col = panelOpen && NatLuxury.column(a) && (layer.turn.getVisibility() == View.VISIBLE || layer.eta.getVisibility() == View.VISIBLE);
            String mode = !panelOpen ? "m1" : col ? "m3" : "m4";
            // V5.8.2: debounce — a layout must read the same 3 updates in a row before the cards move, so a single
            // odd reading of the panel position can never make the frames jump or flash.
            if (stableMode == null) { stableMode = mode; stableMr = mr; }
            else if (mode.equals(stableMode)) { pendingMode = null; stableMr = mr; }
            else {
                if (mode.equals(pendingMode)) pendingCount++; else { pendingMode = mode; pendingCount = 1; }
                if (pendingCount >= 3) { stableMode = mode; stableMr = mr; pendingMode = null; }
                else { mode = stableMode; mr = stableMr; panelOpen = !"m1".equals(mode); col = "m3".equals(mode); }
            }
            if (columnNow != col) { columnNow = col; layer.steps.setTag(null); }
            int[] cAt = new int[2]; content.getLocationOnScreen(cAt);
            int head = Math.max(0, NatSplitScreen.headerBottom(a) - cAt[1]);
            int top = head + dp(a, 12);
            int rightGap = W - mr + dp(a, 16);
            FrameLayout.LayoutParams t = (FrameLayout.LayoutParams) layer.turn.getLayoutParams();
            FrameLayout.LayoutParams e = (FrameLayout.LayoutParams) layer.eta.getLayoutParams();
            FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) layer.speed.getLayoutParams();
            FrameLayout.LayoutParams bd = (FrameLayout.LayoutParams) layer.backdrop.getLayoutParams();
            // V5.9.34: relayout a card only when its box really changes (this runs on a one-second timer).
            String bt = box(t), be = box(e), bs = box(sp), bb = box(bd);
            layer.backdrop.setVisibility(col ? View.VISIBLE : View.GONE);
            if (col) {
                int colW = W - mr, inner = colW - dp(a, 20);
                bd.width = colW; bd.setMargins(0, head, 0, 0);
                layer.backdrop.setBackground(new android.graphics.drawable.ColorDrawable(dark ? 0xff0a0c0f : 0xfff7f3ea));
                sp.gravity = Gravity.TOP | Gravity.END; sp.width = inner;
                sp.setMargins(0, top, dp(a, 10), 0);
                t.width = inner; t.setMargins(0, top + dp(a, 84), dp(a, 10), 0);
                e.width = inner; e.setMargins(0, 0, dp(a, 10), dp(a, 14));
                layer.setTranslationZ(9000);
            } else {
                // V5.9.15 (Claude): Tesla keeps its cards on the left; the owner wants the same column mirrored to the RIGHT of
                // the map (search, turn card, trip card, one width), with the icon rail on the left and the speed card top-left.
                sp.gravity = Gravity.TOP | Gravity.START; sp.width = -2;
                sp.setMargins(Math.max(mapLeft(content) + dp(a, 8), dp(a, 14 + 58 + 12)), top, 0, 0);
                t.gravity = Gravity.TOP | Gravity.END; t.width = CARD_W(a); t.setMargins(0, top + dp(a, 68), rightGap, 0);
                e.gravity = Gravity.BOTTOM | Gravity.END; e.width = CARD_W(a); e.setMargins(0, 0, rightGap, dp(a, 34));
                layer.setTranslationZ(0);
            }
            if (!bb.equals(box(bd))) layer.backdrop.setLayoutParams(bd);
            if (!bs.equals(box(sp))) layer.speed.setLayoutParams(sp);
            if (!bt.equals(box(t))) layer.turn.setLayoutParams(t);
            if (layer.turn.getMinimumHeight() != dp(a, 128)) layer.turn.setMinimumHeight(dp(a, 128));   // V5.9.28: same length as the Google card
            if (!be.equals(box(e))) layer.eta.setLayoutParams(e);
            modeNow = mode; headNow = head;
            int railClear = 0;
            View railV = content.findViewWithTag(RAIL);
            if (railV != null && railV.getVisibility() == View.VISIBLE && railV.getWidth() > 0 && railV.getLeft() + railV.getTranslationX() < W / 3f)
                railClear = (int) (railV.getLeft() + railV.getTranslationX() + railV.getWidth()) + dp(a, 12);
            int minL = Math.max(mapLeft(content) + dp(a, 8), railClear);
            // V5.9.20: the cards used to stop at the rail / panel edge; let them go anywhere on the screen (not in column mode)
            int dragL = col ? minL : 0, dragR = col ? mr : W;
            layer.searchMove.place(layer.search, mode, head, dragL, dragR);
            layer.turn.place(mode, head, dragL, dragR);
            layer.eta.place(mode, head, dragL, dragR);
            layer.speed.place(mode, head, dragL, dragR);
            FrameLayout.LayoutParams sq = (FrameLayout.LayoutParams) layer.search.getLayoutParams();
            int sLeft = 0, sRight = rightGap, sGrav = Gravity.TOP | Gravity.END;
            int sW = col ? (W - mr) - dp(a, 20) : CARD_W(a);   // V5.9.23: search, turn and arrival cards share one width
            if (sq.topMargin != top || sq.rightMargin != sRight || sq.leftMargin != sLeft || sq.gravity != sGrav || sq.width != sW) {
                sq.gravity = sGrav; sq.width = sW; sq.setMargins(sLeft, top, sRight, 0); layer.search.setLayoutParams(sq);
            }
            layer.setElevation(dp(a, 6));
            gcTurn = current;
            placeGoogleCard(a, layer, dark, cAt[0] + W - rightGap, cAt[1] + top + dp(a, 68));
        } catch (RuntimeException display) {
            ReportLog.i("NatTeslaCards", "not drawn: " + display);
        }
    }

    /** V5.9.23: the one width of the search box, the turn card and the arrival card. */
    static int CARD_W(Context c) { return dp(c, 372); }

    private static final String NATIVE = "com.google.android.libraries.geo.navcore.turncard.views.";
    private static final String[] COVERED = {"TurnCardStepContainerLayout", "TurnCardLaneGuidanceListView",
            "TurnCardNextStepInstructionContainerLayout"};
    private static final java.util.WeakHashMap<View, Boolean> COVERED_VIEWS = new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<Drawable, Boolean> CLEARED = new java.util.WeakHashMap<>();
    private static android.graphics.Bitmap laneBitmap;

    /** First shown view whose class is the named navcore turn-card view. */
    private static View findNative(View view, String simpleName, int depth) {
        if (depth > 30) return null;
        if ((NATIVE + simpleName).equals(view.getClass().getName()) && view.isShown()) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findNative(group.getChildAt(i), simpleName, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void collect(View view, int depth, java.util.List<View> out) {
        if (depth > 30) return;
        String name = view.getClass().getName();
        if (name.startsWith(NATIVE)) {
            for (String covered : COVERED) if (name.endsWith(covered)) out.add(view);
            if (name.endsWith("TurnCardContainerLayout")) out.add(view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), depth + 1, out);
        }
    }

    /**
     * Maps' own turn banner is made see-through (still laid out and bound, so its data keeps flowing), and its ETA card
     * hidden, while the cards here are drawn. Undone when the cards are off or there is no route to show.
     */
    private static void coverNative(Activity a, boolean cover, NatNavigationCard.RouteRead route) {
        View root = a.getWindow().peekDecorView();
        if (root == null) return;
        java.util.List<View> views = new java.util.ArrayList<>();
        collect(root, 0, views);
        // V5.9.26: Maps' own turn card stays VISIBLE next to the NAT turn card (owner wants both at once); it is restyled
        // and placed by placeGoogleCard(). Anything an older build hid is shown again.
        for (View view : views) {
            if (view.getAlpha() != 1f) view.setAlpha(1f);
            COVERED_VIEWS.remove(view);
        }
        View eta = route == null || route.panel == null ? null : route.panel.get();
        if (eta != null) { eta.setAlpha(cover ? 0f : 1f); if (cover) COVERED_VIEWS.put(eta, Boolean.TRUE); }
        if (!cover) {
            for (View view : new java.util.ArrayList<>(COVERED_VIEWS.keySet())) if (view != null) { view.setAlpha(1f); view.setClipBounds(null); }
            COVERED_VIEWS.clear();
        }
    }

    private static final java.util.WeakHashMap<View, Boolean> GCARD = new java.util.WeakHashMap<>();
    private static long gcLogAt;
    private static java.lang.ref.WeakReference<View> gcEta;
    private static int gcGap;
    private static int gcRight, gcTop, gcW, gcMinH;
    private static final java.util.WeakHashMap<View, Boolean> GSTYLED = new java.util.WeakHashMap<>();
    private static boolean gcDark;
    private static NatNativeGuidance.Maneuver gcTurn;
    private static String gcArrowKey = "";
    private static android.graphics.drawable.Drawable gcArrow;
    private static android.graphics.ColorMatrixColorFilter inkNight, inkDay;

    /** V5.9.33: Maps' own maneuver arrow does not show on this banner, so NAT draws the same arrow as its turn card into the empty space left of the text. */
    private static void googleArrow(View card) {
        if (!(card instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) card;
        Context c = card.getContext();
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};   // text left, top, bottom in card pixels
        int[] origin = new int[2]; card.getLocationOnScreen(origin);
        textBox(card, origin, box, 0);
        int slot = box[0] == Integer.MAX_VALUE ? 0 : box[0];
        int size = Math.min(dp(c, 60), slot - dp(c, 20));
        if (gcTurn == null || NatNativeGuidance.rerouting() || gcTurn.routeVersion != NatNativeGuidance.routeVersion() || size < dp(c, 24)) {
            if (gcArrow != null) { g.getOverlay().remove(gcArrow); gcArrow = null; gcArrowKey = ""; }
            return;
        }
        String key = System.identityHashCode(card) + "|" + gcTurn.type + "|" + gcTurn.side + "|" + gcDark;
        if (gcArrow == null || !key.equals(gcArrowKey)) {
            if (gcArrow != null) g.getOverlay().remove(gcArrow);
            gcArrow = new NatNavigationArrow(gcTurn, gcDark, true);
            gcArrowKey = key;
            g.getOverlay().add(gcArrow);
        }
        int x = Math.max(dp(c, 10), (slot - size) / 2), y = Math.max(0, (box[1] + box[2] - size) / 2);
        android.graphics.Rect b = gcArrow.getBounds();
        if (b.left != x || b.top != y || b.width() != size) { gcArrow.setBounds(x, y, x + size, y + size); card.invalidate(); }
        hideUnderArrow(card, origin, gcArrow.getBounds(), 0);   // never two arrows on top of each other
    }

    private static void textBox(View v, int[] origin, int[] box, int depth) {
        if (depth > 25 || v.getVisibility() != View.VISIBLE) return;
        // the small "then" row sits at the far left and is not the block the arrow belongs to
        String word = v instanceof TextView ? ((TextView) v).getText().toString().trim() : "";
        if (v.getWidth() > 0 && !word.isEmpty() && !word.startsWith("แล้ว") && !word.equalsIgnoreCase("Then")) {
            int[] at = new int[2]; v.getLocationOnScreen(at);
            box[0] = Math.min(box[0], at[0] - origin[0] + ((TextView) v).getCompoundPaddingLeft());
            box[1] = Math.min(box[1], at[1] - origin[1]);
            box[2] = Math.max(box[2], at[1] - origin[1] + v.getHeight());
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) textBox(g.getChildAt(i), origin, box, depth + 1); }
    }

    private static void hideUnderArrow(View v, int[] origin, android.graphics.Rect slot, int depth) {
        if (depth > 25) return;
        if (v instanceof android.widget.ImageView && v.getWidth() > 0) {
            int[] at = new int[2]; v.getLocationOnScreen(at);
            if (slot.contains(at[0] - origin[0] + v.getWidth() / 2, at[1] - origin[1] + v.getHeight() / 2) && v.getAlpha() != 0f) v.setAlpha(0f);
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) hideUnderArrow(g.getChildAt(i), origin, slot, depth + 1); }
    }

    /** Why Maps' own arrow does not show: each picture's size, state and average colour before NAT's ink filter. */
    private static void images(View v, StringBuilder sb, int depth) {
        if (depth > 25 || sb.length() > 2000) return;
        if (v instanceof android.widget.ImageView) {
            android.graphics.drawable.Drawable d = ((android.widget.ImageView) v).getDrawable();
            sb.append('[').append(v.getWidth()).append('x').append(v.getHeight()).append(" v").append(v.getVisibility()).append(" a=").append(v.getAlpha())
              .append(' ').append(d == null ? "no drawable" : d.getClass().getSimpleName());
            if (d != null) try {
                android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.drawable.Drawable copy = d.getConstantState() == null ? null : d.getConstantState().newDrawable().mutate();
                if (copy != null) {
                    copy.setBounds(0, 0, 32, 32); copy.draw(new Canvas(bm));
                    long r = 0, g = 0, b = 0, n = 0;
                    for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) { int px = bm.getPixel(x, y);
                        if ((px >>> 24) > 128) { r += (px >> 16) & 255; g += (px >> 8) & 255; b += px & 255; n++; } }
                    sb.append(" solid=").append(n).append(n == 0 ? "" : " rgb=" + (r / n) + "," + (g / n) + "," + (b / n));
                }
                bm.recycle();
            } catch (RuntimeException e) { sb.append(" unreadable"); }
            sb.append("] ");
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) images(g.getChildAt(i), sb, depth + 1); }
    }

    private static void tree(View v, StringBuilder sb, int depth) {
        if (depth > 12 || sb.length() > 3000) return;
        sb.append(depth).append(':').append(v.getClass().getSimpleName()).append('[').append(v.getLeft()).append(',').append(v.getTop())
          .append(' ').append(v.getWidth()).append('x').append(v.getHeight()).append(" v").append(v.getVisibility()).append(v.getBackground() == null ? "" : " bg").append("] ");
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) tree(g.getChildAt(i), sb, depth + 1); }
    }

    /**
     * V5.9.26: Maps' own green turn card (arrow, distance, street, lane arrows, mic) shown together with the NAT turn card:
     * same width as the other cards, same card colour and ink, right-aligned under the NAT turn card.
     */
    private static void placeGoogleCard(Activity a, Layer layer, boolean dark, int rightScreen, int fallbackTopScreen) {
        try {
            View root = a.getWindow().peekDecorView();
            View card = root == null ? null : findNative(root, "TurnCardContainerLayout", 0);
            if (card == null || card.getWidth() <= 0) return;
            int top = fallbackTopScreen;
            gcEta = new java.lang.ref.WeakReference<>(layer.eta);
            gcGap = dp(a, 12);
            gcRight = rightScreen; gcTop = top; gcW = CARD_W(a); gcMinH = dp(a, 128);
            if (System.currentTimeMillis() - gcLogAt > 8000) {
                gcLogAt = System.currentTimeMillis();
                StringBuilder sb = new StringBuilder("googleCard: " + card.getWidth() + "x" + card.getHeight() + " clip=" + card.getClipBounds()
                        + " children=");
                if (card instanceof ViewGroup) { ViewGroup g = (ViewGroup) card; for (int i = 0; i < g.getChildCount(); i++) { View ch = g.getChildAt(i);
                    sb.append(ch.getClass().getSimpleName()).append('[').append(ch.getWidth()).append('x').append(ch.getHeight()).append(" v=").append(ch.getVisibility()).append(" a=").append(ch.getAlpha()).append("] "); } }
                ReportLog.i("NatTeslaCards", sb.toString());
                StringBuilder t = new StringBuilder("googleCardTree: "); tree(card, t, 0);
                ReportLog.i("NatTeslaCards", t.toString());
                StringBuilder im = new StringBuilder("googleCardImages: "); images(card, im, 0);
                ReportLog.i("NatTeslaCards", im.toString());
            }
            gcDark = dark;
            card.setAlpha(1f);
            restyleGoogle(card, card, dark, 0);
            if (!GCARD.containsKey(card)) {
                GCARD.put(card, Boolean.TRUE);
                final java.lang.ref.WeakReference<View> ref = new java.lang.ref.WeakReference<>(card);
                card.getViewTreeObserver().addOnPreDrawListener(() -> {
                    View v = ref.get();
                    if (v != null && v.isShown()) {
                        // V5.9.27: Maps clips this banner to a thin strip (only the lane row showed on the car) - lift the clip
                        // on the banner and every parent, and make it as wide and at least as tall as the NAT turn card.
                        if (v.getClipBounds() != null) v.setClipBounds(null);
                        for (android.view.ViewParent pp = v.getParent(); pp instanceof ViewGroup; pp = pp.getParent()) {
                            ViewGroup pg = (ViewGroup) pp; if (pg.getClipChildren()) pg.setClipChildren(false);
                            if (pg == v.getRootView()) break;
                        }
                        if (v instanceof ViewGroup) { ViewGroup vg = (ViewGroup) v; vg.setClipChildren(false); vg.setClipToPadding(false); }
                        android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
                        if (lp != null && (lp.width != gcW || lp.height != -2)) { lp.width = gcW; lp.height = -2; v.setLayoutParams(lp); }
                        if (v.getMinimumHeight() != gcMinH) v.setMinimumHeight(gcMinH);
                        // V5.9.33: Maps writes its own white text again on every distance update; on the light day card it
                        // vanished until the next NAT update, so the ink is put back before every frame.
                        restyleGoogle(v, v, gcDark, 0);
                        googleArrow(v);
                        int[] at = new int[2]; v.getLocationOnScreen(at);
                        // V5.9.28: the Google card rides directly on top of the arrival card (follows it when it is dragged)
                        int want = gcTop;
                        int rightWant = gcRight;
                        View et = gcEta == null ? null : gcEta.get();
                        if (et != null && et.getVisibility() == View.VISIBLE && et.getHeight() > 0) {
                            int[] el = new int[2]; et.getLocationOnScreen(el);
                            want = el[1] - v.getHeight() - gcGap;
                            rightWant = el[0] + et.getWidth();
                        }
                        int dx = (rightWant - v.getWidth()) - at[0], dy = want - at[1];
                        if (Math.abs(dx) > 1) v.setTranslationX(v.getTranslationX() + dx);
                        if (Math.abs(dy) > 1) v.setTranslationY(v.getTranslationY() + dy);
                    }
                    return true;
                });
            }
        } catch (RuntimeException e) { ReportLog.i("NatTeslaCards", "googleCard skipped: " + e); }
    }

    private static android.graphics.ColorMatrixColorFilter googleInk(boolean dark) {
        int ink = dark ? 0xfff2f3f5 : 0xff171a20;
        float r = (ink >> 16) & 0xff, g = (ink >> 8) & 0xff, b = ink & 0xff;
        // colour = card ink; opacity = Maps' own opacity, lowered for pixels darker than white so the lanes to use stay brightest
        return new android.graphics.ColorMatrixColorFilter(new float[]{
                0, 0, 0, 0, r,
                0, 0, 0, 0, g,
                0, 0, 0, 0, b,
                0.45f, 0.885f, 0.165f, 1f, -382.5f});
    }

    private static android.graphics.ColorMatrixColorFilter cachedInk(boolean dark) {
        if (dark) { if (inkNight == null) inkNight = googleInk(true); return inkNight; }
        if (inkDay == null) inkDay = googleInk(false);
        return inkDay;
    }

    private static void restyleGoogle(View root, View v, boolean dark, int depth) {
        if (v == null || depth > 25) return;
        Context c = v.getContext();
        int ink = dark ? 0xfff2f3f5 : 0xff171a20;
        if (v == root) {
            Boolean done = GSTYLED.get(v);
            if (done == null || done != dark) { GSTYLED.put(v, dark); v.setBackground(NatLuxury.card(c, dark, 20)); }
            v.setElevation(dp(c, 3));
        } else if (v.getBackground() != null && !(v instanceof android.widget.ImageView && v.getWidth() < dp(c, 70))) {
            v.setBackground(null);   // V5.9.29: every Maps band, the green 'then' strip included; the card colour comes from the container
        }
        if (v instanceof TextView) {
            ((TextView) v).setTextColor(ink);
        } else if (v instanceof android.widget.ImageView) {
            ((android.widget.ImageView) v).setColorFilter(cachedInk(dark));
        } else if (!(v instanceof ViewGroup) && v.getClass().getName().startsWith(NATIVE)) {
            Boolean done = GSTYLED.get(v);
            if (done == null || done != dark) {
                GSTYLED.put(v, dark);
                android.graphics.Paint p = new android.graphics.Paint();
                p.setColorFilter(googleInk(dark));
                v.setLayerType(View.LAYER_TYPE_HARDWARE, p);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) restyleGoogle(root, g.getChildAt(i), dark, depth + 1);
        }
    }

    private static final java.util.WeakHashMap<View, Boolean> HELD = new java.util.WeakHashMap<>();
    /** Keeps a covered native view at alpha 0 on every frame, even when Maps animates it back in. */
    private static void holdHidden(View view) {
        if (HELD.containsKey(view)) return;
        HELD.put(view, Boolean.TRUE);
        final java.lang.ref.WeakReference<View> ref = new java.lang.ref.WeakReference<>(view);
        view.getViewTreeObserver().addOnPreDrawListener(() -> {
            View v = ref.get();
            if (v != null && COVERED_VIEWS.containsKey(v) && v.getAlpha() != 0f) v.setAlpha(0f);
            return true;
        });
    }

    /** Maps' own lane arrows (which lane to take) copied from its view into this card, drawn in the card's ink. */
    private static boolean mirrorLanes(Activity a, Layer l, boolean dark) {
        try { return mirrorLanesUnsafe(a, l, dark); }
        catch (RuntimeException e) { ReportLog.i("NatTeslaCards", "mirrorLanes skipped: " + e); return false; }
    }

    /** V5.9.23: lane in words from Maps' instruction text; null when it names no lane. */
    static String laneHintOf(String s) {
        if (s == null) return null;
        String t = s.toLowerCase(Locale.ROOT);
        boolean left = t.contains("ช่องทางซ้าย") || t.contains("ช่องซ้าย") || t.contains("ชิดซ้าย") || t.contains("ซ้ายสุด")
                || t.contains("left lane") || t.contains("keep left") || t.contains("left 2 lanes") || t.contains("left two lanes");
        boolean right = t.contains("ช่องทางขวา") || t.contains("ช่องขวา") || t.contains("ชิดขวา") || t.contains("ขวาสุด")
                || t.contains("right lane") || t.contains("keep right") || t.contains("right 2 lanes") || t.contains("right two lanes");
        boolean mid = t.contains("ช่องทางกลาง") || t.contains("ช่องกลาง") || t.contains("middle lane") || t.contains("center lane");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d)\\s*ช่องทาง").matcher(s);
        String n = m.find() ? m.group(1) + " " : "";
        if (mid) return "ช่องทางกลาง";
        if (left && !right) return "\u25C0  ใช้" + (n.isEmpty() ? "" : " " + n) + "ช่องทางซ้าย";
        if (right && !left) return "ใช้" + (n.isEmpty() ? "" : " " + n) + "ช่องทางขวา  \u25B6";
        return null;
    }

    private static long laneDiagAt;
    /** For the problem report: whether Maps' own lane view exists and is sized when no lanes are drawn. */
    private static void laneDiag(View root) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (root == null || now - laneDiagAt < 8000) return;
        laneDiagAt = now;
        try {
            View any = findAnyNative(root, "TurnCardLaneGuidanceListView", 0);
            int items = -1;
            if (any != null) {
                for (java.lang.reflect.Field f : any.getClass().getDeclaredFields()) {
                    if (java.util.List.class.isAssignableFrom(f.getType())) { f.setAccessible(true); Object o = f.get(any); items = o == null ? 0 : ((java.util.List<?>) o).size(); break; }
                }
            }
            ReportLog.i("NatTeslaCards", "lanes: view=" + (any != null) + (any == null ? "" : " shown=" + any.isShown()
                    + " size=" + any.getWidth() + "x" + any.getHeight() + " vis=" + any.getVisibility()) + " laneItems=" + items);
        } catch (Exception ignored) { }
    }

    private static View findAnyNative(View view, String simpleName, int depth) {
        if (depth > 30) return null;
        if ((NATIVE + simpleName).equals(view.getClass().getName())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { View f = findAnyNative(group.getChildAt(i), simpleName, depth + 1); if (f != null) return f; }
        }
        return null;
    }

    private static boolean mirrorLanesUnsafe(Activity a, Layer l, boolean dark) {
        View root = a.getWindow().peekDecorView();
        View source = root == null ? null : findNative(root, "TurnCardLaneGuidanceListView", 0);
        if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) { laneDiag(root); return false; }
        int w = source.getWidth(), h = source.getHeight();
        if (laneBitmap == null || laneBitmap.getWidth() != w || laneBitmap.getHeight() != h) {
            laneBitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        }
        laneBitmap.eraseColor(0);
        source.draw(new Canvas(laneBitmap));
        l.lanes.setImageBitmap(laneBitmap);
        l.lanes.invalidate();
        l.lanes.setColorFilter(inkFilter(dark));
        return true;
    }

    /**
     * V5.5.9 (Claude): repaint Maps' artwork in the card's ink but keep its brightness differences, so the lanes to
     * use stay bright and the other lanes dim (a flat one-colour fill made every lane look the same).
     */
    private static android.graphics.ColorMatrixColorFilter inkFilter(boolean dark) {
        int ink = dark ? 0xfff2f3f5 : 0xff171a20; // V5.9.0: Tesla — white / near-black lanes; unused lanes stay dim
        float r = (ink >> 16) & 0xff, g = (ink >> 8) & 0xff, b = ink & 0xff;
        return new android.graphics.ColorMatrixColorFilter(new float[]{
                0, 0, 0, 0, r,
                0, 0, 0, 0, g,
                0, 0, 0, 0, b,
                0.15f, 0.295f, 0.055f, 0.5f, -127.5f});
    }

    private static android.graphics.Bitmap turnBitmap;
    /** Maps' own big turn arrow (slight left/right, keep lane, fork, U-turn, roundabout…) copied into this card. */
    private static boolean mirrorTurnIcon(Activity a, Layer l, boolean dark) {
        try { return mirrorTurnIconUnsafe(a, l, dark); }
        catch (RuntimeException e) { ReportLog.i("NatTeslaCards", "mirrorTurnIcon skipped: " + e); return false; }
    }

    private static boolean mirrorTurnIconUnsafe(Activity a, Layer l, boolean dark) {
        View root = a.getWindow().peekDecorView();
        View step = root == null ? null : findNative(root, "TurnCardStepContainerLayout", 0);
        ImageView best = step == null ? null : largestImage(step, null, 0);
        if (best == null || best.getWidth() <= 0 || best.getHeight() <= 0) return false;
        int w = best.getWidth(), h = best.getHeight();
        if (turnBitmap == null || turnBitmap.getWidth() != w || turnBitmap.getHeight() != h)
            turnBitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        turnBitmap.eraseColor(0);
        best.draw(new Canvas(turnBitmap));
        l.arrow.setImageBitmap(turnBitmap);
        l.arrow.setColorFilter(inkFilter(dark));
        l.arrow.invalidate();
        return true;
    }

    private static ImageView largestImage(View v, ImageView best, int depth) {
        if (depth > 12 || v.getVisibility() != View.VISIBLE) return best;
        if (v instanceof ImageView && ((ImageView) v).getDrawable() != null && v.getWidth() > 0
                && (best == null || v.getWidth() * v.getHeight() > best.getWidth() * best.getHeight())) best = (ImageView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) best = largestImage(g.getChildAt(i), best, depth + 1);
        }
        return best;
    }

    private static void style(Layer l, boolean dark) {
        Context c = l.getContext();
        int edge = dark ? 0x26ffffff : 0x1f000000;
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560;
        // V5.9.33: restyling every update swapped backgrounds and toggled the speed sign's shadow twice a second
        String styleKey = "style:" + dark;
        if (styleKey.equals(l.getContentDescription())) return;
        l.setContentDescription(styleKey);
        for (LinearLayout card : new LinearLayout[]{l.turn, l.eta, l.speed}) {
            // V5.8.0 (Claude): Minimal Luxury — matte glass, thin champagne-gold edge
            card.setBackground(NatLuxury.card(c, dark, 20));
            card.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
            card.setElevation(dp(c, 3));
            if (card == l.turn) {   // V5.9.31: blue accent bar on the left edge of the turn card
                android.graphics.drawable.GradientDrawable bar = new android.graphics.drawable.GradientDrawable();
                bar.setCornerRadius(dp(c, 2));
                bar.setColor(dark ? 0xff4c9bff : 0xff2f6fed);
                android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{card.getBackground(), bar});
                ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
                ld.setLayerWidth(1, dp(c, 5));
                ld.setLayerInset(1, dp(c, 7), dp(c, 14), 0, dp(c, 14));
                card.setBackground(ld);
                card.setPadding(dp(c, 24), dp(c, 14), dp(c, 18), dp(c, 14));
            }
            if (card == l.speed) { card.setBackground(null); card.setPadding(0, 0, 0, 0); card.setElevation(0); }   // V5.9.31: round sign, no card behind it
        }
        l.dist.setTextColor(ink);
        l.street.setTextColor(sub);
        l.laneHint.setTextColor(ink);
        l.street2.setTextColor(sub);
        l.dist2.setTextColor(sub);
        l.etaTime.setTextColor(ink);
        l.etaMeta.setTextColor(sub);
        l.etaBattery.setTextColor(sub);
        l.etaPlace.setTextColor(sub);
        {   // V5.9.31: deep-blue "End Trip" button
            l.endLabel.setTextColor(0xffffffff);
            l.endLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            android.graphics.drawable.GradientDrawable eb = new android.graphics.drawable.GradientDrawable();
            eb.setCornerRadius(dp(c, 12));
            eb.setColor(dark ? 0xff1f4fd0 : 0xff1d4ed8);
            l.endLabel.setBackground(eb);
        }
        l.moreLabel.setTextColor(sub);
        l.divider.setBackgroundColor(edge);
        l.progress.dark = dark;
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setCornerRadius(dp(c, 10));
        pill.setColor(dark ? 0xf2101114 : NatLuxury.DAY_CARD);
        l.search.setBackground(pill);
        l.search.setTextColor(sub);
        l.search.setElevation(dp(c, 3));
        if (l.searchIcon != null) l.searchIcon.tint(sub);
        l.speedText.setTextColor(ink);
        l.chargeBtn.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable cb = new android.graphics.drawable.GradientDrawable();
        cb.setCornerRadius(dp(c, 8));
        cb.setColor(NatLuxury.GOLD);
        l.chargeBtn.setBackground(cb);
        l.arrow.glow(ink, 0f);   // V5.9.15: Tesla arrows are flat — no breathing glow
        l.arrow2.glow(ink, 0f);
    }

    private static void bindTurn(Activity a, Layer l, NatNativeGuidance.Maneuver cur, NatNativeGuidance.Maneuver then,
                                 boolean dark) {
        l.turn.setVisibility(cur == null ? View.GONE : View.VISIBLE);
        if (cur == null) return;
        // V5.9.29: always NAT's own arrow drawn from the maneuver (right/left/U-turn/roundabout...); the copied Maps picture was blank
        l.arrow.clearColorFilter(); l.arrow.setImageDrawable(new NatNavigationArrow(cur, dark, true));
        l.dist.setText(cur.distance());
        l.street.setText(cur.road.isEmpty() ? cur.label() : cur.road);
        boolean hasLanes = mirrorLanes(a, l, dark);
        l.lanes.setVisibility(hasLanes ? View.VISIBLE : View.GONE);
        String hint = hasLanes ? null : laneHintOf(cur.road + " " + cur.label());
        l.laneHint.setText(hint == null ? "" : hint);
        l.laneHint.setVisibility(hint == null ? View.GONE : View.VISIBLE);
        // V5.8.1 (Claude): lane picture grows when the turn is under 300 m
        double left = NatNavigationSummary.routeKm(cur.distance());
        int laneH = dp(a, Double.isFinite(left) && left < 0.3 ? 120 : 84);   // V5.9.16: bigger lane row, easier to read while driving
        ViewGroup.LayoutParams lp = l.lanes.getLayoutParams();
        if (hasLanes && lp != null && lp.height != laneH) { lp.height = laneH; l.lanes.setLayoutParams(lp); }
        View row2 = l.turn.findViewWithTag("then");
        if (row2 != null) row2.setVisibility(then == null ? View.GONE : View.VISIBLE);
        bindSteps(a, l, cur, then, dark);
        if (then != null) {
            l.arrow2.setImageDrawable(new NatNavigationArrow(then, dark, false));
            l.street2.setText(then.road.isEmpty() ? then.label() : then.road);
            l.dist2.setText(then.distance());
        }
    }

    private static long tripVersion = -1;
    private static double tripStartKm = Double.NaN, tripKm = -1;
    private static int tripStartMin = -1, tripSoc = -1;
    private static long tripStartedAt, tripSeenAt;
    private static float tripDone;
    private static boolean columnNow;
    private static String stableMode, pendingMode;
    private static int stableMr, pendingCount;
    private static String modeNow = "m1";
    private static int headNow;
    private static double tripStartSoc = Double.NaN;
    private static String tripPlace;
    private static boolean tripDark = true;

    /** V5.8.0 (Claude): guidance ended right after the bar was nearly full -> fill it and show the summary card. */
    private static void arrived(Activity a, View found) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (tripVersion == -1 || tripDone < .85f || now - tripSeenAt > 15000) return;
        if (found instanceof Layer) ((Layer) found).progress.set(1f);
        double endSoc = BydBatteryPatch.modelSoc();
        int used = Double.isFinite(tripStartSoc) && Double.isFinite(endSoc) && tripStartSoc >= endSoc ? (int) Math.round(tripStartSoc - endSoc) : -1;
        logTrip(a, tripPlace, tripKm, now - tripStartedAt, used);
        NatLuxury.arrival(a, tripPlace, now - tripStartedAt, tripKm, used, Double.isFinite(endSoc) ? (int) Math.round(endSoc) : tripSoc, tripDark);
        tripVersion = -1; tripDone = 0; tripStartKm = Double.NaN;
        a.getSharedPreferences("nat_tesla_cards", 0).edit().remove("trip_stops").apply();
    }

    /** V5.8.0 (Claude): Maps' speed limit as a road sign, with the car's speed; red and pulsing when over. */
    private static void bindSpeed(Activity a, Layer l, boolean dark) {
        int limit = -1, kmh = NatLuxury.speedKmh(a);
        try { limit = NatLuxury.speedLimit(a); } catch (RuntimeException ignored) { }
        boolean over = limit > 0 && kmh > limit + 2;
        l.sign.setVisibility(limit > 0 || kmh >= 0 ? View.VISIBLE : View.GONE);
        l.sign.set(limit, over, kmh, dark);
        double soc = BydBatteryPatch.modelSoc();
        String bat = ""; // V5.9.20: battery removed from the speed card
        android.text.SpannableString st = new android.text.SpannableString((kmh < 0 ? "" : kmh + " กม/ชม") + bat);
        if (!bat.isEmpty()) {
            int from = st.length() - bat.length();
            st.setSpan(new android.text.style.ForegroundColorSpan(soc >= 20 ? NatLuxury.GREEN : NatLuxury.AMBER), from, st.length(), 0);
            st.setSpan(new android.text.style.RelativeSizeSpan(.7f), from, st.length(), 0);
        }
        l.speedText.setText(st);
        l.speedText.setTextColor(over ? NatLuxury.RED : (dark ? 0xffeef1f4 : 0xff1c1f24));
        l.speed.setVisibility(limit > 0 || kmh >= 0 || (columnNow && !bat.isEmpty()) ? View.VISIBLE : View.GONE);
    }

    private static void texts(View view, java.util.List<TextView> out, int depth) {
        if (depth > 12) return;
        if (view instanceof TextView) out.add((TextView) view);
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) texts(g.getChildAt(i), out, depth + 1);
        }
    }

    private static boolean isEndWord(String t) {
        String v = t.toLowerCase(Locale.ROOT);
        return v.contains("จบ") || v.contains("end") || v.contains("exit") || v.contains("ออก");
    }

    /** The place name on Maps' own trip card: the first text that is not a time, distance, percent or button. */
    private static String place(View panel) {
        if (panel == null) return "";
        java.util.List<TextView> all = new java.util.ArrayList<>();
        texts(panel, all, 0);
        for (TextView t : all) {
            String v = t.getText() == null ? "" : t.getText().toString().trim();
            if (v.length() < 3 || isEndWord(v) || v.matches(".*[0-9]+\\s*(%|:|กม|km|mi|นาที|min|ชม|h).*")) continue;
            return v;
        }
        return "";
    }

    /** A tap on this card's own "end trip" / "more" passes to Maps' button of the same name; never a new action. */
    private static void forward(Activity a, View panel, boolean end) {
        if (panel == null || !NatUiInteraction.canEdit(a)) return;
        java.util.List<TextView> all = new java.util.ArrayList<>();
        texts(panel, all, 0);
        for (TextView t : all) {
            CharSequence label = t.getText();
            if (end ? label != null && isEndWord(label.toString()) : t.getContentDescription() != null) {
                View target = t;
                for (int i = 0; i < 3 && !target.isClickable() && target.getParent() instanceof View; i++) target = (View) target.getParent();
                if (target.isClickable()) { target.performClick(); return; }
            }
        }
        if (!end) {
            java.util.List<View> clickable = new java.util.ArrayList<>();
            clickables(panel, clickable, 0);
            if (clickable.size() > 1) clickable.get(clickable.size() - 1).performClick();
        }
    }

    private static void clickables(View view, java.util.List<View> out, int depth) {
        if (depth > 12) return;
        if (view.isClickable() && view.getWidth() > 0) out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) clickables(g.getChildAt(i), out, depth + 1);
        }
    }

    /** V5.9.17: Maps' trip panel gives no readable place name on the car, so use the destination NAT itself started. */
    private static String lastDestName = "";
    private static long lastDestAt = 0L;
    private static String knownDestination(Context c) {
        java.util.List<Stop> trip = loadTrip(c);
        if (!trip.isEmpty()) {
            String n = trip.get(trip.size() - 1).name;
            if (n != null && !n.trim().isEmpty() && !n.matches("^-?[0-9.]+,\\s*-?[0-9.]+$")) return n.trim();
        }
        return lastDestName == null ? "" : lastDestName;
    }

    private static void bindTrip(Activity a, Layer l, NatNavigationCard.RouteRead r, boolean dark) {
        boolean ok = r != null && !r.held;
        l.eta.setVisibility(ok ? View.VISIBLE : View.GONE);
        if (!ok) {
            if (lastDestAt != 0L && android.os.SystemClock.elapsedRealtime() - lastDestAt > 120000L) { lastDestName = ""; lastDestAt = 0L; }
            return;
        }
        View panel = r.panel == null ? null : r.panel.get();
        l.etaTime.setText(r.eta == null ? "—" : r.eta);
        String km = Double.isFinite(r.km) ? String.format(Locale.ROOT, "%.0f กม.", r.km) : "";
        String dur = r.duration == null ? "" : r.duration;
        l.etaMeta.setText((dur + (dur.isEmpty() || km.isEmpty() ? "" : " · ") + km).trim());
        lastArrivalSoc = r.soc;
        String name = place(panel);
        if (name.isEmpty()) name = knownDestination(a);
        l.etaPlace.setText(name.isEmpty() ? "แบตเตอรี่เมื่อถึง" : name);
        Integer soc = r.soc < 0 ? null : r.soc;
        int ink = dark ? 0xffedf4fa : 0xff16222d;
        l.etaBattery.setText(soc == null ? "—" : soc + "%");
        int level = soc == null ? ink : soc >= 20 ? NatLuxury.GREEN : soc >= 10 ? NatLuxury.AMBER : NatLuxury.RED;
        int target = a.getSharedPreferences("nat_tesla_cards", 0).getBoolean("trip_planner", true) ? arrivalTarget(a) : 0;
        boolean belowTarget = soc != null && target > 0 && soc < target;
        l.chargeBtn.setText(belowTarget ? "\u26A1  แบตถึง " + soc + "% < เป้า " + target + "% · แวะชาร์จ" : "\u26A1  แวะชาร์จ");
        l.chargeBtn.setVisibility(soc != null && (soc < 20 || belowTarget) ? View.VISIBLE : View.GONE);
        if (belowTarget && tripVersion != warnedVersion) {
            warnedVersion = tripVersion;
            android.widget.Toast.makeText(a, "คาดว่าแบตตอนถึง " + soc + "% ต่ำกว่าเป้า " + target + "% — แตะ ⚡ เพื่อดูที่ชาร์จ", android.widget.Toast.LENGTH_LONG).show();
        }
        int shownLevel = dark ? level : 0xff000000;   // V5.9.20: green is unreadable on the light card by day; night unchanged
        l.etaBattery.setTextColor(shownLevel);
        l.etaBattery.setTypeface(Typeface.DEFAULT_BOLD);
        l.batteryIcon.set(soc, shownLevel);
        // V5.8.0 (Claude): the bar used to stop near 80 % because Maps' last readings before arrival were missing;
        // it now also follows the minutes left, never goes backwards, and finishes at 100 % on arrival.
        int mins = NatLuxury.minutes(r.duration);
        long now = android.os.SystemClock.elapsedRealtime();
        if (r.routeVersion != tripVersion || !Double.isFinite(tripStartKm)) {
            boolean reroute = tripVersion != -1 && now - tripSeenAt < 60000 && tripDone > 0 && tripDone < .97f;
            tripVersion = r.routeVersion; tripStartKm = r.km; tripStartMin = mins;
            if (!reroute) { tripStartedAt = now; tripDone = 0; tripStartSoc = BydBatteryPatch.modelSoc(); }
            else tripDone = 0;
        } else {
            if (Double.isFinite(r.km)) tripStartKm = Math.max(tripStartKm, r.km);
            if (mins > tripStartMin) tripStartMin = mins;
        }
        float f = -1;
        if (Double.isFinite(r.km) && tripStartKm > 0) f = (float) (1 - r.km / tripStartKm);
        else if (mins >= 0 && tripStartMin > 0) f = 1 - mins / (float) tripStartMin;
        if (Double.isFinite(r.km) && r.km < 0.06) f = 1;
        if (f >= 0) tripDone = Math.max(tripDone, Math.min(1, f));
        tripSeenAt = now; tripKm = Double.isFinite(tripStartKm) ? tripStartKm : tripKm; tripSoc = r.soc;
        tripPlace = name; tripDark = dark;
        l.progress.set(tripDone);
        l.progress.accent = NatLuxury.traffic(panel, r.duration, r.eta);
        LAST_PANEL = r.panel;
        l.endLabel.setOnClickListener(v -> forward(a, r.panel == null ? null : r.panel.get(), true));
        l.moreLabel.setOnClickListener(v -> {
            a.getSharedPreferences("nat_tesla_cards", 0).edit().putBoolean("menu_open", actionsFolded(a)).apply();
            bindActions(a, l, panel, dark);
        });
        bindActions(a, l, panel, dark);
    }

    private static final class BatteryIcon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Integer soc;
        private int color = 0xff16222d;
        BatteryIcon(Context c) { super(c); setLayerType(LAYER_TYPE_SOFTWARE, null); }
        void set(Integer soc, int color) { this.soc = soc; this.color = color; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), body = w * .88f;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(h * .12f);
            c.drawRoundRect(h * .06f, h * .06f, body, h - h * .06f, h * .28f, h * .28f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawRect(body + h * .06f, h * .35f, w - 1, h * .65f, p);
            if (soc != null) {
                float inner = (body - h * .30f) * Math.max(0, Math.min(100, soc)) / 100f;
                p.setShadowLayer(h * .45f, 0, 0, color);
                c.drawRoundRect(h * .22f, h * .24f, h * .22f + inner, h - h * .24f, h * .12f, h * .12f, p);
                p.clearShadowLayer();
            }
        }
    }

    /** Trip progress: thin grey line, the part travelled in colour, small dot at the car (flat, Tesla-style). */
    private static final class TripBar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float done;
        boolean dark;
        int accent; // Maps' traffic colour (green / orange / red); 0 = Tesla blue
        TripBar(Context c) { super(c); }
        void set(float fraction) { done = Math.max(0, Math.min(1, fraction)); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            // V5.9.15 (Claude): Tesla's trip line is a thin flat line with a small dot; no glow, shine or pulse.
            float w = getWidth(), cy = getHeight() / 2f, t = Math.max(3f, getHeight() * .22f), x = Math.max(t, w * done);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(t);
            p.setColor(dark ? 0x556f7d89 : 0x555d6b77);
            c.drawLine(t, cy, w - t, cy, p);
            int a = accent != 0 ? accent : NatLuxury.GOLD;
            p.setColor(a);
            c.drawLine(t, cy, x, cy, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(x, cy, t * 1.5f, p);
        }
    }

    /** Turn arrow with a soft breathing glow of colour around its shape. */
    static final class GlowImage extends ImageView {
        private final Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
        private android.graphics.Bitmap halo;
        private Object haloKey;
        private int haloW, haloH, color = 0xff3dd6ff;
        private float strength = 1f;
        GlowImage(Context c) { super(c); }
        void glow(int color, float strength) { this.color = color; this.strength = strength; invalidate(); }
        @Override public void setImageDrawable(android.graphics.drawable.Drawable d) { super.setImageDrawable(d); haloKey = null; }
        @Override public void setImageBitmap(android.graphics.Bitmap b) { super.setImageBitmap(b); haloKey = null; }
        @Override protected void onDraw(Canvas c) {
            android.graphics.drawable.Drawable d = getDrawable();
            int w = getWidth(), h = getHeight();
            if (strength > 0f && d != null && w > 0 && h > 0) {
                try {
                    if (halo == null || haloKey != d || haloW != w || haloH != h) {
                        android.graphics.Bitmap shape = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
                        Canvas sc = new Canvas(shape);
                        sc.concat(getImageMatrix());
                        d.draw(sc);
                        Paint bp = new Paint();
                        bp.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(4, w * .14f), android.graphics.BlurMaskFilter.Blur.NORMAL));
                        int[] off = new int[2];
                        halo = shape.extractAlpha(bp, off);
                        haloOff = off;
                        shape.recycle();
                        haloKey = d; haloW = w; haloH = h;
                    }
                    long now = android.os.SystemClock.uptimeMillis();
                    float pulse = (float) (0.55 + 0.45 * Math.sin(now / 420.0));
                    blur.setColor(color);
                    blur.setAlpha((int) (255 * strength * (0.45f + 0.55f * pulse)));
                    c.drawBitmap(halo, haloOff[0], haloOff[1], blur);
                    if (isShown()) postInvalidateDelayed(50);
                } catch (RuntimeException | OutOfMemoryError e) {
                    halo = null;
                }
            }
            super.onDraw(c);
        }
        private int[] haloOff = new int[2];
    }

    /** Left edge of NAT's right-hand panels, i.e. the right edge of the visible map. */
    static int mapRight(ViewGroup content) {
        int w = content.getWidth(), right = w;
        for (int i = 0; i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE && "nat_v201_overlay".equals(v.getTag()) && v.getLeft() > w / 3 && v.getLeft() < right)
                right = v.getLeft();
        }
        return right;
    }

    /** Right edge of a NAT panel standing on the left of the map (0 when none). */
    static int mapLeft(ViewGroup content) {
        int w = content.getWidth(), left = 0;
        for (int i = 0; i < content.getChildCount(); i++) {
            View v = content.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE && "nat_v201_overlay".equals(v.getTag()) && v.getRight() < w * 2 / 3 && v.getRight() > left)
                left = v.getRight();
        }
        return left;
    }

    private static final java.util.WeakHashMap<View, Boolean> MIRRORED = new java.util.WeakHashMap<>();

    /**
     * V5.5.7 (Claude): the owner wants Maps' own round buttons (settings, mute, compass, report, layers, zoom) on the
     * left of the map. They are only translated, never re-parented or clicked, so Maps keeps full control of them.
     */
    static void mirrorControls(Activity a) {
        guardAddStop(a);
        NatLuxury.guardRouteRows(a);
        try {
            ViewGroup content = a.findViewById(android.R.id.content);
            if (content == null || content.getWidth() <= 0) return;
            int mapRight = mapRight(content), max = dp(a, 140);
            int[] at = new int[2]; content.getLocationOnScreen(at);
            java.util.List<View> found = new java.util.ArrayList<>();
            controls(content, found, 0, max);
            java.util.List<View> moving = new java.util.ArrayList<>();
            for (View v : found) {
                int[] p = new int[2]; v.getLocationOnScreen(p);
                float left = p[0] - at[0] - v.getTranslationX(), cx = left + v.getWidth() / 2f;
                // V5.5.9 (Claude): only the floating buttons hugging the map's right edge. Buttons inside panels
                // (e.g. the ✕ that removes a stop) stay where they are.
                float gap = mapRight - (left + v.getWidth());
                if (cx > mapRight * 0.72f && cx < mapRight && gap < dp(a, 72)) moving.add(v);
            }
            for (View v : new java.util.ArrayList<>(MIRRORED.keySet())) {
                if (v != null && !moving.contains(v)) v.setTranslationX(0f);
                if (v == null || !moving.contains(v)) MIRRORED.remove(v);
            }
            int clear = 0;
            for (View v : moving) {
                int[] p = new int[2]; v.getLocationOnScreen(p);
                float left = p[0] - at[0] - v.getTranslationX();
                float target = mapRight - (left + v.getWidth());   // same gap from the left edge as it had from the right
                v.setTranslationX(target + clear - left);
                MIRRORED.put(v, Boolean.TRUE);
            }
            hitTargets(a, content, moving);
            rail(a, content, moving);
        } catch (RuntimeException e) {
            ReportLog.i("NatTeslaCards", "controls not moved: " + e);
        }
    }

    private static final String HITS = "nat_mirror_hits";
    /** NAT's own overlays in the content frame; the split screen must not count them as Maps views. */
    /** How far NAT moved this view (or one of its ancestors) sideways; 0 if NAT did not move it. */
    static int movedBy(View v) {
        float dx = 0;
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null)
            if (MIRRORED.containsKey(x)) dx += x.getTranslationX();
        return Math.round(dx);
    }

    static boolean mine(View v) { Object t = v.getTag(); return TAG.equals(t) || HITS.equals(t) || RAIL.equals(t) || NatLuxury.ARRIVAL.equals(t); }

    static void openUri(Activity a, String uri) { open(a, uri); }
    /**
     * V5.5.9 (Claude): a moved button is drawn on the left but Android still only sends it touches inside its old
     * place, so it could not be pressed. An invisible tap area sits on each moved button and passes the tap on.
     */
    private static void hitTargets(Activity a, ViewGroup content, java.util.List<View> moving) {
        FrameLayout hits = content.findViewWithTag(HITS);
        if (hits == null) {
            hits = new FrameLayout(a);
            hits.setTag(HITS);
            hits.setTranslationZ(10000f);   // above Maps for drawing and touch, without reordering the frame
            content.addView(hits, new FrameLayout.LayoutParams(-1, -1));
        }
        java.util.List<View> buttons = new java.util.ArrayList<>();
        for (View v : moving) clickablesIn(v, buttons, 0);
        int[] at = new int[2]; content.getLocationOnScreen(at);
        while (hits.getChildCount() > buttons.size()) hits.removeViewAt(hits.getChildCount() - 1);
        for (int i = 0; i < buttons.size(); i++) {
            final View target = buttons.get(i);
            View hit = i < hits.getChildCount() ? hits.getChildAt(i) : null;
            if (hit == null) {
                hit = new View(a);
                hit.setClickable(true);
                hits.addView(hit, new FrameLayout.LayoutParams(0, 0));
            }
            hit.setContentDescription(target.getContentDescription());
            hit.setOnClickListener(x -> target.performClick());
            hit.setOnLongClickListener(x -> target.performLongClick());
            int[] p = new int[2]; target.getLocationOnScreen(p);   // includes the translation
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) hit.getLayoutParams();
            if (lp.width != target.getWidth() || lp.height != target.getHeight()) {
                lp.width = target.getWidth(); lp.height = target.getHeight();
                hit.setLayoutParams(lp);
            }
            hit.setX(p[0] - at[0]);   // position without a new layout pass
            hit.setY(p[1] - at[1]);
            int vis = target.isShown() ? View.VISIBLE : View.GONE;
            if (hit.getVisibility() != vis) hit.setVisibility(vis);
        }
    }

    /** V5.6.0 (Claude): the 🔍 button goes top-left, moved down past any Maps button that would sit under it. */
    private static void placeSearch(Activity a, ViewGroup content, java.util.List<View> moving) {
        View found = content.findViewWithTag(TAG);
        if (!(found instanceof Layer)) return;
        View search = ((Layer) found).search;
        int size = dp(a, 64), x = dp(a, 16), y = dp(a, 70), gap = dp(a, 8);
        int[] at = new int[2]; content.getLocationOnScreen(at);
        java.util.List<android.graphics.Rect> taken = new java.util.ArrayList<>();
        for (View v : moving) {
            if (!v.isShown()) continue;
            int[] p = new int[2]; v.getLocationOnScreen(p);
            taken.add(new android.graphics.Rect(p[0] - at[0], p[1] - at[1], p[0] - at[0] + v.getWidth(), p[1] - at[1] + v.getHeight()));
        }
        taken.sort((r1, r2) -> Integer.compare(r1.top, r2.top));
        for (android.graphics.Rect r : taken) {
            if (android.graphics.Rect.intersects(r, new android.graphics.Rect(x, y, x + size, y + size))) y = r.bottom + gap;
        }
        if (y + size > content.getHeight() - dp(a, 100)) {   // no room in the column: sit beside it instead
            int right = x;
            for (android.graphics.Rect r : taken) right = Math.max(right, r.right);
            x = right + gap; y = dp(a, 70);
        }
        FrameLayout.LayoutParams q = (FrameLayout.LayoutParams) search.getLayoutParams();
        if (q.leftMargin != x || q.topMargin != y || q.rightMargin != 0) { q.setMargins(x, y, 0, 0); search.setLayoutParams(q); }
    }

    private static void clickablesIn(View v, java.util.List<View> out, int depth) {
        if (depth > 12 || v.getVisibility() != View.VISIBLE) return;
        if (v.isClickable()) { out.add(v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) clickablesIn(g.getChildAt(i), out, depth + 1);
        }
    }

    private static void controls(View view, java.util.List<View> out, int depth, int max) {
        if (depth > 30 || view.getVisibility() != View.VISIBLE) return;
        if (view instanceof Layer || "nat_v201_overlay".equals(view.getTag()) || HITS.equals(view.getTag())) return;
        if (view.isClickable() && view.getWidth() > 0 && view.getWidth() <= max && view.getHeight() <= max) {
            // V5.5.7 (Claude): the clickable part can be the icon inside a round frame. Moving only the icon pushed it
            // outside its frame (clipped away), leaving a black circle. Move the whole button: climb to the largest
            // ancestor that is still button-sized.
            View button = view;
            while (button.getParent() instanceof ViewGroup) {
                ViewGroup up = (ViewGroup) button.getParent();
                if (up.getId() == android.R.id.content || up.getWidth() > max) break;
                button = up;
            }
            if (button != view && view.getTranslationX() != 0f && MIRRORED.containsKey(view)) { view.setTranslationX(0f); MIRRORED.remove(view); }
            if (!out.contains(button)) out.add(button);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            // V5.5.9 (Claude): never reach into a panel/card (stop editor, route details, place sheet) — a drawn
            // background narrower than the screen. Its ✕ / buttons were being moved away and could not be pressed.
            View screen = view.getRootView();
            android.graphics.drawable.Drawable bg = view.getBackground();
            if (bg != null && view.getWidth() > max && view.getHeight() > max && screen != null
                    && view.getWidth() < screen.getWidth() * 0.6f) return;
            for (int i = 0; i < g.getChildCount(); i++) controls(g.getChildAt(i), out, depth + 1, max);
        }
    }

    /** Opens a small search box; the text goes to this Maps app as a geo: search, never to another app. */
    private static void open(Activity a, String uri) {
        if (uri.startsWith("google.navigation:q=")) {
            String q = android.net.Uri.decode(uri.substring("google.navigation:q=".length()).split("&")[0]);
            if (!q.matches("^-?[0-9.]+,\\s*-?[0-9.]+$")) { lastDestName = q; lastDestAt = android.os.SystemClock.elapsedRealtime(); }
        }
        if (uri.startsWith("google.navigation:") && !uri.contains("avoid=")) {
            android.content.SharedPreferences p = a.getSharedPreferences("nat_tesla_cards", 0);
            String av = (p.getBoolean("avoid_tolls", false) ? "t" : "") + (p.getBoolean("avoid_highways", false) ? "h" : "")
                    + (p.getBoolean("avoid_ferries", false) ? "f" : "");
            if (av.length() > 0) uri += "&avoid=" + av;
        }
        try {
            a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri))
                    .setPackage(a.getPackageName()));
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(a, "Maps เปิดการค้นหาไม่ได้", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static java.lang.ref.WeakReference<View> LAST_PANEL;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    /**
     * V5.5.9 (Claude): a real "replace". Maps adds any new destination as a stop while a route runs, so first press
     * Maps' own end-trip button, wait until the old route is gone, then open the new one. If the old route does not
     * end, nothing is sent (better than piling up stops).
     */
    static void replaceRoute(Activity a, Runnable openNew) { replaceRoute(a, openNew, 0); }

    private static void replaceRoute(Activity a, Runnable openNew0, int attempt) {
        final Runnable openNew = () -> { openNew0.run(); watchNewTrip(a, openNew0, attempt); };
        if (NatNativeGuidance.verifiedIdle() && !NatNativeGuidance.hasRouteIdentity()) { openNew.run(); return; }
        // V5.9.21: Maps' place card / search sheet covers its turn banner; close it first so "banner gone" means the trip ended
        View r0 = a.getWindow().peekDecorView();
        if (addStopVisible(r0)) {
            ReportLog.i("NatTeslaCards", "replace: closing Maps' place sheet first");
            try { a.onBackPressed(); } catch (RuntimeException ignored) { }
            MAIN.postDelayed(() -> { if (!a.isFinishing() && !a.isDestroyed()) endThenOpen(a, openNew); }, 700);
            return;
        }
        endThenOpen(a, openNew);
    }

    /** After opening the new trip: if Maps shows its "next stops / confirm" sheet it made a stop instead; cancel and redo once. */
    private static void watchNewTrip(Activity a, Runnable openNew, int attempt) {
        final long t0 = android.os.SystemClock.elapsedRealtime();
        final boolean[] pillTapped = {false};
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (stopsEditor(a.getWindow().peekDecorView())) {
                    ReportLog.i("NatTeslaCards", "newTrip: Maps offered a stop instead (attempt " + attempt + "), cancelling");
                    try { a.onBackPressed(); } catch (RuntimeException ignored) { }
                    if (attempt < 1) {
                        android.widget.Toast.makeText(a, "Maps จะเพิ่มเป็นจุดแวะ · ยกเลิกแล้ว กำลังจบทริปเดิมแล้วเริ่มใหม่อีกครั้ง…", android.widget.Toast.LENGTH_LONG).show();
                        MAIN.postDelayed(() -> replaceRoute(a, openNew, attempt + 1), 900);
                    } else {
                        android.widget.Toast.makeText(a, "เริ่มทริปใหม่ไม่สำเร็จ · กด สิ้นสุด แล้วค้นหาอีกครั้ง (ไม่ได้เพิ่มจุดแวะ)", android.widget.Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                // V5.9.25: with a trip still known to Maps, the new destination arrives as a preview with Maps' own pill
                // "เริ่มเส้นทางใหม่" waiting for a tap. If nobody taps it the OLD trip simply keeps running.
                View root = a.getWindow().peekDecorView();
                View pill = root == null ? null : findStartPill(root, 0);
                if (pill != null && !pillTapped[0]) {
                    pillTapped[0] = true;
                    ReportLog.i("NatTeslaCards", "newTrip: tapping Maps' start pill");
                    android.widget.Toast.makeText(a, "ยืนยันเริ่มเส้นทางใหม่", android.widget.Toast.LENGTH_SHORT).show();
                    View t = pill;
                    while (t != null && !t.isClickable() && t.getParent() instanceof View) t = (View) t.getParent();
                    if (t != null) t.performClick();
                }
                if (android.os.SystemClock.elapsedRealtime() - t0 < 20000L) MAIN.postDelayed(this, 500);
            }
        }, 600);
    }

    /** Maps' own confirm button after a destination is opened while a trip runs. */
    private static View findStartPill(View v, int depth) {
        if (v == null || depth > 40 || !v.isShown() || v instanceof Layer) return null;
        if (v instanceof TextView) {
            String t = ((TextView) v).getText().toString().trim().toLowerCase(Locale.ROOT);
            if (t.equals("เริ่มเส้นทางใหม่") || t.equals("เริ่มนำทาง") || t.equals("start new route") || t.equals("start")) return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View f = findStartPill(g.getChildAt(i), depth + 1); if (f != null) return f; }
        }
        return null;
    }

    private static void endThenOpen(Activity a, Runnable openNew) {
        final boolean pressed = pressEndTrip(a);
        ReportLog.i("NatTeslaCards", "replace: end-trip pressed=" + pressed);
        // V5.9.23: never ask the driver to end the trip by hand. If Maps' end button is hidden (a place card or search
        // sheet is on top of it) the sheets are backed out of and the button is looked for again, a few times.
        android.widget.Toast.makeText(a, "กำลังจบเส้นทางเดิม แล้วจะเริ่มเส้นทางใหม่…", android.widget.Toast.LENGTH_SHORT).show();
        if (!pressed) dumpEndCandidates(a);
        final long start = android.os.SystemClock.elapsedRealtime();
        final int[] presses = {pressed ? 1 : 0};
        final int[] backs = {0};
        final long limit = 30000;
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                View root = a.getWindow().peekDecorView();
                long el = android.os.SystemClock.elapsedRealtime() - start;
                boolean bannerGone = root == null || findNative(root, "TurnCardContainerLayout", 0) == null;
                boolean idle = (NatNativeGuidance.verifiedIdle() && !NatNativeGuidance.hasRouteIdentity())
                        || (bannerGone && el > 2500 && !addStopVisible(root) && !stopsEditor(root));
                if (idle) {
                    ReportLog.i("NatTeslaCards", "replace: old trip gone after " + el + " ms, opening the new one");
                    android.widget.Toast.makeText(a, "เริ่มเส้นทางใหม่", android.widget.Toast.LENGTH_SHORT).show();
                    MAIN.postDelayed(openNew, 600);
                    return;
                }
                // V5.9.25: NO back presses here: a back on Maps' root screen closes Maps (seen on the car in V5.9.23).
                // Keep looking for Maps' end button and press it as soon as it is on screen.
                if (presses[0] == 0 && el >= 700) {
                    if (pressEndTrip(a)) presses[0]++;
                    else if (el % 3 == 0) dumpEndCandidates(a);
                }
                // a first tap can be swallowed (a menu, a sheet): press again every 2.5 s, at most 4 times
                if (presses[0] > 0 && presses[0] < 4 && el >= 2500L * presses[0]) {
                    presses[0]++;
                    ReportLog.i("NatTeslaCards", "replace: end-trip pressed again=" + pressEndTrip(a));
                }
                if (el < limit) { MAIN.postDelayed(this, 500); return; }
                ReportLog.i("NatTeslaCards", "replace: gave up after " + el + " ms");
                dumpEndCandidates(a);
                android.widget.Toast.makeText(a, "จบเส้นทางเดิมไม่สำเร็จ · ลองกดค้นหาอีกครั้ง (ไม่ได้เพิ่มจุดแวะ)",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        }, 800);
    }

    /** For the problem report: the short clickable labels on screen, so a missed end button can be named next time. */
    private static void dumpEndCandidates(Activity a) {
        try {
            View root = a.getWindow().peekDecorView();
            java.util.List<String> labels = new java.util.ArrayList<>();
            collectLabels(root, labels, 0);
            ReportLog.i("NatTeslaCards", "end button not found; short labels on screen: " + labels);
        } catch (RuntimeException ignored) { }
    }

    private static void collectLabels(View v, java.util.List<String> out, int depth) {
        if (v == null || depth > 40 || out.size() > 60 || !v.isShown() || v instanceof Layer) return;
        CharSequence t = v instanceof TextView ? ((TextView) v).getText() : null;
        CharSequence d = v.getContentDescription();
        for (CharSequence c : new CharSequence[]{t, d}) {
            if (c != null && c.length() > 0 && c.length() <= 24) { out.add(c.toString()); break; }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectLabels(g.getChildAt(i), out, depth + 1);
        }
    }

    /** Taps the text with an end word (จบ / end / exit / ออก) inside Maps' trip card: the match NAT's own "สิ้นสุด" uses. */
    private static boolean tapEndWord(View panel) {
        java.util.List<TextView> all = new java.util.ArrayList<>();
        texts(panel, all, 0);
        for (TextView t : all) {
            CharSequence label = t.getText();
            if (label == null || label.length() == 0 || label.length() > 24 || !isEndWord(label.toString())) continue;
            View target = t;
            for (int i = 0; i < 3 && !target.isClickable() && target.getParent() instanceof View; i++) target = (View) target.getParent();
            if (target.isClickable()) { target.performClick(); return true; }
        }
        return false;
    }

    /** Presses Maps' own end-trip / exit-navigation button, wherever it is on screen. */
    private static boolean pressEndTrip(Activity a) {
        View panel = LAST_PANEL == null ? null : LAST_PANEL.get();
        // V5.9.15 (Claude): first the same search NAT's own "สิ้นสุด" button uses (it is known to reach Maps' button); the
        // stricter label list below only ran before, and a Maps label outside that list meant "start trip" did nothing.
        if (panel != null && tapEndWord(panel)) return true;
        View hit = panel == null ? null : endButton(panel, 0);
        View root = a.getWindow().peekDecorView();
        if (hit == null && root != null) hit = endButton(root, 0);
        if (hit == null) return false;
        hit.performClick();
        return true;
    }

    private static View endButton(View v, int depth) {
        if (depth > 40 || !v.isShown() || NatMinimalEv.owned(v)) return null;
        CharSequence label = v instanceof TextView ? ((TextView) v).getText() : null;
        CharSequence desc = v.getContentDescription();
        for (CharSequence c : new CharSequence[]{desc, label}) {
            if (c == null) continue;
            String t = c.toString().trim().toLowerCase(Locale.ROOT);
            if (t.length() == 0 || t.length() > 30) continue;
            if (t.contains("จบการเดินทาง") || t.contains("ออกจากการนำทาง") || t.contains("สิ้นสุดการนำทาง")
                    || t.equals("จบ") || t.equals("สิ้นสุด") || t.contains("end trip") || t.contains("exit navigation") || t.equals("exit") || t.equals("end")) {
                View target = v;
                for (int i = 0; i < 4 && !target.isClickable() && target.getParent() instanceof View; i++) target = (View) target.getParent();
                if (target.isClickable()) return target;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View f = endButton(g.getChildAt(i), depth + 1); if (f != null) return f; }
        }
        return null;
    }

    static void askSearch(Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        android.widget.EditText box = new android.widget.EditText(a);
        box.setHint("ค้นหาสถานที่ / ที่อยู่");
        box.setSingleLine(true);
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        android.app.AlertDialog d = NatCockpitStyle.dialog(a).setTitle("ค้นหา").setView(box)
                .setNegativeButton("ยกเลิก", null).setPositiveButton("ค้นหา", null).create();
        Runnable go = () -> {
            String q = box.getText().toString().trim();
            if (q.isEmpty()) return;
            d.dismiss();
            // V5.5.9 (Claude): while a route is running, ask first. Default (big button) = replace the destination;
            // the other choice opens Maps' search where its own "add stop" button adds it to the current route.
            boolean guiding = NatNativeGuidance.hasRouteIdentity() || !NatNativeGuidance.verifiedIdle();
            if (!guiding) { open(a, "geo:0,0?q=" + android.net.Uri.encode(q)); return; }
            startFresh(a, q, "google.navigation:q=" + android.net.Uri.encode(q), new Stop(q, Double.NaN, Double.NaN)); // V5.9.21
        };
        box.setOnEditorActionListener((v, id, ev) -> { go.run(); return true; });
        d.show();
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> go.run());
        box.requestFocus();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    // ---- V5.6.1 (Claude): Maps' own search / voice "add stop" asks first -------------------------------------
    private static final java.util.WeakHashMap<View, Boolean> GUARDED = new java.util.WeakHashMap<>();
    private static long lastAsk;

    private static boolean addStopLabel(CharSequence c) {
        if (c == null) return false;
        String t = c.toString().trim().toLowerCase(Locale.ROOT);
        if (t.length() == 0 || t.length() > 30) return false;
        return t.contains("เพิ่มจุดแวะ") || t.contains("เพิ่มเป็นจุดแวะ") || t.contains("add stop") || t.contains("add a stop");
    }

    private static void findAddStop(View v, java.util.List<View> out, int depth) {
        if (depth > 40 || !v.isShown() || NatMinimalEv.owned(v) || v instanceof Layer) return;
        CharSequence label = v instanceof TextView ? ((TextView) v).getText() : null;
        if (addStopLabel(label) || addStopLabel(v.getContentDescription())) {
            View target = v;
            for (int i = 0; i < 4 && !target.isClickable() && target.getParent() instanceof View; i++) target = (View) target.getParent();
            if (target.isClickable() && !out.contains(target)) out.add(target);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) findAddStop(g.getChildAt(i), out, depth + 1);
        }
    }

    /** The place name shown on the same card as the add-stop button (the biggest text that is not a button). */
    private static String placeName(View button) {
        View card = button;
        for (int i = 0; i < 9 && card.getParent() instanceof View; i++) card = (View) card.getParent();
        TextView[] best = new TextView[1];
        bestTitle(card, button, best, 0);
        return best[0] == null ? null : best[0].getText().toString().trim();
    }

    private static void bestTitle(View v, View button, TextView[] best, int depth) {
        if (depth > 25 || !v.isShown() || v == button) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            CharSequence c = t.getText();
            if (c != null && c.length() >= 2 && c.length() <= 80 && !t.isClickable() && !addStopLabel(c)
                    && !c.toString().matches(".*[0-9]+\\s*(%|:|กม|km|mi|นาที|min|ชม).*")
                    && (best[0] == null || t.getTextSize() > best[0].getTextSize())) best[0] = t;
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) bestTitle(g.getChildAt(i), button, best, depth + 1);
        }
    }

    /** Called on every layout pass: wraps Maps' own "add stop" buttons (search result / voice result cards). */
    static void guardAddStop(Activity a) {
        try {
            View root = a.getWindow().peekDecorView();
            if (root == null) return;
            java.util.List<View> found = new java.util.ArrayList<>();
            findAddStop(root, found, 0);
            placeButtons(a, found.isEmpty() ? null : found.get(0));
            for (View b : found) {
                if (GUARDED.containsKey(b)) continue;
                GUARDED.put(b, Boolean.TRUE);
                b.setOnTouchListener((view, e) -> {
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - lastAsk > 800) { lastAsk = now; askAddOrReplace(a, view); }
                    }
                    return true; // Maps' own add-stop runs only through the dialog
                });
            }
        } catch (RuntimeException e) {
            ReportLog.w("NatTeslaCards", "guardAddStop", e);
        }
    }

    /** V5.9.21: any place picked anywhere starts a NEW trip (old trip and all its stops are ended). Never adds a stop. */
    // ---- V5.9.22: on Maps' place card, NAT draws two real buttons over Maps' "add stop" pill (owner's mock-up):
    //      green "เริ่มการเดินทาง" (new trip, ends the old one with all its stops) and cyan "เพิ่มจุดแวะ" (Maps' own add stop).
    private static final String PLACE_BTNS = "nat_place_buttons";
    private static java.lang.ref.WeakReference<View> placeTarget;
    private static final java.util.WeakHashMap<View, Boolean> PILLS = new java.util.WeakHashMap<>();

    /** Keeps Maps' own add-stop pill at alpha 0 on every frame, so only NAT's two buttons are seen. */
    private static void hidePill(View pill) {
        if (pill.getAlpha() != 0f) pill.setAlpha(0f);
        if (PILLS.containsKey(pill)) return;
        PILLS.put(pill, Boolean.TRUE);
        final java.lang.ref.WeakReference<View> ref = new java.lang.ref.WeakReference<>(pill);
        pill.getViewTreeObserver().addOnPreDrawListener(() -> {
            View v = ref.get();
            if (v != null && PILLS.containsKey(v) && v.getAlpha() != 0f) v.setAlpha(0f);
            return true;
        });
    }

    /** V5.9.23: a place picked in NAT's own lists starts a NEW trip at once (old trip and its stops are ended); no question asked. */
    static void startNew(Activity a, String query, String label) {
        startFresh(a, label, "google.navigation:q=" + android.net.Uri.encode(query), new Stop(label, Double.NaN, Double.NaN));
    }

    private static void placeButtons(Activity a, View mapsAdd) {
        View dv = a.getWindow().peekDecorView();
        if (!(dv instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) dv;
        View old = decor.findViewWithTag(PLACE_BTNS);
        if (mapsAdd == null || !mapsAdd.isShown() || mapsAdd.getWidth() < dp(a, 120) || mapsAdd.getHeight() < dp(a, 30)) {
            if (old != null && old.getVisibility() != View.GONE) old.setVisibility(View.GONE);
            View was = placeTarget == null ? null : placeTarget.get();
            if (was != null) { PILLS.remove(was); was.setAlpha(1f); }
            placeTarget = null;
            return;
        }
        placeTarget = new java.lang.ref.WeakReference<>(mapsAdd);
        hidePill(mapsAdd);   // V5.9.23: Maps' own pill stays under NAT's two buttons (still clickable by code), never seen
        LinearLayout row;
        if (old instanceof LinearLayout) row = (LinearLayout) old;
        else {
            row = new LinearLayout(a);
            row.setTag(PLACE_BTNS);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClickable(true);
            row.setElevation(dp(a, 12));
            for (int k = 0; k < 2; k++) {
                TextView b = new TextView(a);
                b.setText(k == 0 ? "\u25B6  เริ่มการเดินทาง" : "\uFF0B  เพิ่มจุดแวะ");
                b.setTextSize(17);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setGravity(Gravity.CENTER);
                b.setSingleLine(true);
                b.setTextColor(k == 0 ? 0xffffffff : 0xff06272b);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(k == 0 ? 0xff1fae3c : 0xff7fd6df);
                bg.setCornerRadius(dp(a, 40));
                b.setBackground(bg);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, k == 0 ? 1.15f : 1f);
                if (k == 1) lp.leftMargin = dp(a, 8);
                row.addView(b, lp);
                final boolean start = k == 0;
                b.setOnClickListener(v -> {
                    View target = placeTarget == null ? null : placeTarget.get();
                    v.getRootView().findViewWithTag(PLACE_BTNS).setVisibility(View.GONE);
                    if (target == null) return;
                    if (start) askAddOrReplace(a, target);
                    else { ReportLog.i("NatTeslaCards", "placeButtons: add stop chosen"); target.performClick(); }
                });
            }
            decor.addView(row, new FrameLayout.LayoutParams(1, 1));
        }
        syncRow(decor, row, mapsAdd);
        // V5.9.28: the place card changes height while the route loads; following it only on the 0.5 s poll made the
        // buttons jump. Follow Maps' pill on every frame instead.
        if (!ROW_SYNC.containsKey(decor)) {
            ROW_SYNC.put(decor, Boolean.TRUE);
            final java.lang.ref.WeakReference<ViewGroup> dref = new java.lang.ref.WeakReference<>(decor);
            decor.getViewTreeObserver().addOnPreDrawListener(() -> {
                ViewGroup dc = dref.get();
                if (dc == null) return true;
                View r = dc.findViewWithTag(PLACE_BTNS);
                View t = placeTarget == null ? null : placeTarget.get();
                if (r == null || r.getVisibility() != View.VISIBLE) return true;
                if (t == null || !t.isShown()) { r.setVisibility(View.GONE); return true; }
                syncRow(dc, r, t);
                return true;
            });
        }
    }

    private static final java.util.WeakHashMap<View, Boolean> ROW_SYNC = new java.util.WeakHashMap<>();

    private static void syncRow(ViewGroup decor, View row, View mapsAdd) {
        int[] p = new int[2], d = new int[2];
        mapsAdd.getLocationInWindow(p);
        decor.getLocationInWindow(d);
        ViewGroup.LayoutParams lp = row.getLayoutParams();
        if (lp.width != mapsAdd.getWidth() || lp.height != mapsAdd.getHeight()) {
            lp.width = mapsAdd.getWidth(); lp.height = mapsAdd.getHeight(); row.setLayoutParams(lp);
        }
        float x = p[0] - d[0], y = p[1] - d[1];
        if (row.getX() != x) row.setX(x);
        if (row.getY() != y) row.setY(y);
        if (row.getVisibility() != View.VISIBLE) row.setVisibility(View.VISIBLE);
    }

    private static void askAddOrReplace(Activity a, View addButton) {
        if (a.isFinishing() || a.isDestroyed()) return;
        final String name = placeName(addButton);
        if (name == null || name.isEmpty()) {
            ReportLog.i("NatTeslaCards", "newTrip: no place name on Maps' card, nothing done");
            android.widget.Toast.makeText(a, "อ่านชื่อสถานที่ไม่ได้ · ค้นหาจากช่องค้นหาของ NAT แทน (จะไม่เพิ่มเป็นจุดแวะ)", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        ReportLog.i("NatTeslaCards", "newTrip from Maps card: " + name);
        startFresh(a, name, "google.navigation:q=" + android.net.Uri.encode(name), new Stop(name, Double.NaN, Double.NaN));
    }

    private static void startFresh(Activity a, String label, String uri, Stop stop) {
        replaceRoute(a, () -> {
            saveTrip(a, java.util.Collections.singletonList(stop));
            open(a, uri);
            lastDestName = label;
            lastDestAt = android.os.SystemClock.elapsedRealtime();
        });
    }

    private static boolean addStopVisible(View root) {
        if (root == null) return false;
        java.util.List<View> found = new java.util.ArrayList<>();
        findAddStop(root, found, 0);
        return !found.isEmpty();
    }

    /** Maps' "next stops / confirm" sheet: shown when Maps turned a new destination into a stop instead of a new trip. */
    private static boolean stopsEditor(View root) {
        if (root == null) return false;
        java.util.List<TextView> all = new java.util.ArrayList<>();
        texts(root, all, 0);
        boolean title = false, confirm = false;
        for (TextView t : all) {
            if (!t.isShown() || t.getText() == null) continue;
            String x = t.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (x.equals("จุดแวะถัดไป") || x.equals("next stops") || x.equals("จุดแวะ") || x.equals("stops")) title = true;
            if (x.equals("ยืนยัน") || x.equals("confirm")) confirm = true;
        }
        return title && confirm;
    }

    // ---- V5.6.3 (Claude): Maps' own trip buttons (end, routes, add stop, overview) under the ETA card --------------
    private static boolean actionsFolded(Context c) {
        return !c.getSharedPreferences("nat_tesla_cards", 0).getBoolean("menu_open", false);
    }

    private static void iconButtons(View v, java.util.List<View> out, int depth, int max) {
        if (depth > 20 || !v.isShown()) return;
        if (v.isClickable() && v.getWidth() > 0 && v.getWidth() <= max && v.getHeight() <= max
                && largestImage(v, null, 0) != null) { out.add(v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) iconButtons(g.getChildAt(i), out, depth + 1, max);
        }
    }

    private static void bindActions(Activity a, Layer l, View panel, boolean dark) {
        boolean folded = actionsFolded(a);
        int ink = dark ? 0xffedf4fa : 0xff16222d, sub = dark ? 0xffa9b8c5 : 0xff5a6b78;
        l.moreLabel.setTextColor(folded ? sub : (dark ? NatLuxury.GOLD : NatLuxury.GOLD_DAY));
        l.actions.setVisibility(folded ? View.GONE : View.VISIBLE);
        if (folded) return;
        java.util.List<View> native_ = new java.util.ArrayList<>();
        if (panel != null) iconButtons(panel, native_, 0, dp(a, 110));
        java.util.Collections.sort(native_, (x, y) -> {
            int[] px = new int[2], py = new int[2]; x.getLocationOnScreen(px); y.getLocationOnScreen(py);
            return Integer.compare(px[0], py[0]);
        });
        // V5.9.14 (Claude): the four menu rows no longer use Maps' own buttons, so their count and identity must not rebuild
        // the menu. Maps recreates those buttons whenever its search opens, which made this menu (and the card) flicker.
        String key = dark + ":" + NatLuxury.column(a) + NatLuxury.locked(a) + arrivalTarget(a);
        if (key.equals(l.actions.getTag())) return;
        l.actions.setTag(key);
        l.actions.removeAllViews();
        // V5.9.3: exactly the four Tesla rows (Add Stop, Edit Trip, Set Arrival Energy, Settings)
        l.eta.bringToFront();
        menuRow(a, l.actions, "\uFF0B   เพิ่มจุดแวะ", ink, sub, v -> askStop(a));
        menuRow(a, l.actions, "\u270E   แก้ไขทริปเดินทาง", ink, sub, v -> editTrip(a));
        menuRow(a, l.actions, "\u25AD   ตั้งแบตเมื่อถึง" + (arrivalTarget(a) > 0 ? " · " + arrivalTarget(a) + "%" : ""), ink, sub,
                v -> arrivalDialog(a, () -> { l.actions.setTag(null); bindActions(a, l, panel, dark); }));
        menuRow(a, l.actions, "\u26A1   แผนชาร์จ", ink, sub, v -> chargePlan(a));
        menuRow(a, l.actions, "\u2699   ตั้งค่า", ink, sub, v -> settingsPanel(a, () -> { l.actions.setTag(null); }));
        if (native_.isEmpty() || true) return; // V5.9.3: Maps' own icon row is not part of the Tesla menu
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(a, 56));
        rp.topMargin = dp(a, 6);
        l.actions.addView(row, rp);
        for (View target : native_) {
            ImageView src = largestImage(target, null, 0);
            ImageView b = new ImageView(a);
            android.graphics.drawable.Drawable d = src == null ? null : src.getDrawable();
            if (d != null && d.getConstantState() != null) d = d.getConstantState().newDrawable(a.getResources()).mutate();
            b.setImageDrawable(d);
            b.setColorFilter(ink);
            b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            b.setPadding(dp(a, 12), dp(a, 12), dp(a, 12), dp(a, 12));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(a, 26));
            bg.setColor(dark ? 0x22ffffff : 0x10000000);
            b.setBackground(bg);
            b.setContentDescription(target.getContentDescription());
            b.setOnClickListener(v -> { if (target.isAttachedToWindow()) target.performClick(); });
            b.setOnLongClickListener(v -> target.isAttachedToWindow() && target.performLongClick());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
            row.addView(b, lp);
        }
    }

    private static void menuRow(Activity a, LinearLayout box, String label, int ink, int sub, View.OnClickListener go) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(a, 52));
        r.setClickable(true);
        r.setOnClickListener(go);
        TextView t = text(a, 16, false);
        t.setText(label);
        t.setTextColor(ink);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView ch = text(a, 20, false);
        ch.setText("\u203A");
        ch.setTextColor(sub);
        r.addView(ch);
        r.setPadding(dp(a, 4), 0, dp(a, 4), 0);
        box.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Maps' own gear (route options: avoid highways / tolls), wherever NAT moved it. */
    private static void pressSettings(Activity a) {
        for (View v : MIRRORED.keySet()) {
            if (v == null) continue;
            java.util.List<View> inside = new java.util.ArrayList<>();
            clickablesIn(v, inside, 0);
            for (View b : inside) {
                CharSequence d = b.getContentDescription();
                String t = d == null ? "" : d.toString().toLowerCase(Locale.ROOT);
                if (t.contains("ตั้งค่า") || t.contains("setting") || t.contains("ตัวเลือก") || t.contains("option")) { b.performClick(); return; }
            }
        }
        android.widget.Toast.makeText(a, "ใช้ปุ่มเฟือง ⚙ ที่แถบซ้าย", android.widget.Toast.LENGTH_SHORT).show();
    }

    /** One step "add stop": type a place, it goes straight onto the current route. */
    static void askStop(Activity a) { searchPanel(a, true, st -> addStopToTrip(a, st)); }

    // ---- V5.7.0 (Claude): Tesla-style icon rail on the left --------------------------------------------------
    private static final String RAIL = "nat_tesla_rail";
    private static final java.util.WeakHashMap<View, Boolean> RAIL_HIDDEN = new java.util.WeakHashMap<>();

    private static void hideUnderRail(View v) {
        if (RAIL_HIDDEN.containsKey(v)) { if (v.getAlpha() != 0f) v.setAlpha(0f); return; }
        RAIL_HIDDEN.put(v, Boolean.TRUE);
        v.setAlpha(0f);
        v.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (RAIL_HIDDEN.containsKey(v) && v.getAlpha() != 0f) v.setAlpha(0f);
                return true;
            }
        });
    }

    private static void rail(Activity a, ViewGroup content, java.util.List<View> moving) {
        java.util.List<View> buttons = new java.util.ArrayList<>();
        for (View v : moving) clickablesIn(v, buttons, 0);
        java.util.List<View> shown = new java.util.ArrayList<>();
        for (View b : buttons) if (b.isShown() && largestImage(b, null, 0) != null) shown.add(b);
        shown.sort((x, y) -> {
            int[] px = new int[2], py = new int[2]; x.getLocationOnScreen(px); y.getLocationOnScreen(py);
            return Integer.compare(px[1], py[1]);
        });
        LinearLayout rail = content.findViewWithTag(RAIL);
        if (shown.isEmpty()) {
            if (rail != null) rail.setVisibility(View.GONE);
            View hits = content.findViewWithTag(HITS);
            if (hits != null) hits.setVisibility(View.VISIBLE);
            for (View m : moving) { RAIL_HIDDEN.remove(m); m.setAlpha(1f); }
            return;
        }
        boolean dark = ColorScheme.nightColors(a);
        if (rail == null) {
            rail = new NatLuxury.DragCard(a, "rail");
            rail.setTag(RAIL);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.setTranslationZ(10001f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(a, 58), -2, Gravity.CENTER_VERTICAL | Gravity.START);
            lp.setMargins(dp(a, 14), 0, 0, 0);
            content.addView(rail, lp);
        }
        rail.setVisibility(View.VISIBLE);
        {
            FrameLayout.LayoutParams rlp = (FrameLayout.LayoutParams) rail.getLayoutParams();
            int want = mapLeft(content) + dp(a, 14);   // V5.9.11: back on the LEFT of the map (it sat under the BYD panel on the right)
            if (rlp.leftMargin != want) { rlp.leftMargin = want; rail.setLayoutParams(rlp); }
        }
        if (rail instanceof NatLuxury.DragCard) { int[] cAt = new int[2]; content.getLocationOnScreen(cAt); ((NatLuxury.DragCard) rail).place(modeNow, Math.max(0, NatSplitScreen.headerBottom(a) - cAt[1]), 0, -1); }
        View hits = content.findViewWithTag(HITS);
        if (hits != null && hits.getVisibility() != View.GONE) hits.setVisibility(View.GONE);   // the rail takes the taps
        for (View old : new java.util.ArrayList<>(RAIL_HIDDEN.keySet()))
            if (old != null && !moving.contains(old)) { RAIL_HIDDEN.remove(old); old.setAlpha(1f); }
        for (View m : moving) hideUnderRail(m);
        StringBuilder key = new StringBuilder().append(dark);
        java.util.List<android.graphics.drawable.Drawable> icons = new java.util.ArrayList<>();
        for (View b : shown) {
            ImageView src = largestImage(b, null, 0);
            android.graphics.drawable.Drawable d = src.getDrawable();
            icons.add(d);
            Object picture = d.getConstantState() != null ? d.getConstantState() : d;
            key.append(':').append(System.identityHashCode(b)).append('/').append(System.identityHashCode(picture))
               .append('/').append(d.getLevel());
        }
        if (key.toString().equals(rail.getContentDescription())) return;
        rail.setContentDescription(key.toString());
        rail.removeAllViews();
        int ink = dark ? 0xfff2f3f5 : 0xff171a20;   // V5.9.29: same ink as the cards
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(a, 16));
        bg.setColor(dark ? 0xf2101114 : NatLuxury.DAY_CARD);   // V5.9.29: same colour as the cards
        bg.setStroke(Math.max(1, dp(a, 1)), dark ? 0x333dd6ff : 0x14000000);
        rail.setBackground(bg);
        rail.setElevation(dp(a, 8));
        rail.setPadding(0, dp(a, 6), 0, dp(a, 6));
        for (int i = 0; i < shown.size(); i++) {
            final View target = shown.get(i);
            ImageView b = new ImageView(a);
            android.graphics.drawable.Drawable d = icons.get(i);
            if (d.getConstantState() != null) d = d.getConstantState().newDrawable(a.getResources()).mutate();
            int gk = glyphKind(shown.get(i).getContentDescription());
            if (gk != 0) { b.setImageDrawable(new NatLuxury.RailGlyph(gk, ink)); }
            else { b.setImageDrawable(d); b.setColorFilter(ink); }
            ReportLog.i("NatTeslaCards", "rail button desc=" + shown.get(i).getContentDescription() + " glyph=" + gk);
            b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            b.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
            b.setContentDescription(target.getContentDescription());
            b.setOnClickListener(v -> { if (target.isAttachedToWindow()) target.performClick(); });
            b.setOnLongClickListener(v -> target.isAttachedToWindow() && target.performLongClick());
            rail.addView(b, new LinearLayout.LayoutParams(-1, dp(a, 54)));
        }
        {   // V5.9.31: day / night switch (tap = flip, long press = back to automatic)
            ImageView t = new ImageView(a);
            t.setImageDrawable(new NatLuxury.RailGlyph(dark ? NatLuxury.RailGlyph.MOON : NatLuxury.RailGlyph.SUN, ink));
            t.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            t.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
            t.setContentDescription("สลับกลางวัน/กลางคืน");
            t.setOnClickListener(v -> ColorScheme.toggleDayNight(a, false));
            t.setOnLongClickListener(v -> { ColorScheme.toggleDayNight(a, true); return true; });
            rail.addView(t, new LinearLayout.LayoutParams(-1, dp(a, 54)));
        }
    }

    /** V5.9.31: which of our own line icons replaces a Maps rail button, by its content description (0 = keep Maps' picture). */
    private static int glyphKind(CharSequence desc) {
        if (desc == null) return 0;
        String t = desc.toString().toLowerCase(java.util.Locale.ROOT);
        if (t.contains("layer") || t.contains("เลเยอร์") || t.contains("ประเภทแผนที่") || t.contains("map type")) return NatLuxury.RailGlyph.LAYERS;
        if (t.contains("overview") || t.contains("route") || t.contains("เส้นทาง") || t.contains("ภาพรวม")) return NatLuxury.RailGlyph.ROUTE;
        if (t.contains("location") || t.contains("recenter") || t.contains("ตำแหน่ง") || t.contains("เข็มทิศ") || t.contains("compass")) return NatLuxury.RailGlyph.LOCATE;
        if (t.contains("mute") || t.contains("sound") || t.contains("volume") || t.contains("เสียง")) return NatLuxury.RailGlyph.SOUND;
        if (t.contains("zoom in") || t.contains("ซูมเข้า") || t.contains("ขยาย")) return NatLuxury.RailGlyph.PLUS;
        if (t.contains("zoom out") || t.contains("ซูมออก") || t.contains("ย่อ")) return NatLuxury.RailGlyph.MINUS;
        if (t.contains("save") || t.contains("บันทึก") || t.contains("star")) return NatLuxury.RailGlyph.STAR;
        return 0;
    }

    // ---- V5.7.1 (Claude): round 2 — turn list, search along route, charging stations ------------------------
    private static boolean stepsOpen;
    private static long warnedVersion = Long.MIN_VALUE;

    static int arrivalTarget(Context c) { return c.getSharedPreferences("nat_tesla_cards", 0).getInt("arrive_target", 0); }

    /** V5.9.0: Tesla "Set Arrival Energy" — slider for the battery % wanted on arrival. */

    // ---- V5.9.5: our own trip (A, B, C…) so the Tesla "Edit Trip" panel works; the last stop is the destination ----
    static final class Stop {
        String name; double lat, lon;
        Stop(String n, double la, double lo) { name = n; lat = la; lon = lo; }
        String ref() { return Double.isFinite(lat) && Double.isFinite(lon) ? lat + "," + lon : name; }
    }

    private static java.util.List<Stop> loadTrip(Context c) {
        java.util.List<Stop> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray j = new org.json.JSONArray(c.getSharedPreferences("nat_tesla_cards", 0).getString("trip_stops", "[]"));
            for (int i = 0; i < j.length(); i++) {
                org.json.JSONObject o = j.getJSONObject(i);
                out.add(new Stop(o.optString("n"), o.optDouble("la", Double.NaN), o.optDouble("lo", Double.NaN)));
            }
        } catch (org.json.JSONException ignored) { }
        return out;
    }

    private static void saveTrip(Context c, java.util.List<Stop> list) {
        try {
            org.json.JSONArray j = new org.json.JSONArray();
            for (Stop st : list) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("n", st.name);
                if (Double.isFinite(st.lat) && Double.isFinite(st.lon)) { o.put("la", st.lat); o.put("lo", st.lon); }
                j.put(o);
            }
            c.getSharedPreferences("nat_tesla_cards", 0).edit().putString("trip_stops", j.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    /** The trip as NAT knows it; a trip started inside Maps itself is seeded from the destination on the ETA card. */
    private static java.util.List<Stop> currentTrip(Context c) {
        java.util.List<Stop> list = loadTrip(c);
        String dest = tripPlace == null ? "" : tripPlace.trim();
        if (list.isEmpty() || (!dest.isEmpty() && !list.get(list.size() - 1).name.equals(dest))) {
            list = new java.util.ArrayList<>();
            if (!dest.isEmpty()) list.add(new Stop(dest, Double.NaN, Double.NaN));
        }
        return list;
    }

    /** Restart guidance through every stop, destination last (Maps URL with waypoints). */
    private static void applyTrip(Activity a, java.util.List<Stop> list) {
        if (list.isEmpty()) return;
        saveTrip(a, list);
        Stop dest = list.get(list.size() - 1);
        StringBuilder via = new StringBuilder();
        for (int i = 0; i < list.size() - 1; i++) { if (via.length() > 0) via.append('|'); via.append(list.get(i).ref()); }
        android.content.SharedPreferences p = a.getSharedPreferences("nat_tesla_cards", 0);
        StringBuilder avoid = new StringBuilder();
        if (p.getBoolean("avoid_tolls", false)) avoid.append("tolls");
        if (p.getBoolean("avoid_highways", false)) avoid.append(avoid.length() > 0 ? "," : "").append("highways");
        if (p.getBoolean("avoid_ferries", false)) avoid.append(avoid.length() > 0 ? "," : "").append("ferries");
        String uri = "https://www.google.com/maps/dir/?api=1&destination=" + android.net.Uri.encode(dest.ref())
                + (via.length() > 0 ? "&waypoints=" + android.net.Uri.encode(via.toString()) : "")
                + (avoid.length() > 0 ? "&avoid=" + avoid : "") + "&travelmode=driving&dir_action=navigate";
        replaceRoute(a, () -> open(a, uri));
    }

    private static void addStopToTrip(Activity a, Stop stop) {
        java.util.List<Stop> list = currentTrip(a);
        if (list.isEmpty()) { list.add(stop); }
        else list.add(list.size() - 1, stop);
        applyTrip(a, list);
    }

    /** Tesla "Edit Trip": stops A, B, C… with drag handle and ✕, "+ Add", blue Done / grey Cancel. */
    private static void editTrip(Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        editTrip(a, currentTrip(a), false);
    }

    private static void editTrip(Activity a, java.util.List<Stop> work, boolean changed0) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560, line = dark ? 0x22ffffff : 0x14000000;
        final boolean[] changed = {changed0};
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        final android.app.Dialog[] d = new android.app.Dialog[1];
        final Runnable[] draw = new Runnable[1];
        final int rowH = dp(a, 60);
        draw[0] = () -> {
            rows.removeAllViews();
            for (int i = 0; i < work.size(); i++) {
                final int idx = i;
                Stop st = work.get(i);
                LinearLayout r = new LinearLayout(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setMinimumHeight(rowH);
                TextView grip = text(a, 20, false);
                grip.setText("\u2261"); grip.setTextColor(sub); grip.setGravity(Gravity.CENTER);
                r.addView(grip, new LinearLayout.LayoutParams(dp(a, 40), rowH));
                final float[] y0 = {0};
                grip.setOnTouchListener((v, e) -> {
                    switch (e.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN: y0[0] = e.getRawY(); v.getParent().requestDisallowInterceptTouchEvent(true); return true;
                        case android.view.MotionEvent.ACTION_MOVE: {
                            float dy = e.getRawY() - y0[0];
                            int to = dy > rowH * .6f ? idx + 1 : dy < -rowH * .6f ? idx - 1 : idx;
                            if (to != idx && to >= 0 && to < work.size()) {
                                Stop moved = work.remove(idx); work.add(to, moved);
                                changed[0] = true;
                                draw[0].run();
                            }
                            return true;
                        }
                        default: return true;
                    }
                });
                TextView dot = text(a, 16, false);
                boolean last = i == work.size() - 1;
                dot.setText(last ? "\u25CF" : String.valueOf((char) ('A' + i)));
                dot.setGravity(Gravity.CENTER);
                dot.setTextColor(0xffffffff);
                android.graphics.drawable.GradientDrawable cb = new android.graphics.drawable.GradientDrawable();
                cb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                cb.setColor(last ? 0xffe0382f : 0xff3e6ae1);
                dot.setBackground(cb);
                r.addView(dot, new LinearLayout.LayoutParams(dp(a, 30), dp(a, 30)));
                LinearLayout tx = new LinearLayout(a);
                tx.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = text(a, 15, true);
                t1.setText(st.name); t1.setTextColor(ink); t1.setSingleLine(true);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tx.addView(t1);
                TextView t2 = text(a, 12, false);
                t2.setText(last ? "ปลายทาง" : "จุดแวะ " + (i + 1)); t2.setTextColor(sub);
                tx.addView(t2);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
                tp.leftMargin = dp(a, 10);
                r.addView(tx, tp);
                TextView x = text(a, 18, false);
                x.setText("\u2715"); x.setTextColor(sub); x.setGravity(Gravity.CENTER);
                x.setOnClickListener(v -> {
                    if (work.size() <= 1) { android.widget.Toast.makeText(a, "ต้องมีปลายทางอย่างน้อย 1 แห่ง", android.widget.Toast.LENGTH_SHORT).show(); return; }
                    work.remove(idx); changed[0] = true; draw[0].run();
                });
                r.addView(x, new LinearLayout.LayoutParams(dp(a, 44), rowH));
                View div = new View(a);
                div.setBackgroundColor(line);
                rows.addView(div, new LinearLayout.LayoutParams(-1, 1));
                rows.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
            View div = new View(a);
            div.setBackgroundColor(line);
            rows.addView(div, new LinearLayout.LayoutParams(-1, 1));
            TextView add = text(a, 15, false);
            add.setText("\uFF0B   เพิ่ม");
            add.setTextColor(sub);
            add.setGravity(Gravity.CENTER_VERTICAL);
            add.setMinHeight(rowH);
            add.setPadding(dp(a, 8), 0, 0, 0);
            add.setOnClickListener(v -> {
                d[0].dismiss();
                searchPanel(a, true, ns -> {
                    work.add(Math.max(0, work.size() - 1), ns);
                    editTrip(a, work, true);
                });
            });
            rows.addView(add, new LinearLayout.LayoutParams(-1, -2));
        };
        draw[0].run();
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(rows);
        box.addView(sv, new LinearLayout.LayoutParams(-1, dp(a, 270)));
        LinearLayout btns = new LinearLayout(a);
        TextView done = text(a, 16, true), cancel = text(a, 16, false);
        done.setText("เสร็จสิ้น"); cancel.setText("ยกเลิก");
        for (TextView b : new TextView[]{done, cancel}) { b.setGravity(Gravity.CENTER); b.setMinHeight(dp(a, 48)); }
        android.graphics.drawable.GradientDrawable dbg = new android.graphics.drawable.GradientDrawable();
        dbg.setColor(0xff3e6ae1); dbg.setCornerRadius(dp(a, 8));
        done.setBackground(dbg); done.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
        cbg.setColor(dark ? 0x22ffffff : 0x14000000); cbg.setCornerRadius(dp(a, 8));
        cancel.setBackground(cbg); cancel.setTextColor(sub);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1), p2 = new LinearLayout.LayoutParams(0, -2, 1);
        p2.leftMargin = dp(a, 10);
        btns.addView(done, p1); btns.addView(cancel, p2);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(a, 10);
        box.addView(btns, bp);
        d[0] = teslaPanel(a, "แก้ไขทริปเดินทาง", box, 400, 0);
        done.setOnClickListener(v -> { d[0].dismiss(); if (changed[0]) applyTrip(a, work); });
        cancel.setOnClickListener(v -> d[0].dismiss());
        d[0].show();
    }

    // ---- V5.9.3: Tesla-style floating panels (X at the top-left, title in the middle, opaque card) ----
    private static boolean underSearch;

    private static View findLayerView(View v, int depth) {
        if (v == null || depth > 10) return null;
        if (v instanceof Layer) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View r = findLayerView(g.getChildAt(i), depth + 1); if (r != null) return r; }
        }
        return null;
    }

    private static android.app.Dialog teslaPanel(Activity a, String title, View body, int widthDp, int heightDp) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20;
        android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(dark ? 0xff101114 : 0xffebebeb);
        bg.setCornerRadius(dp(a, 12));
        root.setBackground(bg);
        root.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 14));
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView x = text(a, 24, false);
        x.setText("\u2715");
        x.setTextColor(ink);
        x.setGravity(Gravity.CENTER);
        x.setMinWidth(dp(a, 52));
        x.setMinHeight(dp(a, 52));
        x.setOnClickListener(v -> d.dismiss());
        head.addView(x);
        TextView t = text(a, 18, true);
        t.setText(title);
        t.setTextColor(ink);
        t.setGravity(Gravity.CENTER);
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        View pad = new View(a);
        head.addView(pad, new LinearLayout.LayoutParams(dp(a, 52), 1));
        root.addView(head);
        root.addView(body, new LinearLayout.LayoutParams(-1, heightDp > 0 ? dp(a, heightDp) : -2));
        d.setContentView(root, new ViewGroup.LayoutParams(dp(a, widthDp), -2));
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.TOP | Gravity.START);
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.x = dp(a, 90);
            lp.y = NatSplitScreen.headerBottom(a) + dp(a, 24);
            // V5.9.20: panels opened from the search box appear right under it, not at the far left of the screen
            View lv = underSearch ? findLayerView(a.getWindow().peekDecorView(), 0) : null;
            if (lv instanceof Layer && ((Layer) lv).search.isShown()) {
                View sb = ((Layer) lv).search;
                int[] at = new int[2];
                sb.getLocationOnScreen(at);
                int screenW = a.getResources().getDisplayMetrics().widthPixels;
                lp.x = Math.max(dp(a, 8), Math.min(at[0], screenW - dp(a, widthDp) - dp(a, 8)));
                lp.y = at[1] + sb.getHeight() + dp(a, 6);
            }
            w.setAttributes(lp);
        }
        return d;
    }

    private static void arrivalDialog(Activity a, Runnable after) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView note = text(a, 14, false);
        note.setSingleLine(false);
        note.setText("ถ้าคาดว่าแบตตอนถึงปลายทางต่ำกว่าค่าที่ตั้ง ระบบจะเสนอที่ชาร์จใกล้ๆ ให้แวะ");
        note.setTextColor(sub);
        box.addView(note);
        int cur = arrivalTarget(a);
        TextView lab = text(a, 16, false);
        lab.setTextColor(ink);
        lab.setPadding(0, dp(a, 14), 0, 0);
        box.addView(lab);
        android.widget.SeekBar sb = new android.widget.SeekBar(a);
        sb.setMax(75);
        sb.setProgress(Math.max(0, (cur > 0 ? cur : 50) - 5));
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff3e6ae1));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xff3e6ae1));
        lab.setText("แบตเมื่อถึง: " + (sb.getProgress() + 5) + "%");
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s2, int v, boolean u) { lab.setText("แบตเมื่อถึง: " + (v + 5) + "%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s2) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar s2) { }
        });
        box.addView(sb, new LinearLayout.LayoutParams(-1, dp(a, 48)));
        LinearLayout btns = new LinearLayout(a);
        TextView save = text(a, 16, true), clear = text(a, 16, false);
        save.setText("บันทึก"); clear.setText("ล้าง");
        for (TextView b : new TextView[]{save, clear}) {
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(dp(a, 46));
        }
        android.graphics.drawable.GradientDrawable sbg = new android.graphics.drawable.GradientDrawable();
        sbg.setColor(0xff3e6ae1); sbg.setCornerRadius(dp(a, 8));
        save.setBackground(sbg); save.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
        cbg.setColor(dark ? 0x22ffffff : 0x14000000); cbg.setCornerRadius(dp(a, 8));
        clear.setBackground(cbg); clear.setTextColor(sub);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, -2, 1), p2 = new LinearLayout.LayoutParams(0, -2, 1);
        p2.leftMargin = dp(a, 10);
        btns.addView(save, p1); btns.addView(clear, p2);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(a, 12);
        box.addView(btns, bp);
        android.app.Dialog d = teslaPanel(a, "ตั้งแบตเมื่อถึงปลายทาง", box, 380, 0);
        save.setOnClickListener(v -> {
            a.getSharedPreferences("nat_tesla_cards", 0).edit().putInt("arrive_target", sb.getProgress() + 5).apply();
            warnedVersion = Long.MIN_VALUE; d.dismiss(); after.run();
        });
        clear.setOnClickListener(v -> {
            a.getSharedPreferences("nat_tesla_cards", 0).edit().remove("arrive_target").apply(); d.dismiss(); after.run();
        });
        d.show();
    }

    private static View switchRow(Activity a, String title, String desc, String key, boolean def, int ink, int sub) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(a, 8), 0, dp(a, 8));
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(a, 16, false);
        t.setText(title); t.setTextColor(ink);
        txt.addView(t);
        if (desc != null) {
            TextView dsc = text(a, 12, false);
            dsc.setSingleLine(false); dsc.setText(desc); dsc.setTextColor(sub);
            txt.addView(dsc);
        }
        r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        android.content.SharedPreferences p = a.getSharedPreferences("nat_tesla_cards", 0);
        android.widget.Switch sw = new android.widget.Switch(a);
        sw.setChecked(p.getBoolean(key, def));
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{0xffffffff, 0xffe8e8e8}));
        sw.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{0xff3e6ae1, 0x66808080}));
        sw.setOnCheckedChangeListener((b, on) -> {
            p.edit().putBoolean(key, on).apply(); warnedVersion = Long.MIN_VALUE;
            // V5.9.11 (Claude): a route-option switch now re-routes the trip that is running, not just future searches.
            if (key.startsWith("avoid_")) {
                java.util.List<Stop> now = currentTrip(a);
                if (!now.isEmpty()) {
                    android.widget.Toast.makeText(a, "คำนวณเส้นทางใหม่ตามตัวเลือก", android.widget.Toast.LENGTH_SHORT).show();
                    applyTrip(a, now);
                }
            }
        });
        r.addView(sw);
        return r;
    }

    // ---- V5.9.17: Tesla "Automatic Navigation" (Home / Work typed on this screen; always asks, never starts by itself) ----
    private static boolean autoNavAsked;
    private static long firstUpdateAt = 0L;

    private static String savedPlace(Context c, String key) {
        return c.getSharedPreferences("nat_tesla_cards", 0).getString(key, "").trim();
    }

    private static void startNamed(Activity a, String label, String address) {
        String uri = "google.navigation:q=" + android.net.Uri.encode(address);
        boolean guiding = NatNativeGuidance.hasRouteIdentity() || !NatNativeGuidance.verifiedIdle();
        Runnable go = () -> { saveTrip(a, java.util.Collections.singletonList(new Stop(label, Double.NaN, Double.NaN))); open(a, uri); lastDestName = label; };
        if (!guiding) { go.run(); return; }
        replaceRoute(a, go); // V5.9.21: always a new trip
    }

    private static void askAddress(Activity a, String key, String title, Runnable after) {
        android.widget.EditText box = new android.widget.EditText(a);
        box.setSingleLine(true);
        box.setHint("ชื่อสถานที่ หรือที่อยู่");
        box.setText(savedPlace(a, key));
        box.setSelection(box.getText().length());
        android.app.AlertDialog d = NatCockpitStyle.dialog(a).setTitle(title).setView(box)
                .setNegativeButton("ยกเลิก", null)
                .setNeutralButton("ลบ", (x, y) -> { a.getSharedPreferences("nat_tesla_cards", 0).edit().remove(key).apply(); after.run(); })
                .setPositiveButton("บันทึก", (x, y) -> {
                    a.getSharedPreferences("nat_tesla_cards", 0).edit().putString(key, box.getText().toString().trim()).apply();
                    after.run();
                }).create();
        d.show();
        box.requestFocus();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    /** Called from update(): once per launch, only when switched on, a place is saved and Maps has no route. */
    private static void autoNavigation(Activity a) {
        if (autoNavAsked) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (firstUpdateAt == 0L) { firstUpdateAt = now; return; }
        if (now - firstUpdateAt < 25000L) return;
        android.content.SharedPreferences p = a.getSharedPreferences("nat_tesla_cards", 0);
        if (!p.getBoolean("auto_nav", false)) { autoNavAsked = true; return; }
        if (NatNativeGuidance.hasRouteIdentity() || !NatNativeGuidance.verifiedIdle() || !a.hasWindowFocus() || a.isFinishing()) return;
        String home = savedPlace(a, "home_addr"), work = savedPlace(a, "work_addr");
        if (home.isEmpty() && work.isEmpty()) { autoNavAsked = true; return; }
        autoNavAsked = true;
        boolean morning = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 12;
        String first = morning ? (work.isEmpty() ? "home" : "work") : (home.isEmpty() ? "work" : "home");
        String label = "work".equals(first) ? "ที่ทำงาน" : "บ้าน";
        String addr = "work".equals(first) ? work : home;
        NatCockpitStyle.dialog(a).setTitle("นำทางอัตโนมัติ")
                .setMessage("ไปที่" + label + "ไหม?\n" + addr)
                .setPositiveButton("➤ เริ่มการเดินทาง", (x, y) -> startNamed(a, label, addr))
                .setNegativeButton("ไม่ใช่ตอนนี้", null).show();
    }

    private static void settingsPanel(Activity a, Runnable after) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560;
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(switchRow(a, "แผนการเดินทาง (Trip Planner)", "เตือนและเสนอที่ชาร์จเมื่อแบตตอนถึงต่ำกว่าที่ตั้ง", "trip_planner", true, ink, sub));
        list.addView(switchRow(a, "นำทางอัตโนมัติ (Automatic Navigation)", "เปิดแอปแล้วถามว่าจะไปบ้าน/ที่ทำงาน (ก่อนเที่ยง = ที่ทำงาน) จะเริ่มก็ต่อเมื่อคุณกดเท่านั้น", "auto_nav", false, ink, sub));
        TextView hdr = text(a, 13, true);
        hdr.setText("NAT");
        hdr.setTextColor(sub);
        hdr.setPadding(0, dp(a, 14), 0, dp(a, 2));
        list.addView(hdr);
        android.app.Dialog[] self = new android.app.Dialog[1];
        LinearLayout nat = new LinearLayout(a);
        nat.setOrientation(LinearLayout.VERTICAL);
        menuRow(a, nat, "\uD83C\uDFE0   ที่อยู่บ้าน: " + (savedPlace(a, "home_addr").isEmpty() ? "ยังไม่ตั้ง" : savedPlace(a, "home_addr")), ink, sub,
                v -> { self[0].dismiss(); askAddress(a, "home_addr", "ที่อยู่บ้าน", () -> settingsPanel(a, after)); });
        menuRow(a, nat, "\uD83D\uDCBC   ที่อยู่ที่ทำงาน: " + (savedPlace(a, "work_addr").isEmpty() ? "ยังไม่ตั้ง" : savedPlace(a, "work_addr")), ink, sub,
                v -> { self[0].dismiss(); askAddress(a, "work_addr", "ที่อยู่ที่ทำงาน", () -> settingsPanel(a, after)); });
        menuRow(a, nat, "\uD83D\uDDD3   ประวัติการเดินทาง", ink, sub, v -> historyDialog(a));
        menuRow(a, nat, "\u2699   ตัวเลือกเส้นทาง: เลี่ยงทางด่วน/ค่าผ่านทาง/ทางหลวง", ink, sub, v -> { self[0].dismiss(); pressSettings(a); });
        menuRow(a, nat, "\u21C4   เปิด Dashboard: " + (NatLuxury.column(a) ? "คอลัมน์ขวา" : "การ์ดบนแผนที่"), ink, sub, v -> {
            NatLuxury.toggle(a, "column_v582", false); self[0].dismiss(); settingsPanel(a, after);
        });
        menuRow(a, nat, "\u21BA   รีเซ็ตตำแหน่งการ์ด", ink, sub, v -> { NatLuxury.resetPositions(a); self[0].dismiss(); });
        menuRow(a, nat, NatLuxury.locked(a) ? "\uD83D\uDD12   ล็อกตำแหน่งอยู่ (แตะเพื่อปลด)" : "\uD83D\uDD13   ล็อกตำแหน่งการ์ด", ink, sub, v -> {
            NatLuxury.toggle(a, "lock", false); self[0].dismiss(); settingsPanel(a, after);
        });
        list.addView(nat);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(list);
        self[0] = teslaPanel(a, "ตั้งค่า", sv, 430, 440);
        self[0].setOnDismissListener(x -> after.run());
        self[0].show();
    }

    // ---- V5.9.0: daily trip history (kept on the head unit) ----
    static void logTrip(Context c, String place, double km, long ms, int used) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("nat_tesla_cards", 0);
            org.json.JSONArray all = new org.json.JSONArray(p.getString("trips", "[]"));
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("t", System.currentTimeMillis()); o.put("p", place == null ? "" : place);
            o.put("km", Math.round(km * 10) / 10.0); o.put("min", ms / 60000); o.put("used", used);
            all.put(o);
            NatCloudSync.sendTrip(c, o);
            org.json.JSONArray keep = new org.json.JSONArray();
            for (int i = Math.max(0, all.length() - 300); i < all.length(); i++) keep.put(all.get(i));
            p.edit().putString("trips", keep.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    /** Tesla-style confirm: place name, blue "start" button, grey "add as stop". */
    private static void confirmPanel(Activity a, String name, Runnable start, Runnable addStop) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView n = text(a, 17, true);
        n.setSingleLine(false); n.setText(name); n.setTextColor(ink);
        box.addView(n);
        TextView m = text(a, 13, false);
        m.setText("มีเส้นทางอยู่แล้ว — เริ่มทริปใหม่ หรือเพิ่มเป็นจุดแวะ");
        m.setTextColor(sub); m.setPadding(0, dp(a, 6), 0, dp(a, 12));
        box.addView(m);
        final android.app.Dialog[] d = new android.app.Dialog[1];
        for (int k = 0; k < 2; k++) {
            TextView b = text(a, 16, k == 0);
            b.setText(k == 0 ? "เริ่มการเดินทางใหม่" : "เพิ่มเป็นจุดแวะ");
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(dp(a, 48));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(a, 8));
            bg.setColor(k == 0 ? 0xff3e6ae1 : (dark ? 0x22ffffff : 0x14000000));
            b.setBackground(bg);
            b.setTextColor(k == 0 ? 0xffffffff : ink);
            final Runnable go = k == 0 ? start : addStop;
            b.setOnClickListener(v -> { d[0].dismiss(); go.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = dp(a, 8);
            box.addView(b, p);
        }
        d[0] = teslaPanel(a, "ปลายทางใหม่", box, 400, 0);
        d[0].show();
    }

    private static void historyDialog(Activity a) {
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560, line = dark ? 0x22ffffff : 0x14000000;
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        try {
            org.json.JSONArray all = new org.json.JSONArray(a.getSharedPreferences("nat_tesla_cards", 0).getString("trips", "[]"));
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("EEE d MMM yyyy", new Locale("th", "TH"));
            java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.ROOT);
            String last = "";
            for (int i = all.length() - 1; i >= 0; i--) {
                org.json.JSONObject o = all.getJSONObject(i);
                java.util.Date d = new java.util.Date(o.getLong("t"));
                String dd = day.format(d);
                if (!dd.equals(last)) {
                    TextView hd = text(a, 13, true);
                    hd.setText(dd); hd.setTextColor(sub);
                    hd.setPadding(dp(a, 4), dp(a, 12), 0, dp(a, 4));
                    list.addView(hd);
                    last = dd;
                }
                View div = new View(a);
                div.setBackgroundColor(line);
                list.addView(div, new LinearLayout.LayoutParams(-1, 1));
                LinearLayout r = new LinearLayout(a);
                r.setOrientation(LinearLayout.VERTICAL);
                r.setPadding(dp(a, 4), dp(a, 8), dp(a, 4), dp(a, 8));
                TextView t1 = text(a, 15, true);
                t1.setText(hm.format(d) + "  " + (o.optString("p", "").isEmpty() ? "ปลายทาง" : o.optString("p")));
                t1.setTextColor(ink);
                TextView t2 = text(a, 12, false);
                t2.setText(String.format(Locale.ROOT, "%.1f กม. · %d นาที", o.optDouble("km"), o.optLong("min"))
                        + (o.optInt("used", -1) >= 0 ? " · ใช้แบต " + o.optInt("used") + "%" : ""));
                t2.setTextColor(sub);
                r.addView(t1); r.addView(t2);
                list.addView(r);
            }
        } catch (org.json.JSONException | RuntimeException ignored) { }
        if (list.getChildCount() == 0) {
            TextView e = text(a, 14, false);
            e.setSingleLine(false);
            e.setText("ยังไม่มีประวัติ — จะบันทึกอัตโนมัติเมื่อถึงปลายทางแต่ละครั้ง");
            e.setTextColor(sub);
            list.addView(e);
        }
        TextView clear = text(a, 14, false);
        clear.setText("ล้างประวัติ");
        clear.setTextColor(0xff3e6ae1);
        clear.setPadding(dp(a, 4), dp(a, 14), 0, dp(a, 6));
        final android.app.Dialog[] d = new android.app.Dialog[1];
        clear.setOnClickListener(v -> { a.getSharedPreferences("nat_tesla_cards", 0).edit().remove("trips").apply(); d[0].dismiss(); });
        list.addView(clear);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(list);
        d[0] = teslaPanel(a, "ประวัติการเดินทาง", sv, 420, 420);
        d[0].show();
    }

    private static void bindSteps(Activity a, Layer l, NatNativeGuidance.Maneuver cur, NatNativeGuidance.Maneuver then, boolean dark) {
        l.turn.setOnClickListener(v -> {
            stepsOpen = !stepsOpen;
            // Maps builds its step list only when its own turn card is opened; open/close it in step with ours.
            // V5.9.20: but if Maps already has the list laid out (the Navigation panel needs it), leave Maps' card alone,
            // otherwise our tap closed it and only one row was left.
            View root = a.getWindow().peekDecorView();
            boolean haveList = root != null && !NatUpcomingTurns.read(root, new String[]{cur.distance(), cur.road}).isEmpty();
            View nativeCard = root == null || haveList ? null : findNative(root, "TurnCardContainerLayout", 0);
            if (nativeCard != null) {
                View click = nativeCard;
                for (int i = 0; i < 3 && !click.isClickable() && click.getParent() instanceof View; i++) click = (View) click.getParent();
                if (click.isClickable()) click.performClick();
            }
            l.steps.setTag(null);
            bindSteps(a, l, cur, then, dark);
        });
        View row2 = l.turn.findViewWithTag("then");
        View root = a.getWindow().peekDecorView();
        java.util.List<String> rows;
        if (!stepsOpen) {
            // V5.8.1 (Claude): Tesla column always lists the next three turns when Maps has them laid out
            rows = NatUpcomingTurns.read(root, new String[]{cur.distance(), cur.road});   // V5.9.20: next 2-3 turns in every layout
            if (rows.isEmpty()) { l.steps.setVisibility(View.GONE); return; }
            if (rows.size() > 3) rows = rows.subList(0, 3);
        } else {
            rows = NatUpcomingTurns.read(root, new String[]{cur.distance(), cur.road});
            if (rows.size() > 6) rows = rows.subList(0, 6);
        }
        if (row2 != null) row2.setVisibility(View.GONE);
        l.steps.setVisibility(View.VISIBLE);
        if (rows.isEmpty() && then != null)
            rows = java.util.Collections.singletonList(then.distance() + " · " + (then.road.isEmpty() ? then.label() : then.road));
        String key = dark + rows.toString();
        if (key.equals(l.steps.getTag())) return;
        l.steps.setTag(key);
        l.steps.removeAllViews();
        int ink = dark ? 0xffedf4fa : 0xff0b1218, sub = dark ? 0xffa9b8c5 : 0xff2f3a44, line = dark ? 0x22ffffff : 0x14000000;
        if (rows.isEmpty()) {
            TextView t = text(a, 14, false);
            t.setText("กำลังโหลดรายการเลี้ยว…");
            t.setTextColor(sub);
            t.setPadding(0, dp(a, 10), 0, dp(a, 4));
            l.steps.addView(t);
            return;
        }
        for (String r : rows) {
            View div = new View(a);
            div.setBackgroundColor(line);
            l.steps.addView(div, new LinearLayout.LayoutParams(-1, 1));
            String[] parts = r.split(" · ", 2);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(a, 54));
            Drawable stepArrow = NatUpcomingTurns.icon(r);
            if (stepArrow != null) {
                // V5.9.18: the same arrow Maps draws for this step (left / right / slight / straight), in the card's ink
                ImageView ai = new ImageView(a);
                ai.setImageDrawable(stepArrow);
                ai.setColorFilter(inkFilter(dark));
                ai.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(a, 28), dp(a, 28));
                ap.rightMargin = dp(a, 12);
                row.addView(ai, ap);
            }
            TextView road = text(a, 17, false);
            road.setText(parts.length > 1 ? parts[1].replace(" · ", " ") : r);
            road.setTextColor(ink);
            row.addView(road, new LinearLayout.LayoutParams(0, -2, 1));
            TextView dist = text(a, 16, false);
            dist.setText(parts.length > 1 ? parts[0] : "");
            dist.setTextColor(sub);
            dist.setPadding(dp(a, 10), 0, 0, 0);
            row.addView(dist);
            l.steps.addView(row);
        }
    }

    private static final String[][] CATEGORIES = {
            {"\u26A1 สถานีชาร์จ EV", null},
            {"\u2615 ร้านกาแฟ", "ร้านกาแฟ"},
            {"\uD83C\uDF5C ร้านอาหาร", "ร้านอาหาร"},
            {"\uD83D\uDEBB ห้องน้ำ", "ห้องน้ำ"},
            {"\uD83C\uDFEA ร้านสะดวกซื้อ", "ร้านสะดวกซื้อ"},
            {"\uD83C\uDD7F ที่จอดรถ", "ที่จอดรถ"}};

    /** Tesla-style search panel: field with magnifier, recent places grouped by age, live suggestions with distance. */
    static void teslaSearch(Activity a) { searchPanel(a, false, null); }

    private static double distKm(android.location.Location here, double lat, double lon) {
        if (here == null || !Double.isFinite(lat) || !Double.isFinite(lon)) return Double.NaN;
        float[] r = new float[1];
        android.location.Location.distanceBetween(here.getLatitude(), here.getLongitude(), lat, lon, r);
        return r[0] / 1000.0;
    }

    private static String kmText(double km) {
        if (!Double.isFinite(km)) return "";
        return km < 1 ? String.format(Locale.ROOT, "%.0f ม.", km * 1000) : String.format(Locale.ROOT, "%.1f กม.", km);
    }

    private static void searchPanel(Activity a, boolean stop, java.util.function.Consumer<Stop> pick) {
        if (a.isFinishing() || a.isDestroyed()) return;
        boolean dark = ColorScheme.nightColors(a);
        int ink = dark ? 0xfff2f3f5 : 0xff171a20, sub = dark ? 0xff9aa0a6 : 0xff4a5560, line = dark ? 0x22ffffff : 0x14000000;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout fieldRow = new LinearLayout(a);
        fieldRow.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable fbg = new android.graphics.drawable.GradientDrawable();
        fbg.setCornerRadius(dp(a, 10));
        fbg.setColor(dark ? 0x22ffffff : 0x12000000);
        fieldRow.setBackground(fbg);
        fieldRow.setPadding(dp(a, 12), 0, dp(a, 6), 0);
        TextView mag = text(a, 18, false);
        mag.setText("\uD83D\uDD0D");
        fieldRow.addView(mag);
        android.widget.EditText q = new android.widget.EditText(a);
        q.setHint(stop ? "เพิ่มจุดแวะ" : "ค้นหาตามเส้นทาง");
        q.setTextColor(ink);
        q.setHintTextColor(sub);
        q.setBackground(null);
        q.setSingleLine(true);
        q.setTextSize(17);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        fieldRow.addView(q, new LinearLayout.LayoutParams(0, dp(a, 50), 1));
        TextView clr = text(a, 18, false);
        clr.setText("\u2715");
        clr.setTextColor(sub);
        clr.setGravity(Gravity.CENTER);
        clr.setMinWidth(dp(a, 40));
        clr.setOnClickListener(v -> q.setText(""));
        fieldRow.addView(clr);
        box.addView(fieldRow, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(list);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(-1, dp(a, 330));
        svp.topMargin = dp(a, 8);
        box.addView(sv, svp);
        final android.app.Dialog[] dd = new android.app.Dialog[1];
        final android.location.Location here = NatNearbyStations.location(a);
        // one result / recent row: round icon, name, address under it, distance on the right
        class Rows {
            void header(String t) {
                TextView h = text(a, 13, true);
                h.setText(t); h.setTextColor(sub);
                h.setPadding(dp(a, 4), dp(a, 12), 0, dp(a, 4));
                list.addView(h);
            }
            void row(String icon, String title, String address, String dist, Runnable act) {
                View div = new View(a);
                div.setBackgroundColor(line);
                list.addView(div, new LinearLayout.LayoutParams(-1, 1));
                LinearLayout r = new LinearLayout(a);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setMinimumHeight(dp(a, 60));
                r.setClickable(true);
                r.setOnClickListener(v -> { dd[0].dismiss(); act.run(); });
                TextView ic = text(a, 16, false);
                ic.setText(icon);
                ic.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
                cbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                cbg.setColor(dark ? 0x22ffffff : 0x14000000);
                ic.setBackground(cbg);
                r.addView(ic, new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38)));
                LinearLayout tx = new LinearLayout(a);
                tx.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = text(a, 15, true);
                t1.setText(title); t1.setTextColor(ink); t1.setSingleLine(true);
                t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tx.addView(t1);
                if (address != null && !address.isEmpty()) {
                    TextView t2 = text(a, 12, false);
                    t2.setText(address); t2.setTextColor(sub); t2.setSingleLine(true);
                    t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    tx.addView(t2);
                }
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
                tp.leftMargin = dp(a, 10);
                r.addView(tx, tp);
                if (dist != null && !dist.isEmpty()) {
                    TextView t3 = text(a, 13, false);
                    t3.setText(dist); t3.setTextColor(sub);
                    t3.setPadding(dp(a, 8), 0, 0, 0);
                    r.addView(t3);
                }
                list.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        Rows rows = new Rows();
        java.util.function.Consumer<String> submit = text -> {
            remember(a, text, Double.NaN, Double.NaN);
            if (stop && pick != null) pick.accept(new Stop(text, Double.NaN, Double.NaN));
            else if (stop) open(a, "google.navigation:q=" + android.net.Uri.encode(text));
            else searchMaps(a, text);
        };
        Runnable showRecents = () -> {
            list.removeAllViews();
            if (!stop) {
                String hm = savedPlace(a, "home_addr"), wk = savedPlace(a, "work_addr");
                if (!hm.isEmpty()) rows.row("\uD83C\uDFE0", "บ้าน", hm, "", () -> startNamed(a, "บ้าน", hm));
                if (!wk.isEmpty()) rows.row("\uD83D\uDCBC", "ที่ทำงาน", wk, "", () -> startNamed(a, "ที่ทำงาน", wk));
                android.widget.GridLayout grid = new android.widget.GridLayout(a);
                grid.setColumnCount(3);
                for (String[] cat : CATEGORIES) {
                    TextView chip = text(a, 13, false);
                    chip.setText(cat[0]); chip.setTextColor(ink);
                    chip.setGravity(Gravity.CENTER);
                    chip.setMinHeight(dp(a, 44));
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setCornerRadius(dp(a, 10));
                    bg.setColor(dark ? 0x22ffffff : 0x12000000);
                    chip.setBackground(bg);
                    chip.setOnClickListener(v -> { dd[0].dismiss(); if (cat[1] == null) chargers(a); else searchMaps(a, cat[1]); });
                    android.widget.GridLayout.LayoutParams gp = new android.widget.GridLayout.LayoutParams(
                            android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                            android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
                    gp.width = 0;
                    gp.setMargins(dp(a, 3), dp(a, 3), dp(a, 3), dp(a, 3));
                    grid.addView(chip, gp);
                }
                list.addView(grid);
            }
            String lastHead = "";
            org.json.JSONArray rec = recentsV2(a);
            long now = System.currentTimeMillis();
            for (int k = 0; k < rec.length() && k < 12; k++) {
                org.json.JSONObject o = rec.optJSONObject(k);
                if (o == null) continue;
                String head = ageLabel((now - o.optLong("t")) / 86400000L);
                if (!head.equals(lastHead)) { rows.header(head); lastHead = head; }
                final String name = o.optString("q");
                final double la = o.optDouble("lat", Double.NaN), lo = o.optDouble("lon", Double.NaN);
                rows.row("\uD83D\uDD58", name, "", kmText(distKm(here, la, lo)), () -> {
                    if (Double.isFinite(la) && Double.isFinite(lo)) { remember(a, name, la, lo); if (stop && pick != null) pick.accept(new Stop(name, la, lo)); else if (stop) open(a, "google.navigation:q=" + la + "," + lo); else goTo(a, name, la, lo); }
                    else submit.accept(name);
                });
            }
        };
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final int[] gen = {0};
        final Runnable[] pending = {null};
        showRecents.run();
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence x, int st, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                final String text = e.toString().trim();
                final int my = ++gen[0];
                if (pending[0] != null) h.removeCallbacks(pending[0]);
                if (text.length() < 2) { showRecents.run(); return; }
                pending[0] = () -> new Thread(() -> {
                    java.util.List<android.location.Address> found = new java.util.ArrayList<>();
                    try {
                        if (android.location.Geocoder.isPresent()) {
                            android.location.Geocoder g = new android.location.Geocoder(a, new Locale("th", "TH"));
                            found = here == null ? g.getFromLocationName(text, 8)
                                    : g.getFromLocationName(text, 8, here.getLatitude() - .6, here.getLongitude() - .6, here.getLatitude() + .6, here.getLongitude() + .6);
                        }
                    } catch (java.io.IOException | RuntimeException ignored) { }
                    final java.util.List<android.location.Address> res = found == null ? new java.util.ArrayList<>() : found;
                    a.runOnUiThread(() -> {
                        if (my != gen[0] || a.isFinishing() || a.isDestroyed()) return;
                        list.removeAllViews();
                        rows.row("\uD83D\uDD0D", "ค้นหา \"" + text + "\"", "ผลลัพธ์จาก Maps", "", () -> submit.accept(text));
                        for (android.location.Address ad : res) {
                            String lineA = ad.getMaxAddressLineIndex() >= 0 ? ad.getAddressLine(0) : "";
                            String nm = ad.getFeatureName() != null && !ad.getFeatureName().equals(lineA) ? ad.getFeatureName() : text;
                            if (lineA == null || lineA.isEmpty()) continue;
                            final String label = nm.length() > 60 ? nm.substring(0, 58) + "…" : nm;
                            final double la = ad.getLatitude(), lo = ad.getLongitude();
                            rows.row("\uD83D\uDCCD", label, lineA, kmText(distKm(here, la, lo)), () -> {
                                remember(a, label, la, lo);
                                if (stop && pick != null) pick.accept(new Stop(label, la, lo));
                                else if (stop) open(a, "google.navigation:q=" + la + "," + lo);
                                else goTo(a, label, la, lo);
                            });
                        }
                    });
                }, "nat-suggest").start();
                h.postDelayed(pending[0], 350);
            }
        });
        q.setOnEditorActionListener((v, id, ev) -> {
            String t = q.getText().toString().trim();
            if (t.isEmpty()) return true;
            dd[0].dismiss(); submit.accept(t);
            return true;
        });
        underSearch = !stop;
        try { dd[0] = teslaPanel(a, stop ? "เพิ่มจุดแวะ" : "ค้นหาตามเส้นทาง", box, 420, 0); } finally { underSearch = false; }
        android.view.Window w = dd[0].getWindow();
        if (w != null) w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        dd[0].show();
        q.requestFocus();
    }

    private static String ageLabel(long days) {
        if (days <= 0) return "วันนี้";
        if (days == 1) return "เมื่อวาน";
        if (days < 7) return days + " วันที่แล้ว";
        return (days / 7) + " สัปดาห์ที่แล้ว";
    }

    private static org.json.JSONArray recentsV2(Context c) {
        try { return new org.json.JSONArray(c.getSharedPreferences("nat_tesla_cards", 0).getString("recent_v2", "[]")); }
        catch (org.json.JSONException e) { return new org.json.JSONArray(); }
    }

    private static void remember(Context c, String q, double lat, double lon) {
        try {
            org.json.JSONArray old = recentsV2(c), out = new org.json.JSONArray();
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("q", q.replace('\n', ' ')); o.put("t", System.currentTimeMillis());
            if (Double.isFinite(lat) && Double.isFinite(lon)) { o.put("lat", lat); o.put("lon", lon); }
            out.put(o);
            for (int i = 0; i < old.length() && out.length() < 20; i++) {
                org.json.JSONObject p = old.optJSONObject(i);
                if (p != null && !q.equals(p.optString("q"))) out.put(p);
            }
            c.getSharedPreferences("nat_tesla_cards", 0).edit().putString("recent_v2", out.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    /** Maps' own result list (names, distance, open hours). Its "add stop" button then asks start/add (V5.6.1). */
    private static void searchMaps(Activity a, String query) {
        open(a, "geo:0,0?q=" + android.net.Uri.encode(query));
    }

    /** Chargers near the car from NAT's offline station database, nearest first, with distance and power. */
    // ---- V5.9.19: Tesla-style charging plan (estimate): how much to add, which nearby chargers, tap to add as a stop ----
    private static int lastArrivalSoc = -1;

    private static void chargePlan(Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        final android.location.Location here = NatNearbyStations.location(a);
        if (here == null) { chargers(a); return; }
        final int arrival = lastArrivalSoc;
        final int target = arrivalTarget(a) > 0 ? arrivalTarget(a) : 20;
        NatPrediction.Snapshot snap = NatPrediction.freshSnapshot();
        final double capKwh = snap != null && snap.capacity > 5 && snap.capacity < 300 ? snap.capacity : Double.NaN;
        android.widget.Toast.makeText(a, "กำลังทำแผนชาร์จ…", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            java.util.List<NatNearbyStations.Station> rows;
            try { rows = NatOfflineStations.nearby(a, here, "ALL"); }
            catch (Exception e) { rows = java.util.Collections.emptyList(); }
            final java.util.List<NatNearbyStations.Station> pool = rows.size() > 30 ? rows.subList(0, 30) : rows;
            String[] named;
            try { named = NatStationNames.resolve(a, here, pool); } catch (RuntimeException e) { named = null; }
            final String[] names = named;
            a.runOnUiThread(() -> showChargePlan(a, pool, names, arrival, target, capKwh));
        }).start();
    }

    private static void showChargePlan(Activity a, java.util.List<NatNearbyStations.Station> pool, String[] names,
                                       int arrival, int target, double capKwh) {
        if (a.isFinishing() || a.isDestroyed()) return;
        if (pool.isEmpty()) { chargers(a); return; }
        boolean dk = ColorScheme.nightColors(a);
        int ink = dk ? 0xfff2f3f5 : 0xff171a20, sub = dk ? 0xff9aa0a6 : 0xff4a5560, line = dk ? 0x22ffffff : 0x14000000;
        // best three: fast DC first, then nearest (score = power capped at 150 kW minus a distance penalty)
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 0; i < pool.size(); i++) order.add(i);
        final double[] kwOf = new double[pool.size()];
        final boolean[] dcOf = new boolean[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            org.json.JSONObject pw = pool.get(i).data.optJSONObject("maxPowerKwByType");
            double dc = pw == null ? 0 : pw.optDouble("DC", 0), ac = pw == null ? 0 : pw.optDouble("AC", 0);
            dcOf[i] = dc > 0; kwOf[i] = dc > 0 ? dc : ac;
        }
        java.util.Collections.sort(order, (x, y) -> Double.compare(
                Math.min(kwOf[y], 150) - pool.get(y).meters / 1000.0 * 4, Math.min(kwOf[x], 150) - pool.get(x).meters / 1000.0 * 4));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView head = text(a, 16, true);
        head.setSingleLine(false); head.setTextColor(ink);
        int need = arrival < 0 ? -1 : Math.max(0, target - arrival);
        String sum;
        if (arrival < 0) sum = "ยังไม่มีเส้นทาง/ค่าแบตตอนถึง · แสดงที่ชาร์จที่ดีที่สุดใกล้รถ";
        else if (need == 0) sum = "แบตถึงประมาณ " + arrival + "% (เป้า " + target + "%) · ไม่ต้องแวะชาร์จ แต่เลือกจุดสำรองได้";
        else sum = "แบตถึงประมาณ " + arrival + "% ต่ำกว่าเป้า " + target + "% · ควรเพิ่มอย่างน้อย " + (need + 5) + "%"
                + (Double.isFinite(capKwh) ? String.format(Locale.ROOT, " (≈ %.0f kWh)", capKwh * (need + 5) / 100.0) : "");
        head.setText(sum);
        box.addView(head);
        TextView est = text(a, 12, false);
        est.setSingleLine(false); est.setTextColor(sub); est.setPadding(0, dp(a, 4), 0, dp(a, 6));
        est.setText("ค่าประมาณ ไม่ใช่ค่าจากรถหรือ Maps · เป็นสถานีใกล้รถตอนนี้ ไม่ได้เรียงตามเส้นทาง · ไม่ทราบว่าหัวชาร์จว่างไหม");
        box.addView(est);
        final android.app.Dialog[] pd = new android.app.Dialog[1];
        int shown = 0;
        for (int idx : order) {
            if (shown >= 3) break;
            shown++;
            NatNearbyStations.Station st = pool.get(idx);
            String nm = names != null && idx < names.length && names[idx] != null ? names[idx] : st.name.startsWith("Unknown") ? "สถานีชาร์จ" : st.name;
            if (nm.length() > 34) nm = nm.substring(0, 32) + "…";
            double kw = kwOf[idx];
            String mins = "";
            if (need > 0 && Double.isFinite(capKwh) && kw > 0) {
                double avg = dcOf[idx] ? Math.min(kw, 150) * 0.6 : Math.min(kw, 11);
                mins = String.format(Locale.ROOT, " · ชาร์จประมาณ %.0f นาที", capKwh * (need + 5) / 100.0 / avg * 60);
            }
            final String stopName = "\u26A1 " + nm;
            View div = new View(a);
            div.setBackgroundColor(line);
            box.addView(div, new LinearLayout.LayoutParams(-1, 1));
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(a, 66));
            r.setClickable(true);
            LinearLayout tx = new LinearLayout(a);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = text(a, 15, true);
            t1.setText((shown == 1 ? "\u2605 " : "") + nm); t1.setTextColor(ink);
            TextView t2 = text(a, 12, false);
            t2.setText(String.format(Locale.ROOT, "%.1f กม.", st.meters / 1000f)
                    + (kw > 0 ? String.format(Locale.ROOT, " · %s %.0f kW", dcOf[idx] ? "DC" : "AC", kw) : "") + mins);
            t2.setTextColor(sub);
            tx.addView(t1); tx.addView(t2);
            r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            TextView add = text(a, 13, true);
            add.setText("➤ ไป"); add.setTextColor(0xff3e6ae1);
            r.addView(add);
            r.setOnClickListener(v -> {
                pd[0].dismiss();
                boolean guiding = NatNativeGuidance.hasRouteIdentity() || !NatNativeGuidance.verifiedIdle();
                goTo(a, stopName, st.lat, st.lon); // V5.9.21: new trip to the charger
            });
            box.addView(r);
        }
        TextView rm = text(a, 14, false);
        rm.setText("ลบจุดชาร์จทั้งหมดออกจากทริป"); rm.setTextColor(sub); rm.setGravity(Gravity.CENTER);
        rm.setMinHeight(dp(a, 48));
        rm.setOnClickListener(v -> {
            pd[0].dismiss();
            java.util.List<Stop> trip = currentTrip(a), keep = new java.util.ArrayList<>();
            for (Stop s0 : trip) if (s0.name == null || !s0.name.startsWith("\u26A1 ")) keep.add(s0);
            if (keep.size() == trip.size()) { android.widget.Toast.makeText(a, "ไม่มีจุดชาร์จในทริป", android.widget.Toast.LENGTH_SHORT).show(); return; }
            if (keep.isEmpty()) { android.widget.Toast.makeText(a, "เหลือแต่จุดชาร์จ — ไม่เปลี่ยนทริป", android.widget.Toast.LENGTH_SHORT).show(); return; }
            applyTrip(a, keep);
        });
        box.addView(rm);
        TextView all = text(a, 14, true);
        all.setText("ดูสถานีชาร์จทั้งหมดใกล้รถ"); all.setTextColor(0xff3e6ae1); all.setGravity(Gravity.CENTER);
        all.setMinHeight(dp(a, 44));
        all.setOnClickListener(v -> { pd[0].dismiss(); chargers(a); });
        box.addView(all);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        pd[0] = teslaPanel(a, "\u26A1 แผนชาร์จ", sv, 420, 460);
        pd[0].show();
    }

    private static void chargers(Activity a) {
        android.location.Location here = NatNearbyStations.location(a);
        if (here == null) { searchMaps(a, "สถานีชาร์จรถยนต์ไฟฟ้า"); return; }
        android.widget.Toast.makeText(a, "กำลังค้นหาสถานีชาร์จ…", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            java.util.List<NatNearbyStations.Station> rows;
            try { rows = NatOfflineStations.nearby(a, here, "ALL"); }
            catch (Exception e) { rows = java.util.Collections.emptyList(); }
            final java.util.List<NatNearbyStations.Station> found = rows.size() > 30 ? rows.subList(0, 30) : rows;
            String[] named;
            try { named = NatStationNames.resolve(a, here, found); } catch (RuntimeException e) { named = null; }
            final String[] names = named;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (found.isEmpty()) { searchMaps(a, "สถานีชาร์จรถยนต์ไฟฟ้า"); return; }
                String[] labels = new String[found.size()];
                for (int i = 0; i < labels.length; i++) {
                    NatNearbyStations.Station st = found.get(i);
                    org.json.JSONObject pw = st.data.optJSONObject("maxPowerKwByType");
                    double kw = pw == null ? 0 : Math.max(pw.optDouble("DC", 0), pw.optDouble("AC", 0));
                    String kind = pw == null ? "" : (pw.has("DC") ? "DC" : pw.has("AC") ? "AC" : "");
                    String nm = names != null && names[i] != null ? names[i] : st.name.startsWith("Unknown") ? "สถานีชาร์จ" : st.name;
                    if (nm.length() > 40) nm = nm.substring(0, 38) + "…";
                    labels[i] = nm + "   \u27A4 ไป\n" + String.format(Locale.ROOT, "%.1f กม.", st.meters / 1000f)
                            + (kw > 0 ? String.format(Locale.ROOT, " · %s สูงสุด %.0f kW", kind, kw) : "");
                }
                boolean dk = ColorScheme.nightColors(a);
                int ink = dk ? 0xfff2f3f5 : 0xff171a20, sub = dk ? 0xff9aa0a6 : 0xff4a5560, line = dk ? 0x22ffffff : 0x14000000;
                LinearLayout list = new LinearLayout(a);
                list.setOrientation(LinearLayout.VERTICAL);
                final android.app.Dialog[] pd = new android.app.Dialog[1];
                for (int i = 0; i < labels.length; i++) {
                    final int idx = i;
                    String[] two = labels[i].split("\n", 2);
                    View div = new View(a);
                    div.setBackgroundColor(line);
                    list.addView(div, new LinearLayout.LayoutParams(-1, 1));
                    LinearLayout r = new LinearLayout(a);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setMinimumHeight(dp(a, 62));
                    r.setClickable(true);
                    TextView ic = text(a, 16, false);
                    ic.setText("\u26A1"); ic.setGravity(Gravity.CENTER); ic.setTextColor(0xffe0382f);
                    r.addView(ic, new LinearLayout.LayoutParams(dp(a, 36), dp(a, 36)));
                    LinearLayout tx = new LinearLayout(a);
                    tx.setOrientation(LinearLayout.VERTICAL);
                    TextView t1 = text(a, 15, true);
                    t1.setText(two[0].replace("   \u27A4 ไป", "")); t1.setTextColor(ink); t1.setSingleLine(true);
                    t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    TextView t2 = text(a, 12, false);
                    t2.setText(two.length > 1 ? two[1] : ""); t2.setTextColor(sub);
                    tx.addView(t1); tx.addView(t2);
                    LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
                    tp.leftMargin = dp(a, 10);
                    r.addView(tx, tp);
                    TextView ch = text(a, 20, false);
                    ch.setText("\u203A"); ch.setTextColor(sub);
                    r.addView(ch);
                    r.setOnClickListener(v -> {
                        pd[0].dismiss();
                        NatNearbyStations.Station st = found.get(idx);
                        goTo(a, names != null && names[idx] != null ? names[idx] : st.name, st.lat, st.lon);
                    });
                    list.addView(r, new LinearLayout.LayoutParams(-1, -2));
                }
                android.widget.ScrollView sv = new android.widget.ScrollView(a);
                sv.addView(list);
                pd[0] = teslaPanel(a, "\u26A1 สถานีชาร์จใกล้รถ \u00B7 " + found.size() + " แห่ง", sv, 420, 420);
                pd[0].show();
            });
        }, "nat-chargers").start();
    }

    /** Start / add-stop choice for a place NAT knows the coordinates of. */
    private static void goTo(Activity a, String name, double lat, double lon) {
        String uri = "google.navigation:q=" + lat + "," + lon;
        boolean guiding = NatNativeGuidance.hasRouteIdentity() || !NatNativeGuidance.verifiedIdle();
        if (!guiding) { saveTrip(a, java.util.Collections.singletonList(new Stop(name, lat, lon))); open(a, uri); return; }
        startFresh(a, name, uri, new Stop(name, lat, lon)); // V5.9.21: always a new trip, never a stop

    }
}
