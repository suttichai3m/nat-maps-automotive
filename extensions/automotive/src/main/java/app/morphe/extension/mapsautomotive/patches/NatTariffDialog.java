package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

final class NatTariffDialog {
    static void show(Activity activity, Runnable saved) {
        if (!NatCloudPairing.parked()) {
            NatV33Telemetry.request();
            Toast.makeText(activity, "ต้องเข้าเกียร์ P และมีความเร็ว 0 ล่าสุดก่อนตั้งค่าไฟ", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView entry = new TextView(activity);
        entry.setTextSize(28);
        entry.setGravity(android.view.Gravity.CENTER);
        entry.setText(String.format(Locale.US, "%.2f", NatV33Telemetry.manualTariff(activity)));
        body.addView(entry);
        android.widget.CheckBox receiptRate=new android.widget.CheckBox(activity);
        receiptRate.setText("ใช้ราคาเฉลี่ยจากใบเสร็จสำหรับค่าเดินทางประมาณ");
        receiptRate.setChecked(NatV33Telemetry.useReceiptTariff(activity));
        body.addView(receiptRate);
        boolean[] replace = {true};
        for (String[] keys : new String[][]{
                {"4.00", "5.00", "6.00"}, {"7.00", "8.00", "9.00"},
                {"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "ลบ"},
                {"ล้าง", "กำหนดเอง", "คืนค่าเริ่มต้น"}}) {
            LinearLayout row = new LinearLayout(activity);
            body.addView(row);
            for (String key : keys) {
                Button button = new Button(activity);
                button.setText(key);
                row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
                button.setOnClickListener(view -> {
                    String value = entry.getText().toString();
                    entry.setError(null);
                    if (key.equals("ล้าง") || key.equals("กำหนดเอง")) entry.setText("");
                    else if (key.equals("คืนค่าเริ่มต้น")) entry.setText("7.00");
                    else if (key.length() == 4 && key.endsWith(".00")) entry.setText(key);
                    else if (key.equals("ลบ")) entry.setText(value.isEmpty() ? "" : value.substring(0, value.length() - 1));
                    else {
                        if (replace[0]) value = "";
                        String candidate = value + key;
                        if (candidate.matches("[0-9]{0,3}(\\.[0-9]{0,2})?")) entry.setText(candidate);
                    }
                    replace[0] = key.equals("คืนค่าเริ่มต้น") || (key.length() == 4 && key.endsWith(".00"));
                });
            }
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("ตั้งราคาค่าไฟ (บาท/kWh)")
                .setView(scroll).setNegativeButton("ยกเลิก", null).setPositiveButton("บันทึก", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!NatCloudPairing.parked()) {
                Toast.makeText(activity, "ยกเลิกการบันทึก เพราะสถานะจอดรถไม่พร้อม", Toast.LENGTH_LONG).show();
                dialog.dismiss();
                return;
            }
            double rate;
            try { rate = Double.parseDouble(entry.getText().toString()); }
            catch (NumberFormatException invalid) { rate = Double.NaN; }
            if (!(rate >= 0 && NatDailyMath.validRate(rate))) {
                entry.setError("กรอกราคา 0.00–100.00 บาท/kWh");
                return;
            }
            if(!NatV33Telemetry.saveTariff(activity,rate,receiptRate.isChecked())){
                entry.setError("บันทึกราคาค่าไฟไม่ได้");
                return;
            }
            NatCloudSync.schedule(activity);
            saved.run();
            dialog.dismiss();
        }));
        dialog.show();
        entry.post(new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                NatV33Telemetry.request();
                entry.postDelayed(this, 750);
            }
        });
    }
}
