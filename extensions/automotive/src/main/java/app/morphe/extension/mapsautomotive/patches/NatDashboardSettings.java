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

final class NatDashboardSettings {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("nat_signature_dashboard_v51",0);}
    static NatDashboardModel load(Context c){
        SharedPreferences p=prefs(c);
        NatDashboardModel m=new NatDashboardModel();
        m.preset=Math.max(0,Math.min(5,p.getInt("preset",0)));
        if(p.contains("enabled"))m.restore(p.getString("order",""),p.getString("enabled",""));
        m.large=p.getBoolean("large",false);m.header=p.getBoolean("header",true);return m;
    }
    static boolean header(Context c){return prefs(c).getBoolean("header",true);}
    private static void save(Context c,NatDashboardModel m){
        SharedPreferences p=prefs(c);
        SharedPreferences.Editor edit=p.edit().putString("order",m.packedOrder()).putString("enabled",m.packedEnabled())
            .putInt("preset",m.preset).putBoolean("large",m.large).putBoolean("header",m.header);
        if(m.preset<5)edit.putString("preset_order_"+m.preset,m.packedOrder()).putString("preset_items_"+m.preset,m.packedEnabled());
        edit.apply();
    }
    static void show(Activity a,Runnable applied){
        if(!NatUiInteraction.canEdit(a)){
            Toast.makeText(a,"การแก้ไข Dashboard ใช้ได้เมื่อยืนยันว่ารถหยุด",Toast.LENGTH_SHORT).show();return;
        }
        NatDashboardModel m=load(a);
        LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);
        int pad=NatCockpitStyle.dp(a,12);content.setPadding(pad,0,pad,0);
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Customize Vehicle Dashboard").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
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
                redraw[0].run();
            });
            LinearLayout tools=new LinearLayout(a);content.addView(tools);
            button(tools,"Show All",()->{m.apply(4);redraw[0].run();});
            button(tools,"Hide All",()->{m.enabled.clear();m.preset=5;redraw[0].run();});
            button(tools,"Reset",()->{m.apply(0);m.large=false;m.header=true;redraw[0].run();});
            checkbox(content,"Large display",m.large,b->m.large=b);
            checkbox(content,"Show Current Battery in top bar",m.header,b->m.header=b);
            for(int i=0;i<NatDashboardModel.GROUPS.length;i++){
                final int group=i;
                boolean all=true;for(NatDashboardModel.Item item:NatDashboardModel.ITEMS)if(item.group==group&&!m.enabled.contains(item.id))all=false;
                checkbox(content,"Group · "+NatDashboardModel.GROUPS[i],all,b->{m.group(group,b);redraw[0].run();});
            }
            for(String id:m.order){
                NatDashboardModel.Item item=NatDashboardModel.item(id);
                LinearLayout line=new LinearLayout(a);content.addView(line);
                CheckBox box=checkbox(line,item.label,m.enabled.contains(id),b->m.visible(id,b));
                box.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                Button handle=button(line,"↕",()->{});
                handle.setEnabled(!"arrival".equals(id));handle.setContentDescription("Drag "+item.label);
                handle.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("nat-metric",id),new View.DragShadowBuilder(v),id,0));
                line.setOnDragListener((v,event)->{
                    if(!(event.getLocalState() instanceof String))return false;
                    if(event.getAction()==DragEvent.ACTION_DROP){
                        m.move((String)event.getLocalState(),id);redraw[0].run();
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
                if(!NatUiInteraction.canEdit(a)){dialog.dismiss();return;}
                scroll.postDelayed(this,1000);
            }
        };
        scroll.postDelayed(guard,1000);
        dialog.setOnDismissListener(d->scroll.removeCallbacks(guard));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!NatUiInteraction.canEdit(a)){dialog.dismiss();return;}
            save(a,m);dialog.dismiss();applied.run();
        });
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
