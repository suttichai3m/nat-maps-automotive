package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

final class NatChargingReceiptDialog {
    private final Activity activity;
    private final NatHistoryStore store;
    private final Runnable saved;

    NatChargingReceiptDialog(Activity activity, Runnable saved) {
        this.activity = activity;
        this.saved = saved;
        this.store = NatHistoryStore.get(activity);
    }

    void show() {
        if (!parked()) return;
        try {
            JSONArray sessions = store.charging(false);
            String[] labels = new String[sessions.length()];
            for (int i = 0; i < labels.length; i++) {
                JSONObject row = sessions.getJSONObject(i);
                JSONObject receipt = row.optJSONObject("receipt");
                labels[i] = DateFormat.getDateTimeInstance().format(new Date(row.getLong("end_ms")))
                    + " · " + (receipt == null ? "ยังไม่มีใบเสร็จ" : receipt.optString("station") + " · ฿"
                    + String.format(Locale.US, "%.2f", receipt.optLong("paid_cents") / 100.0));
            }
            if (labels.length == 0) {
                toast("บันทึกช่วงชาร์จก่อนเพิ่มค่าใช้จ่ายจริง");
                return;
            }
            new AlertDialog.Builder(activity).setTitle("เลือกช่วงชาร์จ")
                    .setItems(labels, (dialog, index) -> {
                        if (parked()) edit(sessions.optJSONObject(index));
                    }).setNegativeButton("ยกเลิก", null).show();
        } catch (Exception error) { toast("อ่านประวัติการชาร์จไม่ได้"); }
    }

    private void edit(JSONObject session) {
        JSONObject receipt = session.optJSONObject("receipt");
        if (receipt == null) receipt = new JSONObject();
        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(16 * activity.getResources().getDisplayMetrics().density);
        fields.setPadding(padding, 0, padding, padding);
        TextView evidence = new TextView(activity);
        evidence.setText(DateFormat.getDateTimeInstance().format(new Date(session.optLong("start_ms")))
                + " → " + DateFormat.getDateTimeInstance().format(new Date(session.optLong("end_ms")))
                + "\nSOC " + session.optString("start_soc", "—") + "% → " + session.optString("end_soc", "—")
                + "% · BMS " + session.optString("energy_kwh") + " kWh"
                + "\nค่าไฟประมาณเดิม ฿" + String.format(Locale.US, "%.2f",
                    session.optDouble("energy_kwh") * session.optDouble("rate")));
        fields.addView(evidence);
        String[] modes = {"per_kwh","paid","free"};
        Spinner mode = spinner(fields, new String[]{"ราคาต่อ kWh","ยอดจ่ายจริง","ชาร์จฟรี"});
        mode.setSelection("paid".equals(receipt.optString("mode")) ? 1 : "free".equals(receipt.optString("mode")) ? 2 : 0);
        EditText station = field(fields,"สถานี",receipt.optString("station"),false);
        EditText provider = field(fields,"ผู้ให้บริการ",receipt.optString("provider"),false);
        Spinner type = spinner(fields,new String[]{"ไม่ระบุ","AC","DC"});
        type.setSelection("AC".equals(receipt.optString("type")) ? 1 : "DC".equals(receipt.optString("type")) ? 2 : 0);
        EditText billed = field(fields,"kWh ตามใบเสร็จ",receipt.optString("billed",""),true);
        EditText rate = field(fields,"บาท/kWh (โหมดราคาต่อ kWh)",receipt.optString("price",""),true);
        EditText fees = field(fields,"ค่าบริการ (โหมดราคาต่อ kWh)",receipt.optString("fees",""),true);
        EditText discount = field(fields,"ส่วนลด (โหมดราคาต่อ kWh)",receipt.optString("discount",""),true);
        EditText total = field(fields,"ยอดจ่ายจริง (โหมดยอดจ่ายจริง)",
                "paid".equals(receipt.optString("mode")) ? String.format(Locale.US,"%.2f",receipt.optLong("paid_cents")/100.0) : "",true);
        EditText notes = field(fields,"หมายเหตุ",receipt.optString("notes"),false);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("ค่าใช้จ่ายชาร์จจริง")
                .setView(scroll).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!parked()) return;
            try {
                String selectedMode = modes[mode.getSelectedItemPosition()];
                String energy = input(billed);
                if (!energy.isEmpty() && (NatChargingPrice.decimal(energy).signum() <= 0
                        || NatChargingPrice.decimal(energy).doubleValue() > 1000)) throw new IllegalArgumentException();
                long paid = NatChargingPrice.cents(selectedMode,energy,input(rate),input(fees),input(discount),input(total));
                JSONObject row = new JSONObject().put("mode",selectedMode).put("paid_cents",paid)
                        .put("station",limited(station,120)).put("provider",limited(provider,120))
                        .put("type",type.getSelectedItemPosition()==0 ? "" : type.getSelectedItem())
                        .put("notes",limited(notes,400));
                if (!energy.isEmpty()) row.put("billed",energy);
                if ("per_kwh".equals(selectedMode)) {
                    row.put("price",input(rate)).put("fees",input(fees)).put("discount",input(discount));
                }
                if (!store.saveReceipt(session.getString("id"),row)) throw new IllegalStateException();
                NatCloudSync.schedule(activity);
                dialog.dismiss();
                saved.run();
            } catch (IllegalArgumentException invalid) {
                toast("ตรวจตัวเลขตามใบเสร็จและโหมดที่เลือก");
            } catch (Exception error) {
                toast("บันทึกค่าใช้จ่ายไม่ได้");
            }
        }));
        dialog.show();
        fields.post(new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing() || activity.isDestroyed()) return;
                NatV33Telemetry.request();
                fields.postDelayed(this,750);
            }
        });
    }

    private Spinner spinner(LinearLayout parent,String[] values) {
        Spinner spinner = new Spinner(activity);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,values);
        spinner.setAdapter(adapter);
        parent.addView(spinner);
        return spinner;
    }

    private EditText field(LinearLayout parent,String hint,String value,boolean number) {
        TextView label = new TextView(activity);
        label.setText(hint);
        parent.addView(label);
        EditText entry = new EditText(activity);
        entry.setContentDescription(hint);
        entry.setText(value);
        entry.setSingleLine(true);
        if (number) entry.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        parent.addView(entry);
        return entry;
    }

    private boolean parked() {
        if (NatCloudPairing.parked()) return true;
        NatV33Telemetry.request();
        toast("เข้าเกียร์ P และหยุดรถก่อนกรอกค่าใช้จ่าย");
        return false;
    }

    private static String input(EditText field) { return field.getText().toString().trim().replace(',','.'); }
    private static String limited(EditText field,int max) {
        String text = field.getText().toString().trim();
        if (text.length() > max) throw new IllegalArgumentException();
        return text;
    }
    private void toast(String text) { Toast.makeText(activity,text,Toast.LENGTH_SHORT).show(); }
}
