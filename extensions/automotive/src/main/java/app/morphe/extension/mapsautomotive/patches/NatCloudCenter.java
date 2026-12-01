package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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
        Button test=new Button(activity);
        test.setText("Test Connection");
        content.addView(test);
        test.setOnClickListener(v->{
            if(NatHistoryScreen.moving())return;
            test.setEnabled(false);
            details.setText("กำลังตรวจสิทธิ์กับ Cloud…");
            NatCloudSync.testConnection(activity,()->{
                if(!activity.isDestroyed()&&test.isAttachedToWindow()){
                    details.setText(NatCloudSync.connectionInfo(activity));
                    test.setEnabled(true);
                }
            });
        });
        addButton(activity,content,"Sync Now / Retry",()->{
            NatCloudSync.syncNow(activity);
            details.setText(NatCloudSync.connectionInfo(activity)+"\nขอซิงก์แล้ว · กด Refresh เพื่อตรวจการตอบรับ");
        });
        addButton(activity,content,"Refresh",()->details.setText(NatCloudSync.connectionInfo(activity)));
        addButton(activity,content,"Configure Device Token",()->NatHistoryScreen.credentials(activity,"sync_token","โทเคนซิงก์ของรถ"));
        addButton(activity,content,"Export Diagnostics",()->{
            Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    NatBuildInfo.summary(activity)+"\n"+NatCloudSync.connectionInfo(activity));
            activity.startActivity(Intent.createChooser(share,"Cloud diagnostics"));
        });
        ScrollView scroll=new ScrollView(activity);
        scroll.addView(content);
        new AlertDialog.Builder(activity).setTitle("NAT Cloud Sync").setView(scroll).setNegativeButton("ปิด",null).show();
    }

    private static void addButton(Activity a,LinearLayout content,String label,Runnable action){
        Button button=new Button(a);button.setText(label);
        button.setOnClickListener(v->{if(!NatHistoryScreen.moving())action.run();});
        content.addView(button);
    }
}
