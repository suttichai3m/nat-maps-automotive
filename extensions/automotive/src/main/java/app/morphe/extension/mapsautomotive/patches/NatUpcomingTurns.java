package app.morphe.extension.mapsautomotive.patches;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

/** Reads native navcore bindings, including laid-out sibling rows outside the viewport. */
final class NatUpcomingTurns {
    private static final String NATIVE = "com.google.android.libraries.geo.navcore.turncard.views.";
    private static final int MAX_VIEWS = 2000;

    private NatUpcomingTurns() {}

    /** V5.9.18: Maps' own arrow for each listed step, keyed by the row text returned from read(). */
    private static final java.util.Map<String, Drawable> ICONS = new java.util.HashMap<>();

    static Drawable icon(String row) { return ICONS.get(row); }

    private static Drawable copyOf(View iconView) {
        if (!(iconView instanceof ImageView)) return null;
        Drawable d = ((ImageView) iconView).getDrawable();
        Drawable.ConstantState state = d == null ? null : d.getConstantState();
        return state == null ? null : state.newDrawable(iconView.getResources()).mutate();
    }

    static final class Current {
        final String distance, road;
        final Drawable maneuver;
        Current(String distance,String road,Drawable maneuver) {
            this.distance=distance; this.road=road; this.maneuver=maneuver;
        }
    }

    static Current current(View root) {
        if(root==null||!root.hasWindowFocus())return null;
        int id=getId(root,"current_step_container");
        View step=id==0?null:root.findViewById(id);
        if(step==null||!step.isShown()
                ||!(NATIVE+"TurnCardStepContainerLayout").equals(step.getClass().getName()))return null;
        return currentChild(step,0);
    }

    private static Current currentChild(View view,int depth) {
        if(depth>9||!view.isShown()||!view.getGlobalVisibleRect(new Rect()))return null;
        if((NATIVE+"TurnCardNextStepInstructionContainerLayout").equals(view.getClass().getName()))return null;
        View icon=field(view,"maneuver_image","TurnCardStepManeuverImageView");
        View distance=field(view,"distance_text","TurnCardStepDistanceTextView");
        View cue=field(view,"top_cue_text","TurnCardStepCueTextView");
        if(icon instanceof ImageView&&distance!=null&&cue!=null
                &&Double.isFinite(NatNavigationSummary.routeKm(label(distance)))&&!label(cue).isEmpty()) {
            Drawable original=((ImageView)icon).getDrawable();
            Drawable.ConstantState state=original==null?null:original.getConstantState();
            Drawable copy=state==null?null:state.newDrawable(view.getResources()).mutate();
            return new Current(label(distance),label(cue),copy);
        }
        if(!(view instanceof ViewGroup))return null;
        ViewGroup group=(ViewGroup)view;
        Current result=null;
        for(int i=0;i<group.getChildCount()&&i<20;i++){
            Current row=currentChild(group.getChildAt(i),depth+1);
            if(row!=null){if(result!=null)return null;result=row;}
        }
        return result;
    }

    static List<String> read(View root, String[] current) {
        if (root == null || !root.hasWindowFocus() || current == null) return Collections.emptyList();
        NatUpcomingTurns reader = new NatUpcomingTurns();
        ICONS.clear();
        try {
            reader.scan(root, current, 0);
            if (reader.budget <= 0 || reader.ambiguous) return Collections.emptyList();
            if (reader.steps != null) return reader.steps;
            return reader.next == null || reader.nextAmbiguous ? Collections.emptyList()
                    : Collections.singletonList(reader.next);
        } catch (RuntimeException layoutChanged) {
            return Collections.emptyList();
        }
    }

    private int budget = MAX_VIEWS;
    private boolean ambiguous, nextAmbiguous;
    private List<String> steps;
    private String next;
    private final Rect visible = new Rect();
    private final IdentityHashMap<ViewGroup, Boolean> scannedLists = new IdentityHashMap<>();

    private void scan(View view, String[] current, int depth) {
        if (--budget <= 0 || depth > 45 || ambiguous || !view.isShown()
                || view.getAlpha() <= 0 || !view.getGlobalVisibleRect(visible)) return;
        if ((NATIVE + "TurnCardNextStepInstructionView").equals(view.getClass().getName())) {
            // This distinct native view is explicitly the step after the current maneuver.
            String line = nextInstruction(view, getId(view, "next_step_instruction"));
            if (line != null && !matchesCurrent(line, current)) {
                if (next != null) nextAmbiguous = true;
                else next = line;
            }
        }
        if ((NATIVE + "TurnCardStepManeuverImageView").equals(view.getClass().getName())) {
            findRowList(view, current);
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount() && budget > 0 && !ambiguous; i++) {
            scan(group.getChildAt(i), current, depth + 1);
        }
    }

    private void findRowList(View icon, String[] current) {
        View child = icon;
        for (int i = 0; i < 4 && child.getParent() instanceof ViewGroup; i++) {
            ViewGroup parent = (ViewGroup) child.getParent();
            if (row(child) != null && parent.getChildCount() >= 2 && parent.getChildCount() <= 30) {
                if (scannedLists.put(parent, Boolean.TRUE) == null) readRows(parent, current);
                return;
            }
            child = parent;
        }
    }

    private void readRows(ViewGroup group, String[] current) {
        List<String> following = new ArrayList<>(4);
        boolean matched = false;
        int previousTop = Integer.MIN_VALUE;
        for (int i = 0; i < group.getChildCount(); i++) {
            Row row = row(group.getChildAt(i));
            // Keep only contiguous, ordered, bound rows, including offscreen laid-out rows.
            if (row == null) {
                if (matched) break;
                continue;
            }
            if (row.screenTop <= previousTop) return; // Require vertical native list order.
            previousTop = row.screenTop;
            if (matchesCurrent(row.top, current) || matchesCurrent(row.bottom, current)) {
                if (matched) {
                    ambiguous = true;
                    return;
                }
                matched = true;
            } else if (matched && following.size() < 12) {
                String line = row.distance + " · " + row.top + (row.bottom.isEmpty() ? "" : " · " + row.bottom);
                following.add(line);
                Drawable arrow = copyOf(row.iconView);
                if (arrow != null) ICONS.put(line, arrow);
            }
        }
        if (!following.isEmpty()) {
            if (steps != null) ambiguous = true;
            else steps = following;
        }
    }

    private String nextInstruction(View view, int expectedId) {
        if (expectedId == 0 || view.getId() != expectedId) return null;
        if (view instanceof TextView) {
            String cue = label(view);
            return cue.isEmpty() || cue.length() > 180 ? null : cue;
        }
        Row row = row(view);
        return row == null ? null : row.distance + " · " + row.top
                + (row.bottom.isEmpty() ? "" : " · " + row.bottom);
    }

    private Row row(View view) {
        if (!(view instanceof ViewGroup) || !view.isShown() || view.getAlpha() <= 0
                || !view.isAttachedToWindow() || !view.isLaidOut() || view.getHeight()==0) return null;
        View icon = field(view, "maneuver_image", "TurnCardStepManeuverImageView");
        View distance = field(view, "distance_text", "TurnCardStepDistanceTextView");
        View top = field(view, "top_cue_text", "TurnCardStepCueTextView");
        View bottom = field(view, "bottom_cue_text", "TurnCardStepCueTextView");
        if (icon == null || distance == null || top == null) return null;
        String d = label(distance), t = label(top), b = label(bottom);
        if (!Double.isFinite(NatNavigationSummary.routeKm(d)) || t.isEmpty()
                || d.length() > 32 || t.length() > 180 || b.length() > 180) return null;
        int[] point=new int[2];
        view.getLocationOnScreen(point);
        return new Row(d, t, b, point[1], icon);
    }

    private static View field(View root, String id, String nativeClass) {
        int resourceId = getId(root, id);
        View field = resourceId == 0 ? null : root.findViewById(resourceId);
        if (field == null || !field.isShown() || !(NATIVE + nativeClass).equals(field.getClass().getName())) return null;
        // Reject a container spanning several rows. A row must resolve each ID exactly once.
        return count(root, resourceId, 0) == 1 ? field : null;
    }

    private static int getId(View root, String name) {
        return root.getResources().getIdentifier(name, "id", root.getContext().getPackageName());
    }

    private static int count(View root, int id, int depth) {
        if (depth > 8) return 2;
        int count = root.getId() == id ? 1 : 0;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            if (group.getChildCount() > 12) return 2;
            for (int i = 0; i < group.getChildCount() && count < 2; i++) {
                count += count(group.getChildAt(i), id, depth + 1);
            }
        }
        return count;
    }

    private static boolean matchesCurrent(String cue, String[] current) {
        String value = cue.toLowerCase(Locale.ROOT);
        if (value.length() < 4) return false;
        for (String text : current) {
            if (value.equals(NatNavigationSummary.normalize(text).toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static String label(View view) {
        return view instanceof TextView ? NatNavigationSummary.normalize(((TextView) view).getText()) : "";
    }

    private static final class Row {
        final String distance, top, bottom;
        final int screenTop;
        final View iconView;
        Row(String distance, String top, String bottom, int screenTop, View iconView) {
            this.iconView = iconView;
            this.distance = distance;
            this.top = top;
            this.bottom = bottom;
            this.screenTop = screenTop;
        }
    }
}
