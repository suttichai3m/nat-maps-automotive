package app.morphe.extension.mapsautomotive.patches;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded state transitions and expiry for one non-modal cockpit message. */
final class NatNoticeBoard {
    static final class Notice {
        final String message; final int priority; final long until;
        Notice(String message,int priority,long until){this.message=message;this.priority=priority;this.until=until;}
    }
    private static final int LIMIT=12;
    private final Map<String,Notice> active=new LinkedHashMap<>();
    private final Map<String,Boolean> states=new LinkedHashMap<>();
    void fire(String key,String label,int priority,long now,long duration){
        if(active.size()<LIMIT&&!active.containsKey(key))active.put(key,new Notice(label,priority,now+duration));
    }
    void observe(String key,boolean high,String label,int priority,long now,long duration){
        boolean previous=Boolean.TRUE.equals(states.get(key));
        if(!states.containsKey(key)&&states.size()>=LIMIT)return;
        states.put(key,high);
        if(!high){active.remove(key);return;}
        if(!previous)active.put(key,new Notice(label,priority,now+duration));
    }
    Notice top(long now){
        active.entrySet().removeIf(e->now>=e.getValue().until);
        Notice best=null;
        for(Notice value:active.values())if(best==null||best.priority<value.priority)best=value;
        return best;
    }
}
