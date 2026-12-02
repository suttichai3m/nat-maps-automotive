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
        NatReadOnlyVehicle.retryGearRead();
        NatV33Telemetry.request();
        awaitParked(activity,saved,8);
    }

    private static void awaitParked(Activity activity,Runnable saved,int tries) {
        if(activity.isDestroyed()||activity.isFinishing())return;
        if(activity.hasWindowFocus()&&parked(activity)){open(activity,saved);return;}
        if(tries>0&&!NatHistoryScreen.moving()){
            NatV33Telemetry.request();
            activity.getWindow().getDecorView().postDelayed(()->awaitParked(activity,saved,tries-1),250);
            return;
        }
        Toast.makeText(activity,blockedReason(),Toast.LENGTH_LONG).show();
    }

    private static void open(Activity activity,Runnable saved) {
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
        TextView source = new TextView(activity);
        source.setText(sourceLabel(activity,receiptRate.isChecked()));
        body.addView(source);
        receiptRate.setOnCheckedChangeListener((button,selected)->source.setText(sourceLabel(activity,selected)));
        boolean[] replace = {true};
        for (String[] keys : new String[][]{
                {"6.50", "7.00", "7.50"},
                {"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "ลบ"},
                {"ล้าง", "คืนค่าเริ่มต้น"}}) {
            LinearLayout row = new LinearLayout(activity);
            body.addView(row);
            for (String key : keys) {
                Button button = new Button(activity);
                button.setText(key);
                button.setTextSize(19);
                button.setMinHeight(Math.round(52 * activity.getResources().getDisplayMetrics().density));
                row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
                button.setOnClickListener(view -> {
                    String value = entry.getText().toString();
                    entry.setError(null);
                    if (key.equals("ล้าง")) entry.setText("");
                    else if (key.equals("คืนค่าเริ่มต้น")) entry.setText("7.00");
                    else if (key.length() == 4 && key.charAt(1) == '.') entry.setText(key);
                    else if (key.equals("ลบ")) entry.setText(value.isEmpty() ? "" : value.substring(0, value.length() - 1));
                    else {
                        if (replace[0]) value = "";
                        String candidate = value + key;
                        if (candidate.matches("[0-9]{0,3}(\\.[0-9]{0,2})?")) entry.setText(candidate);
                    }
                    replace[0] = key.equals("คืนค่าเริ่มต้น") || (key.length() == 4 && key.charAt(1) == '.');
                });
            }
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("ตั้งราคาค่าไฟ (บาท/kWh)")
                .setView(scroll).setNegativeButton("ยกเลิก", null).setPositiveButton("บันทึก", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!parked(activity)) {
                NatReadOnlyVehicle.retryGearRead();
                Toast.makeText(activity, blockedReason(), Toast.LENGTH_LONG).show();
                NatV33Telemetry.request();
                return;
            }
            double rate=NatDailyMath.tariffInput(entry.getText().toString());
            if(!Double.isFinite(rate)){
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
                NatV33Telemetry.Fast speed=NatV33Telemetry.fast();
                String gear=NatReadOnlyVehicle.freshGear();
                if(NatHistoryScreen.moving() || (speed!=null && Double.isFinite(speed.speed) && speed.speed>0)
                        || (!"—".equals(gear) && !"P".equals(gear))) {
                    dialog.dismiss();
                    return;
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(parked(activity));
                entry.postDelayed(this, 500);
            }
        });
    }
    static boolean parked(Activity activity) {
        // Fast gear and speed are sampled on the same worker cadence.
        return !activity.isDestroyed()&&!activity.isFinishing()&&!NatHistoryScreen.moving()
                &&NatSplitScreen.parkedForZoom();
    }

    static String sourceLabel(Activity activity,boolean selected) {
        if(!selected)return "แหล่งราคา: กำหนดเอง";
        double average=NatHistoryStore.get(activity).receiptRate();
        return Double.isFinite(average)&&average>=0&&average<=100
                ? String.format(Locale.US,"แหล่งราคา: ค่าเฉลี่ยใบเสร็จ %.2f บาท/kWh",average)
                : "แหล่งราคา: กำหนดเองชั่วคราว · ยังไม่มีค่าเฉลี่ยใบเสร็จที่ใช้ได้";
    }

    private static String blockedReason(){
        if(NatHistoryScreen.moving())return "แก้ราคาค่าไฟไม่ได้ขณะรถเคลื่อนที่";
        if(!"P".equals(NatReadOnlyVehicle.freshGear()))return "ยังยืนยันเกียร์ P ไม่ได้ · เข้าเกียร์ P แล้วลองอีกครั้ง";
        return "ยังยืนยันความเร็ว 0 ล่าสุดไม่ได้ · รอข้อมูลรถแล้วลองอีกครั้ง";
    }

}
