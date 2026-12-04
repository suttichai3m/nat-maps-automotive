package app.morphe.extension.mapsautomotive.patches;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import java.util.Locale;
/** Offline charging calculator and user-initiated native map search. No new API. */
final class NatChargingPlanner {
    private static EditText field(LinearLayout l,String title,String value){
        TextView label=new TextView(l.getContext());label.setText(title);l.addView(label);
        EditText e=new EditText(l.getContext());NatReceiptKeypad.numericInput(e);e.setText(value);l.addView(e);return e;
    }
    private static double val(EditText e){return Double.parseDouble(NatChargingAmount.normalize(e.getText().toString(),2));}
    static void show(Activity a){
        if(!NatUiInteraction.canEdit(a)){Toast.makeText(a,NatUiInteraction.reason(),Toast.LENGTH_LONG).show();return;}
        LinearLayout l=new LinearLayout(a);l.setOrientation(1);l.setPadding(20,16,20,16);
        TextView note=new TextView(a);note.setText("Offline charging estimate • connector availability unknown");l.addView(note);
        NatPrediction.Snapshot snap=NatPrediction.freshSnapshot();
        EditText cap=field(l,"Usable capacity kWh / ความจุ",snap==null?"":String.format(Locale.US,"%.2f",snap.capacity)),soc=field(l,"Arrival SOC %",""),target=field(l,"Target SOC %",""),power=field(l,"Average charging power kW",""),price=field(l,"Price THB/kWh",String.format(Locale.US,"%.2f",NatV33Telemetry.manualTariff(a)));
        Button targetKeys=new Button(a);targetKeys.setText("แป้นตัวเลข · Target SOC");l.addView(targetKeys);
        targetKeys.setOnClickListener(v->NatReceiptKeypad.show(a,target,()->NatUiInteraction.canEdit(a),"Target SOC (%)",2,100));
        TextView result=new TextView(a);l.addView(result);
        Button calc=new Button(a);calc.setText("Calculate / คำนวณ");l.addView(calc);
        calc.setOnClickListener(v->{if(!NatUiInteraction.canEdit(a)){result.setText(NatUiInteraction.reason());return;}try{double k=NatTripMath.charge(val(cap),val(soc),val(target)),p=val(power),r=val(price);if(!Double.isFinite(p)||p<=0||!Double.isFinite(r)||r<0)throw new IllegalArgumentException();result.setText(String.format(Locale.US,"%.1f kWh • %.0f min • THB %.2f\nExcludes loss, queue and charging taper",k,k/p*60,k*r));}catch(RuntimeException e){result.setText("Check input / ตรวจข้อมูล");}});
        Button search=new Button(a);search.setText("Search EV charging in Maps");l.addView(search);
        search.setOnClickListener(v->{if(!NatUiInteraction.canEdit(a)){result.setText(NatUiInteraction.reason());return;}try{Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode("EV charging station")));i.setPackage(a.getPackageName());a.startActivity(i);}catch(RuntimeException e){result.setText("Native search unavailable; use Maps search manually.");}});
        ScrollView scroll=new ScrollView(a);scroll.addView(l);NatCockpitStyle.dialog(a).setTitle("NAT EV Charging Planner").setView(scroll).setPositiveButton("Close",null).show();
    }
}
