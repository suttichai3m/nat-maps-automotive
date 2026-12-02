package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Builds a Maps Directions preview from an itinerary explicitly checked by the driver. */
final class NatSendToCarRoute {
    interface Review {
        boolean open(String previewUrl);
    }

    private NatSendToCarRoute() {}

    static AlertDialog createStopReview(Activity activity, String sentUrl, Review review) {
        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        int inset = (int) (24 * activity.getResources().getDisplayMetrics().density);
        fields.setPadding(inset, 0, inset, 0);
        TextView explanation = new TextView(activity);
        explanation.setText("ใส่ปลายทางเดิมและจุดแวะที่เหลือตามลำดับใน Maps จุดที่ส่งมาจะอยู่ถัดจากตำแหน่งรถ");
        fields.addView(explanation);
        EditText next = input(fields, "จุดแวะจากโทรศัพท์", false);
        next.setText(sentPlace(sentUrl));
        EditText destination = input(fields, "ปลายทางเดิม (ชื่อ ที่อยู่ หรือพิกัด)", false);
        EditText remaining = input(fields, "จุดแวะเดิมที่ยังเหลือ บรรทัดละหนึ่งจุด", true);
        CheckBox checked = new CheckBox(activity);
        checked.setText("ตรวจปลายทางและจุดแวะเดิมครบแล้ว (เว้นว่างได้ถ้าไม่มีจุดแวะเดิม)");
        fields.addView(checked);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("เพิ่มเป็นจุดแวะถัดไป")
                .setView(scroll).setNegativeButton("กลับ", null)
                .setPositiveButton("ดูตัวอย่างใน Maps", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String stop = place(next.getText().toString());
            String finalPlace = place(destination.getText().toString());
            if (stop == null) {
                next.setError("ระบุจุดแวะที่ส่งมาจากโทรศัพท์");
                return;
            }
            if (finalPlace == null) {
                destination.setError("ระบุปลายทางเดิมให้ชัดเจน");
                return;
            }
            if (!checked.isChecked()) {
                checked.setError("ตรวจว่าจุดแวะเดิมครบตามลำดับ");
                return;
            }
            String preview = preview(finalPlace, stop, remaining.getText().toString());
            if (preview == null) {
                remaining.setError("ตัวอย่างรองรับจุดแวะเดิมสูงสุด 2 จุด รวมจุดใหม่เป็น 3 จุด ตรวจชื่อและลำดับแล้วลองอีกครั้ง");
                return;
            }
            if (review.open(preview)) dialog.dismiss();
        }));
        return dialog;
    }

    private static EditText input(LinearLayout parent, String hint, boolean multiline) {
        EditText view = new EditText(parent.getContext());
        view.setHint(hint);
        view.setContentDescription(hint);
        view.setInputType(InputType.TYPE_CLASS_TEXT | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multiline) view.setMaxLines(4);
        else view.setSingleLine();
        parent.addView(view);
        return view;
    }

    static String preview(String destination, String next, String remaining) {
        destination = place(destination);
        next = place(next);
        if (destination == null || next == null || destination.equalsIgnoreCase(next)) return null;
        List<String> stops = new ArrayList<>(3);
        stops.add(next);
        for (String line : remaining.split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            String stop = place(line);
            if (stop == null || stops.size() == 3) return null;
            if (next.equalsIgnoreCase(stop)) return null;
            stops.add(stop);
        }
        String url = "https://www.google.com/maps/dir/?api=1&travelmode=driving&destination="
                + encode(destination) + "&waypoints=" + encode(String.join("|", stops));
        // Maps URLs retain the entered order and default to route preview without dir_action.
        return url.length() <= 2048 ? url : null;
    }

    static String destinationPreview(String destination) {
        return "https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=" + encode(destination);
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String sentPlace(String mapsUrl) {
        try {
            Uri uri = Uri.parse(mapsUrl);
            for (String key : new String[]{"destination", "query", "q"}) {
                List<String> values = uri.getQueryParameters(key);
                if (values.size() == 1 && place(values.get(0)) != null) return place(values.get(0));
            }
            List<String> path = uri.getPathSegments();
            int at = path.indexOf("place");
            if (at >= 0 && at + 1 < path.size()) {
                String name = place(path.get(at + 1).replace('+', ' '));
                return name == null || name.startsWith("@") || name.startsWith("data=") ? "" : name;
            }
        } catch (RuntimeException malformed) {
            // Leave complex sharing links for the driver to identify in the review.
        }
        return "";
    }

    private static String place(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 180 || trimmed.indexOf('|') >= 0
                || trimmed.contains("://")) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) return null;
        }
        return trimmed;
    }
}
