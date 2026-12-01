package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import app.morphe.extension.shared.Utils;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class NatCloudCenter {
    static void show(Activity activity) {
        if (activity.isDestroyed() || activity.isFinishing() || NatHistoryScreen.moving()) return;
        LinearLayout content=new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding=Math.round(16*activity.getResources().getDisplayMetrics().density);
        content.setPadding(padding,padding,padding,padding);
        TextView details=new TextView(activity);
        details.setText(NatCloudSync.connectionInfo(activity));
        content.addView(details);
        TextView pending=new TextView(activity);
        content.addView(pending);
        Runnable refresh=()->{
            details.setText(NatCloudSync.connectionInfo(activity));
            pending.setText("กำลังอ่านคิวในเครื่อง…");
            Utils.runOnBackgroundThread(()->{
                String text;
                try{text=NatHistoryStore.get(activity.getApplicationContext()).pendingCounts();}
                catch(RuntimeException unavailable){text="Pending records: N/A";}
                final String report=text;
                Utils.runOnMainThread(()->{if(pending.isAttachedToWindow())pending.setText(report);});
            });
        };
        Button test=new Button(activity);
        test.setText("Test Connection");
        content.addView(test);
        test.setOnClickListener(v->{
            if(NatHistoryScreen.moving())return;
            test.setEnabled(false);
            details.setText("กำลังตรวจสิทธิ์กับ Cloud…");
            NatCloudSync.testConnection(activity,()->{
                if(!activity.isDestroyed()&&test.isAttachedToWindow()){
                    refresh.run();
                    test.setEnabled(true);
                }
            });
        });
        addButton(activity,content,"Sync Now / Retry",()->{
            NatCloudSync.syncNow(activity);
            details.setText(NatCloudSync.connectionInfo(activity)+"\nขอซิงก์แล้ว · กด Refresh เพื่อตรวจการตอบรับ");
        });
        addButton(activity,content,"Connect Automatically",()->{
            details.setText("กำลังตรวจสิทธิ์กับ Cloud…");
            NatCloudSync.connect(activity,refresh);
        });
        addButton(activity,content,"Refresh Status",refresh);
        addButton(activity,content,"Pair with Phone",()->NatCloudPairing.show(activity,refresh));
        addButton(activity,content,"Disconnect",()->{
            if(!NatCloudPairing.parked()){
                details.setText("เข้าเกียร์ P และจอดรถก่อนยกเลิกการเชื่อมต่อ");
                return;
            }
            NatCloudSync.disconnect(activity,refresh);
        });
        addButton(activity,content,"Export Diagnostics",()->{
            Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    NatBuildInfo.summary(activity)+"\n"+NatCloudSync.connectionInfo(activity));
            activity.startActivity(Intent.createChooser(share,"Cloud diagnostics"));
        });
        ScrollView scroll=new ScrollView(activity);
        scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("NAT Cloud Sync").setView(scroll)
                .setNegativeButton("ปิด",null).show();
        content.post(new Runnable(){
            @Override public void run(){
                if(!dialog.isShowing()||activity.isFinishing()||activity.isDestroyed())return;
                NatV33Telemetry.request();
                content.postDelayed(this,750);
            }
        });
        refresh.run();
    }

    private static void addButton(Activity a,LinearLayout content,String label,Runnable action){
        Button button=new Button(a);button.setText(label);
        button.setOnClickListener(v->{if(!NatHistoryScreen.moving())action.run();});
        content.addView(button);
    }
}
