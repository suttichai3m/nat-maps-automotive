package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.BooleanSupplier;

/**
 * V5.5.6 (Claude): numeric keypad for rate and receipt fields, restyled as a quiet, luxury panel:
 * a large light amount, rounded keys with soft ripples, and one filled accent action. Behaviour is unchanged.
 */
final class NatReceiptKeypad {
    private NatReceiptKeypad() {}

    static void numericInput(EditText field){
        field.setSingleLine(true);
        field.setKeyListener(android.text.method.TextKeyListener.getInstance());
        field.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    }

    static void show(Activity activity, EditText field, BooleanSupplier allowed) {
        show(activity,field,allowed,"ยอดจ่ายจริง (บาท)",2,1_000_000);
    }

    static void show(Activity activity, EditText field, BooleanSupplier allowed,String title,int places,double max) {
        if (!allowed.getAsBoolean()) return;
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(field.getWindowToken(),0);

        boolean dark=(activity.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        Context c=activity;
        int panelColor=dark?0xff0c1117:0xfff6f8fa;
        int keyColor=dark?0xff161e27:0xffffffff;
        int keyEdge=dark?0x1affffff:0x14000000;
        int textColor=dark?0xfff2f6fa:0xff15202b;
        int mutedColor=dark?0xff8a9bab:0xff5b6b7a;
        int accent=dark?0xff8fc9ff:0xff0b6bcb;
        int accentInk=dark?0xff061320:0xffffffff;
        int errorColor=dark?0xffff8a80:0xffc62828;

        LinearLayout panel=new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(c,28),dp(c,24),dp(c,28),dp(c,24));
        panel.setBackground(rounded(panelColor,dp(c,28),dark?0x14ffffff:0x12000000));

        TextView head=new TextView(c);
        head.setText(title);
        head.setTextSize(13);
        head.setLetterSpacing(0.12f);
        head.setTextColor(mutedColor);
        panel.addView(head);

        LinearLayout amountRow=new LinearLayout(c);
        amountRow.setOrientation(LinearLayout.HORIZONTAL);
        amountRow.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        amountRow.setPadding(0,dp(c,14),0,dp(c,14));
        TextView currency=new TextView(c);
        currency.setText("฿");
        currency.setTextSize(26);
        currency.setTextColor(mutedColor);
        currency.setPadding(0,0,dp(c,8),dp(c,6));
        amountRow.addView(currency);
        TextView amount=new TextView(c);
        amount.setText(field.getText().toString());
        amount.setTextSize(56);
        amount.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        amount.setTextColor(textColor);
        amount.setSingleLine(true);
        amountRow.addView(amount);
        panel.addView(amountRow);

        View rule=new View(c);
        rule.setBackgroundColor(keyEdge);
        panel.addView(rule,new LinearLayout.LayoutParams(-1,dp(c,1)));

        TextView error=new TextView(c);
        error.setTextSize(13);
        error.setTextColor(errorColor);
        error.setGravity(Gravity.CENTER);
        error.setMinHeight(dp(c,22));
        panel.addView(error);

        GridLayout grid=new GridLayout(c);
        grid.setColumnCount(3);
        String[] keys={"1","2","3","4","5","6","7","8","9",".","0","⌫"};
        for(String key:keys){
            TextView k=new TextView(c);
            k.setText(key);
            k.setGravity(Gravity.CENTER);
            k.setTextSize("⌫".equals(key)?22:26);
            k.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
            k.setTextColor(textColor);
            k.setBackground(keyBackground(dp(c,16),keyColor,keyEdge,accent));
            GridLayout.LayoutParams lp=new GridLayout.LayoutParams();
            lp.width=dp(c,96);lp.height=dp(c,60);
            lp.setMargins(dp(c,5),dp(c,5),dp(c,5),dp(c,5));
            grid.addView(k,lp);
            k.setOnClickListener(v->{
                if(!allowed.getAsBoolean())return;
                String next=next(amount.getText().toString(),key,places);
                if(next==null)return;
                amount.setText(next);
                error.setText("");
            });
        }
        panel.addView(grid);

        LinearLayout actions=new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0,dp(c,10),0,0);
        TextView clear=new TextView(c);
        clear.setText("ล้าง");
        clear.setTextSize(16);
        clear.setGravity(Gravity.CENTER);
        clear.setTextColor(mutedColor);
        clear.setMinHeight(dp(c,56));
        clear.setBackground(keyBackground(dp(c,28),0x00000000,0x00000000,accent));
        actions.addView(clear,new LinearLayout.LayoutParams(0,dp(c,56),1));

        TextView save=new TextView(c);
        save.setText("บันทึก");
        save.setTextSize(16);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setGravity(Gravity.CENTER);
        save.setTextColor(accentInk);
        save.setMinHeight(dp(c,56));
        save.setBackground(rounded(accent,dp(c,28),0));
        LinearLayout.LayoutParams saveLp=new LinearLayout.LayoutParams(0,dp(c,56),1.4f);
        saveLp.setMargins(dp(c,8),0,0,0);
        actions.addView(save,saveLp);
        panel.addView(actions);

        AlertDialog dialog=new AlertDialog.Builder(activity).setView(panel).create();
        if(dialog.getWindow()!=null)dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));

        clear.setOnClickListener(v->{
            if(!allowed.getAsBoolean())return;
            amount.setText("");
            error.setText("");
        });
        save.setOnClickListener(v->{
            if(!allowed.getAsBoolean())return;
            try{
                String value=NatChargingAmount.normalize(amount.getText().toString(),places);
                if(!value.isEmpty()&&Double.parseDouble(value)>max)throw new IllegalArgumentException();
                field.setText(value);
                field.setSelection(field.length());
                dialog.dismiss();
            }catch(IllegalArgumentException invalid){
                error.setText("ตรวจตัวเลข");
            }
        });
        dialog.show();
    }

    /** Appends one key to the amount, returning null when the input is not a valid amount. */
    static String next(String current,String key,int places){
        if("⌫".equals(key))return current.isEmpty()?"":current.substring(0,current.length()-1);
        String prior=current;
        try{prior=NatChargingAmount.normalize(prior,places);}catch(IllegalArgumentException ignored){}
        String input=prior+key;
        if(input.startsWith("."))input="0"+input;
        return input.matches("[0-9]{1,7}(\\.[0-9]{0,"+places+"})?")?input:null;
    }

    private static int dp(Context c,int value){
        return Math.round(value*c.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable rounded(int color,int radius,int stroke){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if(stroke!=0)d.setStroke(2,stroke);
        return d;
    }

    private static RippleDrawable keyBackground(int radius,int color,int edge,int ripple){
        GradientDrawable face=rounded(color,radius,edge);
        return new RippleDrawable(android.content.res.ColorStateList.valueOf((ripple&0x00ffffff)|0x33000000),face,null);
    }
}
