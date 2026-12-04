package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.BooleanSupplier;

final class NatReceiptKeypad {
    private NatReceiptKeypad() {}

    static void show(Activity activity, EditText field, BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) return;
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(field.getWindowToken(),0);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        TextView amount = new TextView(activity);
        amount.setText(field.getText().toString());
        amount.setTextSize(30);
        amount.setGravity(Gravity.CENTER);
        panel.addView(amount);
        String[][] keys = {{"7","8","9"},{"4","5","6"},{"1","2","3"},{".","0","ลบ"},{"ล้าง"}};
        for (String[] row : keys) {
            LinearLayout group = new LinearLayout(activity);
            panel.addView(group);
            for (String key : row) {
                Button button = new Button(activity);
                button.setText(key);
                group.addView(button,new LinearLayout.LayoutParams(0,-2,1));
                button.setOnClickListener(v -> {
                    if (!allowed.getAsBoolean()) return;
                    String prior = amount.getText().toString();
                    String input = prior;
                    if ("ล้าง".equals(key)) input = "";
                    else if ("ลบ".equals(key)) input = prior.isEmpty() ? "" : prior.substring(0,prior.length()-1);
                    else {
                        try { prior = NatChargingAmount.normalize(prior,2); }
                        catch (IllegalArgumentException ignored) {}
                        input = prior + key;
                        if (input.startsWith(".")) input = "0" + input;
                        if (!input.matches("[0-9]{1,7}(\\.[0-9]{0,2})?")) return;
                    }
                    amount.setText(input);
                    amount.setError(null);
                });
            }
        }
        AlertDialog dialog = NatCockpitStyle.dialog(activity).setTitle("ยอดจ่ายจริง (บาท)")
                .setView(panel).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!allowed.getAsBoolean()) return;
            try {
                String value = NatChargingAmount.normalize(amount.getText().toString(),2);
                if (!value.isEmpty()) NatChargingPrice.cents("paid","","","","",value);
                field.setText(value);
                field.setSelection(field.length());
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) {
                amount.setError("ตรวจยอดจ่ายจริง");
            }
        }));
        dialog.show();
    }
}
