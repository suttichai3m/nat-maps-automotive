package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

final class NatNavigationDisplay {
    final boolean bold,upcoming,street,lanes,notices,charging,diagnostic,tesla;
    final int size,count;

    private NatNavigationDisplay(SharedPreferences p) {
        bold=p.getBoolean("bold",false);
        size=Math.max(0,Math.min(2,p.getInt("size",1)));
        count=NatManeuverType.limit(p.getInt("count",4));
        upcoming=p.getBoolean("upcoming",true);
        street=p.getBoolean("street",true);
        lanes=p.getBoolean("lanes",true);
        notices=p.getBoolean("notices",true);
        charging=p.getBoolean("charging",true);
        diagnostic=p.getBoolean("diagnostic",false);
        tesla=p.getBoolean("tesla",true);
    }

    private static SharedPreferences prefs(Activity a) { return a.getSharedPreferences("nat_navigation_display",0); }
    static NatNavigationDisplay read(Activity a) { return new NatNavigationDisplay(prefs(a)); }
    int pixelsDp() { return size==0?48:size==2?72:58; }

    static void show(Activity a,boolean panelVisible,java.util.function.Consumer<Boolean> saved) {
        if (!NatUiInteraction.canEdit(a)) {
            android.widget.Toast.makeText(a,"ตั้งค่าการนำทางเมื่อระบบรถอนุญาต",android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        NatNavigationDisplay selected=read(a);
        LinearLayout content=new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding=Math.round(20*a.getResources().getDisplayMetrics().density);
        content.setPadding(padding,0,padding,padding);
        CheckBox panel=check(a,content,"แสดงแผงนำทาง",panelVisible);
        Spinner style=pick(a,content,"รูปแบบลูกศร",new String[]{"เส้นมาตรฐาน","เส้นหนา"},selected.bold?1:0);
        Spinner size=pick(a,content,"ขนาดลูกศรหลัก",new String[]{"เล็ก","กลาง","ใหญ่"},selected.size);
        CheckBox upcoming=check(a,content,"แสดงจุดเลี้ยวถัดไป",selected.upcoming);
        Spinner limit=pick(a,content,"จำนวนจุดเลี้ยวถัดไปสูงสุด",new String[]{"1","2","3","4"},selected.count-1);
        CheckBox street=check(a,content,"แสดงชื่อถนน",selected.street);
        CheckBox lanes=check(a,content,"แสดงข้อมูลเลนเมื่อ Native Maps ส่งมา",selected.lanes);
        CheckBox notices=check(a,content,"แสดงการแจ้งเตือนของ NAT",selected.notices);
        CheckBox charging=check(a,content,"แสดงจุดชาร์จตามแผน",selected.charging);
        CheckBox tesla=check(a,content,"การ์ดนำทางแบบ Tesla บนแผนที่ (เลี้ยว/เลน/เวลาถึง)",selected.tesla);
        CheckBox diagnostic=check(a,content,"Navigation Diagnostic Mode",selected.diagnostic);
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Navigation Display").setView(scroll)
                .setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!NatUiInteraction.canEdit(a)) {
                android.widget.Toast.makeText(a,NatUiInteraction.reason(),android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            prefs(a).edit().putBoolean("bold",style.getSelectedItemPosition()==1)
                    .putInt("size",size.getSelectedItemPosition()).putInt("count",limit.getSelectedItemPosition()+1)
                    .putBoolean("upcoming",upcoming.isChecked()).putBoolean("street",street.isChecked())
                    .putBoolean("lanes",lanes.isChecked()).putBoolean("notices",notices.isChecked())
                    .putBoolean("charging",charging.isChecked()).putBoolean("diagnostic",diagnostic.isChecked()).putBoolean("tesla",tesla.isChecked()).apply();
            dialog.dismiss();saved.accept(panel.isChecked());
        }));
        dialog.show();
    }

    private static Spinner pick(Activity a,LinearLayout body,String label,String[] options,int index) {
        TextView text=new TextView(a);text.setText(label);body.addView(text);
        Spinner s=new Spinner(a);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);s.setSelection(index);body.addView(s);
        return s;
    }

    private static CheckBox check(Activity a,LinearLayout body,String label,boolean selected) {
        CheckBox box=new CheckBox(a);box.setText(label);box.setChecked(selected);body.addView(box);
        return box;
    }
}
