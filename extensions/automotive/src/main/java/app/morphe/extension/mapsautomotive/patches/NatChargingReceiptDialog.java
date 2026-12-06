package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.WindowManager;
import android.widget.Button;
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
        if(activity.isFinishing()||activity.isDestroyed())return;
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
            NatCockpitStyle.dialog(activity).setTitle("เลือกช่วงชาร์จ")
                    .setItems(labels, (dialog, index) -> {
                        JSONObject session = sessions.optJSONObject(index);
                        if(session!=null)NatUiInteraction.whenEditable(activity,()->edit(session));
                    }).setNegativeButton("ยกเลิก", null).show();
        } catch (Exception error) { toast("อ่านประวัติการชาร์จไม่ได้"); }
    }

    static void showHistory(Activity a){
        if(a.isFinishing()||a.isDestroyed())return;
        TextView text=new TextView(a);
        int inset=NatCockpitStyle.dp(a,16);
        text.setPadding(inset,0,inset,inset);
        text.setText(NatV36Daily.receiptSummary(a)+"\n\n"+NatV36Daily.history(a));
        ScrollView scroll=new ScrollView(a);scroll.addView(text);
        NatCockpitStyle.dialog(a).setTitle("Charging History").setView(scroll)
                .setNeutralButton("แก้ไขค่าใช้จ่าย",(d,w)->a.getWindow().getDecorView().post(
                    ()->new NatChargingReceiptDialog(a,()->showHistory(a)).show()))
                .setPositiveButton("ปิด",null).show();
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
                + "\nระยะเวลาชาร์จ " + NatV36Daily.duration(
                    Math.max(0, session.optLong("end_ms") - session.optLong("start_ms")))
                + "\nค่าไฟประมาณเดิม ฿" + String.format(Locale.US, "%.2f",
                    session.optDouble("energy_kwh") * session.optDouble("rate")));
        fields.addView(evidence);
        String[] modes = {"per_kwh","paid","free"};
        Spinner mode = spinner(fields, new String[]{"ราคาต่อ kWh","ยอดจ่ายจริง","ชาร์จฟรี"});
        mode.setSelection("free".equals(receipt.optString("mode")) ? 2 : "per_kwh".equals(receipt.optString("mode")) ? 0 : 1);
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
        total.setOnFocusChangeListener((view, focused) -> {
            if (focused) mode.setSelection(1);
        });
        TextView actualRate = new TextView(activity);
        fields.addView(actualRate);
        Runnable refreshRate = () -> {
            String price = null;
            try {
                String energy = input(billed,3);
                price = NatChargingAmount.rate(payment(modes[mode.getSelectedItemPosition()],
                    energy,rate,fees,discount,total),energy);
            } catch (IllegalArgumentException ignored) {}
            actualRate.setText("ค่าไฟที่จ่ายจริง " + (price == null ? "—" : "฿" + price + "/kWh"));
        };
        Button keypad = new Button(activity);
        keypad.setText("แป้นตัวเลขสำหรับยอดจ่ายจริง");
        keypad.setOnClickListener(v -> {
            if (canEdit()) {
                mode.setSelection(1);
                NatReceiptKeypad.show(activity,total,this::canEdit);
            }
        });
        fields.addView(keypad);
        Button energyKeypad=new Button(activity);
        energyKeypad.setText("แป้นตัวเลขสำหรับ kWh");
        energyKeypad.setOnClickListener(v->{
            if(canEdit())NatReceiptKeypad.show(activity,billed,this::canEdit,"พลังงานตามใบเสร็จ (kWh)",3,1000);
        });
        fields.addView(energyKeypad);
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { refreshRate.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        };
        for (EditText amount : new EditText[]{billed,rate,fees,discount,total}) amount.addTextChangedListener(watcher);
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int i,long id) { refreshRate.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
        EditText notes = field(fields,"หมายเหตุ",receipt.optString("notes"),false);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(fields);
        AlertDialog dialog = NatCockpitStyle.dialog(activity).setTitle("ค่าใช้จ่ายชาร์จจริง")
                .setView(scroll).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!canEdit()) return;
            try {
                String selectedMode = modes[mode.getSelectedItemPosition()];
                String energy = input(billed,3);
                if (!energy.isEmpty() && (NatChargingPrice.decimal(energy).signum() <= 0
                        || NatChargingPrice.decimal(energy).doubleValue() > 1000)) throw new IllegalArgumentException();
                if ("paid".equals(selectedMode) && (energy.isEmpty() || limited(station,120).isEmpty())) {
                    toast("กรอกสถานีและ kWh ตามใบเสร็จก่อนบันทึกยอดจ่ายจริง");
                    return;
                }
                long paid = payment(selectedMode,energy,rate,fees,discount,total);
                JSONObject row = new JSONObject().put("mode",selectedMode).put("paid_cents",paid)
                        .put("station",limited(station,120)).put("provider",limited(provider,120))
                        .put("type",type.getSelectedItemPosition()==0 ? "" : type.getSelectedItem())
                        .put("notes",limited(notes,400));
                if (!energy.isEmpty()) row.put("billed",energy);
                if ("per_kwh".equals(selectedMode)) {
                    row.put("price",input(rate,3)).put("fees",input(fees,2)).put("discount",input(discount,2));
                }
                if (!store.saveReceipt(session.getString("id"),row)) throw new IllegalStateException();
            } catch (IllegalArgumentException invalid) {
                toast("ตรวจตัวเลขตามใบเสร็จและโหมดที่เลือก");
                return;
            } catch (Exception error) {
                toast("บันทึกค่าใช้จ่ายไม่ได้");
                return;
            }
            dialog.dismiss();
            saved.run();
            NatCloudSync.schedule(activity);
        }));
        fields.setFocusableInTouchMode(true);
        fields.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                    | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
        NatUiInteraction.protectEditor(activity,dialog,fields);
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
        entry.setSingleLine(true);
        if (number) {
            // Keep the numeric IME without installing a DigitsKeyListener that can mute pasted separators.
            NatReceiptKeypad.numericInput(entry);
        }
        entry.setText(value);
        parent.addView(entry);
        return entry;
    }

    private boolean canEdit() {
        if (NatUiInteraction.canEdit(activity)) return true;
        toast(NatUiInteraction.reason());
        return false;
    }

    private static String input(EditText field,int places) { return NatChargingAmount.normalize(field.getText().toString(),places); }
    private static long payment(String mode,String energy,EditText rate,EditText fees,EditText discount,EditText total) {
        if ("free".equals(mode)) return 0;
        if ("paid".equals(mode)) return NatChargingPrice.cents(mode,energy,"","","",input(total,2));
        return NatChargingPrice.cents(mode,energy,input(rate,3),input(fees,2),input(discount,2),"");
    }
    private static String limited(EditText field,int max) {
        String text = field.getText().toString().trim();
        if (text.length() > max) throw new IllegalArgumentException();
        return text;
    }
    private void toast(String text) { Toast.makeText(activity,text,Toast.LENGTH_SHORT).show(); }
}
