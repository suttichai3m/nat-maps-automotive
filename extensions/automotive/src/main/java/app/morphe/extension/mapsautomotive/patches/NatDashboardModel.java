package app.morphe.extension.mapsautomotive.patches;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Stable IDs are part of the persisted dashboard format. */
final class NatDashboardModel {
    static final String[] GROUPS={"Battery","12V Guardian","Driving","Tires","Climate","Energy & Cost","System"};
    static final String[] PRESETS={"Minimal","EV Intelligence","Vehicle Health","Driver Business","Full Dashboard","Custom"};
    static final class Item {
        final String id,label; final int group;
        Item(String id,String label,int group){this.id=id;this.label=label;this.group=group;}
    }
    static final Item[] ITEMS={
        new Item("arrival","Estimated Arrival SOC",0),new Item("soc","Current Battery",0),
        new Item("sdkRange","BYD SDK Range",0),new Item("range","NAT Real Range",0),new Item("battTemp","HV Battery Temperature",0),
        new Item("soh","Battery SOH",0),new Item("hvVoltage","HV Battery Voltage",0),new Item("hvCurrent","HV Battery Current",0),
        new Item("battery12v","12V Battery Voltage",1),new Item("auxSoc","12V Battery SOC",1),
        new Item("auxCharge","12V Charging Status",1),new Item("dcDc","DC-DC Converter Status",1),
        new Item("oemWarning","OEM Battery Warning",1),new Item("auxUpdated","12V Last Update",1),
        new Item("power","Power / Regen",2),new Item("speed","Speed",2),new Item("odo","Odometer",2),new Item("tripDistance","Trip Distance",2),
        new Item("instantEnergy","Instant Energy Consumption",2),new Item("todayRate","Average Energy Consumption",2),
        new Item("gear","Gear",2),new Item("vehicleReady","READY",2),
        new Item("chargeStatus","Charging Status",5),new Item("chargePower","Live Charging Power",5),
        new Item("chargeSoc","Charging SOC",5),new Item("chargeTime","Estimated Charging Time",5),
        new Item("chargeEnergy","Charging Energy",5),
        new Item("fl","Front Left PSI",3),new Item("fr","Front Right PSI",3),new Item("rl","Rear Left PSI",3),new Item("rr","Rear Right PSI",3),
        new Item("tyreWarning","Tire Pressure Warning",3),
        new Item("acDriver","AC Set Temperature",4),new Item("acPassenger","Passenger AC Set Temperature",4),
        new Item("outside","Outside Temperature",4),new Item("cabin","Cabin Temperature",4),
        new Item("todayKm","Today Distance",5),new Item("todayEnergy","Today Energy",5),new Item("todayCost","Today Cost · estimated",5),
        new Item("chargingPaid","Today Charging Expense · actual",5),new Item("tariff","Electricity Rate",5),new Item("remaining","Trip Energy Prediction",5),new Item("tripCost","Trip Cost · estimated",5),
        new Item("todayPerKm","Cost per Kilometer",5),new Item("monthlyCost","Monthly Energy Cost",5),
        new Item("gps","GPS Status",6),new Item("accuracy","GPS Accuracy",6),new Item("byd","BYD SDK Status",6),
        new Item("connection","Data Connection",6),new Item("vehicleUpdated","Last Vehicle Data Update",6)
    };
    final Set<String> enabled=new LinkedHashSet<>();
    final List<String> order=new ArrayList<>();
    boolean large,header=true;
    int preset;

    NatDashboardModel(){apply(0);}
    static Item item(String id){for(Item item:ITEMS)if(item.id.equals(id))return item;return null;}
    List<String> visible(){
        List<String> items=new ArrayList<>();
        for(String id:order)if(primary(id)||enabled.contains(id))items.add(id);
        return items;
    }
    void apply(int id){
        if(id<0||id>=5)return;
        preset=id;enabled.clear();order.clear();
        order.addAll(Arrays.asList("arrival","soc","power","sdkRange","speed","tariff","todayCost"));
        for(Item item:ITEMS)if(!order.contains(item.id))order.add(item.id);
        String[][] items={
            {"arrival","soc","power","sdkRange","speed","tariff","todayCost"},
            {"arrival","power","range","soc","battTemp","remaining","tripCost","tariff"},
            {"arrival","battTemp","soh","oemWarning","battery12v","fl","fr","rl","rr","tyreWarning","byd"},
            {"arrival","speed","todayKm","todayEnergy","todayCost","tariff","todayPerKm","monthlyCost","tripCost"}
        };
        if(id==4)enabled.addAll(order);else enabled.addAll(Arrays.asList(items[id]));
    }
    static boolean primary(String id){return "arrival".equals(id)||"soc".equals(id);}
    void visible(String id,boolean on){
        if(item(id)==null||primary(id))return;
        if(on)enabled.add(id);else enabled.remove(id);
    }
    void group(int group,boolean on){for(Item item:ITEMS)if(item.group==group)visible(item.id,on);}
    void move(String id,String target){
        if(primary(id)||primary(target)||id.equals(target)||!order.contains(id)||!order.contains(target))return;
        order.remove(id);order.add(Math.max(2,order.indexOf(target)),id);
    }
    void moveBy(String id,int offset){
        int from=order.indexOf(id),to=from+offset;
        if(from>=2&&to>=2&&to<order.size())java.util.Collections.swap(order,from,to);
    }
    void restore(String savedOrder,String savedEnabled){
        LinkedHashSet<String> known=new LinkedHashSet<>();known.add("arrival");known.add("soc");
        for(String id:savedOrder.split(","))if(item(id)!=null)known.add(id);
        known.addAll(order);order.clear();order.addAll(known);
        enabled.clear();for(String id:savedEnabled.split(","))if(item(id)!=null)enabled.add(id);
    }
    String packedOrder(){return String.join(",",order);}
    String packedEnabled(){return String.join(",",enabled);}
}
