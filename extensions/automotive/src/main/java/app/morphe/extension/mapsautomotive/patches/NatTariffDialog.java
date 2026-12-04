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
        boolean dark=ColorScheme.nightColors(activity);
        android.content.Context ui=NatCockpitStyle.dialogContext(activity);
        android.content.SharedPreferences presets=activity.getSharedPreferences("nat_tariff_presets",0);
        LinearLayout body = new LinearLayout(ui);
        int inset=NatCockpitStyle.dp(activity,12);
        body.setPadding(inset,inset,inset,inset);
        body.setBackgroundColor(NatCockpitStyle.surface(dark));
        body.setOrientation(LinearLayout.VERTICAL);
        TextView current=new TextView(ui);
        long updated=NatV33Telemetry.tariffUpdated(activity);
        String when=updated>0?android.text.format.DateFormat.getDateFormat(activity).format(new java.util.Date(updated))
            +" "+android.text.format.DateFormat.getTimeFormat(activity).format(new java.util.Date(updated)):"ค่าเริ่มต้น";
        current.setText(String.format(Locale.US,"Current rate · ฿%.2f / kWh\nTHB · Updated %s",NatV33Telemetry.tariff(activity),when));
        body.addView(current);
        TextView entry = new TextView(ui);
        entry.setTextSize(44);
        entry.setFontFeatureSettings("tnum");
        entry.setTextColor(NatCockpitStyle.accent(dark));
        entry.setGravity(android.view.Gravity.CENTER);
        entry.setText(String.format(Locale.US, "%.2f", NatV33Telemetry.manualTariff(activity)));
        body.addView(entry);
        android.widget.CheckBox receiptRate=new android.widget.CheckBox(ui);
        receiptRate.setText("ใช้ราคาเฉลี่ยจากใบเสร็จสำหรับค่าเดินทางประมาณ");
        receiptRate.setChecked(NatV33Telemetry.useReceiptTariff(activity));
        body.addView(receiptRate);
        TextView source = new TextView(ui);
        source.setText(sourceLabel(activity,receiptRate.isChecked()));
        body.addView(source);
        receiptRate.setOnCheckedChangeListener((button,selected)->source.setText(sourceLabel(activity,selected)));
        boolean[] replace = {true};
        LinearLayout quick=new LinearLayout(ui);body.addView(quick);
        for(int rate=4;rate<=10;rate++){
            final String value=String.format(Locale.US,"%.2f",(double)rate);
            Button shortcut=new Button(ui);shortcut.setText("฿"+rate);shortcut.setMinWidth(0);shortcut.setMinimumWidth(0);
            shortcut.setPadding(0,0,0,0);
            quick.addView(shortcut,new LinearLayout.LayoutParams(0,-2,1));
            shortcut.setOnClickListener(v->{entry.setText(value);entry.setError(null);receiptRate.setChecked(false);replace[0]=true;});
        }
        LinearLayout presetRow=new LinearLayout(ui);
        body.addView(presetRow);
        String[] defaults={"6.50","7.00","7.50"};
        for(int i=0;i<defaults.length;i++){
            String slot="preset_"+i;
            Button preset=new Button(ui);
            preset.setAllCaps(false);
            preset.setText(presets.getString(slot,defaults[i]));
            NatCockpitStyle.action(preset,dark,true);
            LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(0,-2,1);
            bounds.setMargins(2,2,2,2);
            presetRow.addView(preset,bounds);
            preset.setOnClickListener(v->{entry.setText(preset.getText());entry.setError(null);replace[0]=true;});
            preset.setOnLongClickListener(v->{
                if(!parked(activity)){Toast.makeText(activity,blockedReason(),Toast.LENGTH_SHORT).show();return true;}
                double value=NatDailyMath.tariffInput(entry.getText().toString());
                if(!Double.isFinite(value)){entry.setError("กรอกราคาที่ต้องการบันทึกเป็นราคาโปรด");return true;}
                String label=String.format(Locale.US,"%.2f",value);
                presets.edit().putString(slot,label).apply();
                preset.setText(label);
                Toast.makeText(activity,"บันทึกราคาโปรด "+label,Toast.LENGTH_SHORT).show();
                return true;
            });
        }
        TextView presetHint=new TextView(ui);
        presetHint.setText("กดค้างที่ปุ่มราคาโปรดเพื่อบันทึกตัวเลขด้านบน");
        presetHint.setTextColor(NatCockpitStyle.secondary(dark));
        body.addView(presetHint);
        for (String[] keys : new String[][]{
                {"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {".", "0", "ลบ"},
                {"ล้าง", "คืนค่าเริ่มต้น"}}) {
            LinearLayout row = new LinearLayout(ui);
            body.addView(row);
            for (String key : keys) {
                Button button = new Button(ui);
                button.setText(key);
                button.setTextSize(20);
                button.setAllCaps(false);
                NatCockpitStyle.action(button,dark,false);
                button.setMinHeight(Math.round(52 * activity.getResources().getDisplayMetrics().density));
                LinearLayout.LayoutParams keyBounds=new LinearLayout.LayoutParams(0,-2,1);
                keyBounds.setMargins(2,2,2,2);
                row.addView(button,keyBounds);
                button.setOnClickListener(view -> {
                    String value = entry.getText().toString();
                    entry.setError(null);
                    if (key.equals("ล้าง")) entry.setText("");
                    else if (key.equals("คืนค่าเริ่มต้น")) {entry.setText("7.00");receiptRate.setChecked(false);}
                    else if (key.equals("ลบ")) entry.setText(value.isEmpty() ? "" : value.substring(0, value.length() - 1));
                    else {
                        if (replace[0]) value = "";
                        String candidate = value + key;
                        if (candidate.matches("[0-9]{0,3}(\\.[0-9]{0,2})?")) entry.setText(candidate);
                    }
                    replace[0] = key.equals("คืนค่าเริ่มต้น");
                });
            }
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(ui);
        scroll.addView(body);
        AlertDialog dialog = NatCockpitStyle.dialog(activity).setTitle("Electricity Rate Settings")
                .setView(scroll).setNegativeButton("ยกเลิก", null).setPositiveButton("บันทึก", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!parked(activity)) {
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
                if(NatHistoryScreen.moving()) {
                    dialog.dismiss();
                    return;
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(parked(activity));
                entry.postDelayed(this, 500);
            }
        });
    }
    static boolean parked(Activity activity) {
        return NatUiInteraction.canEdit(activity);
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
        return "ยังยืนยันว่ารถหยุดไม่ได้ หรือระบบรถจำกัดการแก้ไข";
    }

}
