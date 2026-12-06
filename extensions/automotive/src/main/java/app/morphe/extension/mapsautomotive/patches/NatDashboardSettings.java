package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.DragEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.TextView;

final class NatDashboardSettings {
    private static String lastSave="Not attempted";
    static String lastSaveResult(){return lastSave;}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("nat_signature_dashboard_v51",0);}
    static NatDashboardModel load(Context c){
        SharedPreferences p=prefs(c);
        NatDashboardModel m=new NatDashboardModel();
        m.preset=Math.max(0,Math.min(5,p.getInt("preset",0)));
        if(p.contains("enabled")){
            m.restore(p.getString("order",""),p.getString("enabled",""));
            if(p.getInt("schema",1)<2)m.migratePinnedBatteries();
        }
        m.large=p.getBoolean("large",false);m.header=p.getBoolean("header",true);
        m.batteryArt=p.getBoolean("battery_art",true);return m;
    }
    static boolean header(Context c){return prefs(c).getBoolean("header",true);}
    private static SharedPreferences.Editor fields(SharedPreferences.Editor editor,String key,NatDashboardModel m){
        return editor.putString(key+"order",m.packedOrder()).putString(key+"enabled",m.packedEnabled())
            .putInt(key+"preset",m.preset).putBoolean(key+"large",m.large).putBoolean(key+"header",m.header)
            .putInt(key+"schema",2).putBoolean(key+"battery_art",m.batteryArt);
    }
    private static boolean save(Context c,NatDashboardModel m){
        SharedPreferences p=prefs(c);
        NatDashboardModel previous=load(c);
        String oldOrder=p.getString("preset_order_"+m.preset,null),oldItems=p.getString("preset_items_"+m.preset,null);
        SharedPreferences.Editor edit=fields(p.edit(),"",m);
        if(m.preset<5)edit.putString("preset_order_"+m.preset,m.packedOrder()).putString("preset_items_"+m.preset,m.packedEnabled());
        boolean written=edit.remove("draft_enabled").commit();
        NatDashboardModel check=load(c);
        boolean same=check.packedOrder().equals(m.packedOrder())&&check.packedEnabled().equals(m.packedEnabled())
                &&check.preset==m.preset&&check.large==m.large&&check.header==m.header&&check.batteryArt==m.batteryArt
                &&(m.preset>=5||m.packedOrder().equals(p.getString("preset_order_"+m.preset,null))
                           &&m.packedEnabled().equals(p.getString("preset_items_"+m.preset,null)));
        if(written&&same){lastSave="Saved and verified";return true;}
        SharedPreferences.Editor rollback=fields(p.edit(),"",previous);
        if(m.preset<5)rollback.putString("preset_order_"+m.preset,oldOrder).putString("preset_items_"+m.preset,oldItems);
        lastSave=fields(rollback,"draft_",m).commit()?"Save failed; draft retained":"Save and draft write failed";
        return false;
    }
    private static void event(String name){ReportLog.i("NAT Dashboard",name);}
    private static void draft(Context c,NatDashboardModel m){fields(prefs(c).edit(),"draft_",m).apply();}
    static void show(Activity a,Runnable applied){
        NatUiInteraction.whenEditable(a,()->open(a,applied));
    }
    private static void open(Activity a,Runnable applied){
        NatDashboardModel m=load(a);
        SharedPreferences preferences=prefs(a);
        if(preferences.contains("draft_enabled")){
            m.restore(preferences.getString("draft_order",""),preferences.getString("draft_enabled",""));
            m.preset=preferences.getInt("draft_preset",5);m.large=preferences.getBoolean("draft_large",false);
            m.header=preferences.getBoolean("draft_header",true);
            m.batteryArt=preferences.getBoolean("draft_battery_art",true);
            if(preferences.getInt("draft_schema",1)<2)m.migratePinnedBatteries();
            event("SETTINGS_RESTORED");
        }
        LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);
        int pad=NatCockpitStyle.dp(a,12);content.setPadding(pad,0,pad,0);
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Customize Vehicle Dashboard").setView(scroll)
            .setNegativeButton("Cancel",(d,w)->preferences.edit().remove("draft_enabled").apply()).setPositiveButton("Save & Apply",null).create();
        dialog.setOnCancelListener(d->preferences.edit().remove("draft_enabled").apply());
        Runnable[] redraw=new Runnable[1];
        redraw[0]=()->{
            int position=scroll.getScrollY();
            content.removeAllViews();
            LinearLayout controls=new LinearLayout(a);content.addView(controls);
            Spinner presets=new Spinner(a);
            ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,NatDashboardModel.PRESETS);
            presets.setAdapter(adapter);presets.setSelection(m.preset);
            controls.addView(presets,new LinearLayout.LayoutParams(0,-2,1));
            button(controls,"Apply",()->{
                m.preset=presets.getSelectedItemPosition();
                if(m.preset<5){
                    SharedPreferences p=prefs(a);m.apply(m.preset);
                    if(p.contains("preset_items_"+m.preset))m.restore(p.getString("preset_order_"+m.preset,""),p.getString("preset_items_"+m.preset,""));
                }
                draft(a,m);redraw[0].run();
            });
            LinearLayout tools=new LinearLayout(a);content.addView(tools);
            button(tools,"Show All",()->{m.apply(4);draft(a,m);redraw[0].run();});
            button(tools,"Hide All",()->{m.enabled.clear();m.preset=5;draft(a,m);redraw[0].run();});
            button(tools,"Reset Default",()->{m.apply(0);m.large=false;m.header=true;m.batteryArt=true;draft(a,m);redraw[0].run();});
            checkbox(content,"Large display",m.large,b->{m.large=b;draft(a,m);});
            checkbox(content,"Battery artwork in large-number view",m.batteryArt,b->{m.batteryArt=b;draft(a,m);});
            TextView preview=new TextView(a);content.addView(preview);showPreview(preview,m);
            checkbox(content,"Show Current Battery in top bar",m.header,b->{m.header=b;draft(a,m);});
            for(int i=0;i<NatDashboardModel.GROUPS.length;i++){
                final int group=i;
                boolean all=true;for(NatDashboardModel.Item item:NatDashboardModel.ITEMS)if(item.group==group&&!m.enabled.contains(item.id))all=false;
                checkbox(content,"Group · "+NatDashboardModel.GROUPS[i],all,b->{m.group(group,b);draft(a,m);redraw[0].run();});
            }
            for(String id:m.order){
                NatDashboardModel.Item item=NatDashboardModel.item(id);
                LinearLayout line=new LinearLayout(a);content.addView(line);
                CheckBox box=checkbox(line,item.label,m.enabled.contains(id),b->{m.visible(id,b);draft(a,m);showPreview(preview,m);});
                box.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                int positionInOrder=m.order.indexOf(id);
                Button up=button(line,"↑",()->{m.moveBy(id,-1);draft(a,m);redraw[0].run();});
                up.setContentDescription("Move up "+item.label);up.setEnabled(positionInOrder>0);
                Button down=button(line,"↓",()->{m.moveBy(id,1);draft(a,m);redraw[0].run();});
                down.setContentDescription("Move down "+item.label);down.setEnabled(positionInOrder<m.order.size()-1);
                Button handle=button(line,"↕",()->{});
                handle.setEnabled(true);handle.setContentDescription("Drag "+item.label);
                handle.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("nat-metric",id),new View.DragShadowBuilder(v),id,0));
                line.setOnDragListener((v,event)->{
                    if(!(event.getLocalState() instanceof String))return false;
                    if(event.getAction()==DragEvent.ACTION_DROP){
                        m.move((String)event.getLocalState(),id);draft(a,m);redraw[0].run();
                    }
                    return true;
                });
            }
            scroll.post(()->scroll.scrollTo(0,position));
        };
        redraw[0].run();dialog.show();
        Runnable guard=new Runnable(){
            @Override public void run(){
                if(!dialog.isShowing())return;
                if(!NatUiInteraction.canEdit(a)){
                    draft(a,m);event("SETTINGS_DRAFT_RETAINED");
                    Toast.makeText(a,NatUiInteraction.reason()+" · เก็บค่าร่างไว้แล้ว",Toast.LENGTH_LONG).show();
                    dialog.dismiss();return;
                }
                scroll.postDelayed(this,1000);
            }
        };
        scroll.postDelayed(guard,1000);
        dialog.setOnDismissListener(d->scroll.removeCallbacks(guard));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            event("SETTINGS_SAVE_REQUEST");
            if(!NatUiInteraction.canEdit(a)||!save(a,m)){
                draft(a,m);event("SETTINGS_SAVE_FAILED");event("SETTINGS_DRAFT_RETAINED");
                Toast.makeText(a,(NatUiInteraction.canEdit(a)?"ตรวจสอบการเขียน Settings ไม่สำเร็จ":NatUiInteraction.reason())
                    +" · เก็บค่าร่างไว้แล้ว",Toast.LENGTH_LONG).show();return;
            }
            event("SETTINGS_SAVE_SUCCESS");dialog.dismiss();applied.run();event("SETTINGS_APPLIED");
        });
    }
    private static void showPreview(TextView view,NatDashboardModel model){
        java.util.List<String> labels=new java.util.ArrayList<>();
        for(String id:model.visible())labels.add(NatDashboardModel.item(id).label);
        view.setText("Preview · "+(labels.isEmpty()?"No metrics selected":String.join(" / ",labels)));
    }
    private static Button button(LinearLayout box,String label,Runnable action){
        Button b=new Button(box.getContext());b.setText(label);b.setAllCaps(false);
        box.addView(b);b.setOnClickListener(v->action.run());return b;
    }
    private static CheckBox checkbox(LinearLayout box,String title,boolean checked,java.util.function.Consumer<Boolean> change){
        CheckBox item=new CheckBox(box.getContext());item.setText(title);item.setChecked(checked);
        item.setOnCheckedChangeListener((view,on)->change.accept(on));box.addView(item);return item;
    }
}
