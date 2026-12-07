package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

final class NatCockpitUi {
    private NatCockpitUi(){}
    static final String[] LABELS={"EV Map","Stations","Smart EV","Favorites","Snow","Overdrive",
            "Diagnostic Show","Layout","Day / Night","Settings"};
    static final String[] ICONS={"◈","ϟ","◆","☆","❄","↗","◉","▥","☀","⚙"};
    private static final String DEFAULT_DOCK="0123456789";
    static SharedPreferences prefs(Activity a){return a.getSharedPreferences("nat_cockpit_v53",0);}
    static String dock(Activity a){
        String saved=prefs(a).getString("dock",DEFAULT_DOCK);
        LinkedHashSet<Character> ids=new LinkedHashSet<>();
        for(char id:saved.toCharArray())if(DEFAULT_DOCK.indexOf(id)>=0)ids.add(id);
        StringBuilder out=new StringBuilder();ids.forEach(out::append);return out.toString();
    }
    private static String dockValue(List<Character> order,LinkedHashSet<Character> enabled){
        StringBuilder value=new StringBuilder();
        for(char id:order)if(enabled.contains(id))value.append(id);
        return value.toString();
    }

    static void dockEditor(Activity a,Runnable applied){
        SharedPreferences settings=prefs(a);
        String stored=settings.getString("dock_draft",dock(a));
        List<Character> order=new ArrayList<>();
        for(char id:(stored+DEFAULT_DOCK).toCharArray())if(!order.contains(id))order.add(id);
        LinkedHashSet<Character> enabled=new LinkedHashSet<>();
        for(char id:stored.toCharArray())enabled.add(id);
        LinearLayout rows=column(a);
        ScrollView scroll=new ScrollView(a);scroll.addView(rows);
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Customize Bottom Dock").setView(scroll)
                .setNeutralButton("ค่าเดิม",null).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        Runnable draft=()->settings.edit().putString("dock_draft",dockValue(order,enabled)).apply();
        dialog.setOnCancelListener(d->settings.edit().remove("dock_draft").apply()); // V5.5.5: back = cancel
        Runnable[] draw=new Runnable[1];
        draw[0]=()->{
            rows.removeAllViews();
            for(int i=0;i<order.size();i++){
                int index=i;char id=order.get(index);
                LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);rows.addView(row);
                CheckBox box=new CheckBox(a);box.setText(ICONS[id-'0']+"  "+LABELS[id-'0']);box.setChecked(enabled.contains(id));
                row.addView(box,new LinearLayout.LayoutParams(0,-2,1));
                box.setOnCheckedChangeListener((v,on)->{if(on)enabled.add(id);else enabled.remove(id);draft.run();});
                Button up=new Button(a);up.setText("↑");up.setContentDescription("ย้าย "+LABELS[id-'0']+" ขึ้น");
                up.setEnabled(index>0);row.addView(up);
                up.setOnClickListener(v->{java.util.Collections.swap(order,index,index-1);draft.run();draw[0].run();});
            }
        };
        draw[0].run();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            if(!allowed(a))return;
            order.clear();enabled.clear();
            for(char id:DEFAULT_DOCK.toCharArray()){order.add(id);enabled.add(id);}
            draft.run();draw[0].run();
        });
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
            settings.edit().remove("dock_draft").apply();dialog.dismiss();
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!allowed(a))return;
            String value=dockValue(order,enabled);
            if(save(a,"dock",value)){
                settings.edit().remove("dock_draft").apply();dialog.dismiss();applied.run();
                Toast.makeText(a,"บันทึกแล้ว",Toast.LENGTH_SHORT).show();
            }
        });
        NatUiInteraction.protectEditor(a,dialog,rows);
    }
    static void selectPanel(Activity a,char selected,Consumer<Character> use){
        char[] ids={'N','D','C'};
        NatCockpitStyle.dialog(a).setTitle("แผงข้อมูล")
                .setSingleChoiceItems(new String[]{"Navigation","BYD Dashboard","BYD Control"},
                    selected=='N'?0:selected=='D'?1:2,(dialog,i)->{dialog.dismiss();use.accept(ids[i]);})
                .setNegativeButton("ยกเลิก",null).show();
    }
    static void panelMenu(Activity a,char panel,Consumer<Character> use){
        char[] ids={'N','D','C','X'};
        NatCockpitStyle.dialog(a).setTitle("แผงข้อมูล")
                .setSingleChoiceItems(new String[]{"Navigation","BYD Dashboard","BYD Control","ซ่อนแผงนี้"},
                        panel=='N'?0:panel=='D'?1:2,(dialog,i)->{dialog.dismiss();use.accept(ids[i]);})
                .setNegativeButton("ยกเลิก",null).show();
    }
    static void layoutEditor(Activity a,NatCockpitLayout current,Consumer<NatCockpitLayout> save){
        LinearLayout body=column(a);
        StringBuilder order=new StringBuilder(current.order);
        Spinner modes=spinner(a,new String[]{"Full Map · 100%","Dual · 80:20","Triple · 60:20:20"});
        modes.setSelection(order.length()-1);body.addView(modes);
        LinearLayout slots=column(a);body.addView(slots);
        Runnable[] draw=new Runnable[1];
        draw[0]=()->{
            slots.removeAllViews();
            for(int i=0;i<order.length();i++){
                int index=i;char id=order.charAt(i);
                LinearLayout r=new LinearLayout(a);slots.addView(r);
                Button item=new Button(a);
                item.setText(index+1+"  "+(id=='M'?"Map":id=='N'?"Navigation":id=='D'?"BYD Dashboard":"BYD Control"));
                r.addView(item,new LinearLayout.LayoutParams(0,-2,1));
                item.setEnabled(id!='M');
                item.setOnClickListener(v->selectPanel(a,id,next->{
                    String value=NatCockpitLayout.parse(order.toString()).replace(id,next).order;
                    order.replace(0,order.length(),value);draw[0].run();
                }));
                Button move=new Button(a);move.setText("←");move.setEnabled(index>0);r.addView(move);
                move.setOnClickListener(v->{char left=order.charAt(index-1);order.setCharAt(index-1,id);order.setCharAt(index,left);draw[0].run();});
            }
        };
        modes.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,android.view.View view,int i,long id){
                while(order.length()>i+1){
                    int last=order.length()-1;
                    order.deleteCharAt(order.charAt(last)=='M'?last-1:last);
                }
                for(char panel:new char[]{'D','N','C'})
                    if(order.length()<i+1&&order.indexOf(String.valueOf(panel))<0)order.append(panel);
                draw[0].run();
            }
        });draw[0].run();
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Screen Layout").setView(body)
                .setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",(d,w)->save.accept(NatCockpitLayout.parse(order.toString()))).create();
        dialog.show();
    }
    static int transparency(Activity a,boolean dark){
        return Math.max(0,Math.min(90,prefs(a).getInt("transparency",dark?70:50)));
    }
    static int panelColor(Activity a,boolean dark){
        // Blend the panel and the stable cockpit underlay; never alpha the children.
        float background=transparency(a,dark)/100f;
        int base=dark?0xff111820:0xffe9edf0, tint=dark?0xff465564:Color.WHITE;
        return Color.rgb(Math.round(Color.red(base)*background+Color.red(tint)*(1-background)),
                Math.round(Color.green(base)*background+Color.green(tint)*(1-background)),
                Math.round(Color.blue(base)*background+Color.blue(tint)*(1-background)));
    }
    static void transparencyEditor(Activity a,Runnable refresh){
        NatUiInteraction.whenEditable(a,()->openTransparency(a,refresh));
    }
    private static void openTransparency(Activity a,Runnable refresh){
        LinearLayout box=column(a);SeekBar bar=new SeekBar(a);bar.setMax(90);boolean dark=ColorScheme.nightColors(a);bar.setProgress(transparency(a,dark));box.addView(bar);
        TextView label=new TextView(a);label.setText(bar.getProgress()+"%");box.addView(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){label.setText(n+"%");}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Transparency").setView(box)
                .setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!allowed(a))return;
            int value=bar.getProgress();
            if(prefs(a).edit().putInt("transparency",value).commit()&&transparency(a,dark)==value){
                dialog.dismiss();refresh.run();
            }else saveFailed(a);
        });
        NatUiInteraction.protectEditor(a,dialog,box);
    }
    static void energy(Activity a,Runnable applied){
        NatUiInteraction.whenEditable(a,()->openEnergy(a,applied));
    }
    private static void openEnergy(Activity a,Runnable applied){
        LinearLayout box=column(a);
        EditText[] fields=new EditText[3];String[] labels={"Home","Public AC","Public DC"};
        for(int i=0;i<fields.length;i++){
            TextView title=new TextView(a);title.setText(labels[i]+" · THB/kWh");box.addView(title);
            EditText edit=fields[i]=new EditText(a);NatReceiptKeypad.numericInput(edit);
            edit.setText(prefs(a).getString("tariff_"+i,String.format(java.util.Locale.US,"%.2f",NatV33Telemetry.manualTariff(a))));box.addView(edit);
            // V5.5.5 SI (Claude): DiLink often shows no soft keyboard for this field; open NAT's numeric keypad.
            String keypadTitle=labels[i]+" · บาท/kWh";
            edit.setFocusable(false);edit.setCursorVisible(false);
            edit.setOnClickListener(v->NatReceiptKeypad.show(a,edit,()->NatUiInteraction.canEdit(a),keypadTitle,2,100));
        }
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Charging rate profiles").setView(box)
                .setNeutralButton("อัตราหลัก",(d,w)->a.getWindow().getDecorView().post(()->NatTariffDialog.show(a,applied)))
                .setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!allowed(a))return;
            SharedPreferences.Editor edit=prefs(a).edit();
            for(int i=0;i<fields.length;i++){
                double value=NatDailyMath.tariffInput(fields[i].getText().toString());
                if(!Double.isFinite(value)){fields[i].setError("0.00–100.00");return;}
                edit.putString("tariff_"+i,String.format(java.util.Locale.US,"%.2f",value));
            }
            if(edit.commit()){dialog.dismiss();applied.run();}
            else saveFailed(a);
        });
        NatUiInteraction.protectEditor(a,dialog,box);
    }
    static boolean allowed(Activity a){
        if(NatUiInteraction.canEdit(a))return true;
        Toast.makeText(a,NatUiInteraction.reason(),Toast.LENGTH_LONG).show();return false;
    }
    static boolean save(Activity a,String key,String value){
        if(prefs(a).edit().putString(key,value).commit()&&value.equals(prefs(a).getString(key,null)))return true;
        saveFailed(a);return false;
    }
    private static void saveFailed(Activity a){
        Toast.makeText(a,"บันทึกการตั้งค่าไม่ได้",Toast.LENGTH_LONG).show();
    }
    private static LinearLayout column(Activity a){
        LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.VERTICAL);
        int inset=NatCockpitStyle.dp(a,12);v.setPadding(inset,0,inset,inset);return v;
    }
    private static Spinner spinner(Activity a,String[] values){
        Spinner s=new Spinner(a);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(adapter);return s;
    }
}
