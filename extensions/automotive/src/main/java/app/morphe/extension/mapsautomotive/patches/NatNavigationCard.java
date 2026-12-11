package app.morphe.extension.mapsautomotive.patches;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.text.Layout;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/** Integrated, non-interactive card anchored to the native navigation summary. Never changes SOC or controls. */
final class NatNavigationCard {
    private static final WeakHashMap<View, Card> CARDS = new WeakHashMap<>();
    static void clear(View root) {
        Card c = CARDS.remove(root);
        if (c != null) {
            root.getOverlay().remove(c);
            restoreNative(c);
            restoreIcon(c);
        }
    }

    // Retain original characters for live SOC parsing; preserve layout width.
    private static final class HiddenSoc extends android.text.style.ReplacementSpan {
        final int width;
        HiddenSoc(int width) { this.width = width; }
        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return width;
        }
        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                                   int top, int y, int bottom, Paint paint) { }
    }
    private static void restoreNative(Card c) {
        TextView tv = c.source == null ? null : c.source.get();
        HiddenSoc hidden = c.hidden;
        android.text.Spanned original = c.original;
        c.hidden = null;
        c.original = null;
        if (tv == null || hidden == null) return;
        CharSequence current = tv.getText();
        if (!(current instanceof android.text.Spanned)) return;
        android.text.Spanned sp = (android.text.Spanned) current;
        if (sp.getSpanStart(hidden) < 0) return;
        android.text.SpannableString restored = new android.text.SpannableString(current);
        restored.removeSpan(hidden);
        if (original != null && current.toString().equals(original.toString())) {
            for (android.text.style.ReplacementSpan span : original.getSpans(0, original.length(), android.text.style.ReplacementSpan.class)) {
                int a = original.getSpanStart(span), b = original.getSpanEnd(span);
                if (a >= 0 && b <= restored.length() && restored.getSpanStart(span) < 0)
                    restored.setSpan(span, a, b, original.getSpanFlags(span));
            }
        }
        tv.setText(restored);
    }
    private static void hideNative(Card c, TextView tv, int start, int width) {
        CharSequence current = tv.getText();
        if (c.hidden != null && c.source != null && c.source.get() == tv
                && current instanceof android.text.Spanned
                && ((android.text.Spanned) current).getSpanStart(c.hidden) == start
                && ((android.text.Spanned) current).getSpanEnd(c.hidden) == current.length()) return;
        restoreNative(c);
        current = tv.getText();
        if (start < 0 || start >= current.length() || width <= 0) return;
        android.text.SpannableString styled = new android.text.SpannableString(current);
        for (android.text.style.ReplacementSpan span : styled.getSpans(start, styled.length(), android.text.style.ReplacementSpan.class)) {
            if (styled.getSpanStart(span) < start || styled.getSpanEnd(span) > styled.length()) return;
            styled.removeSpan(span);
        }
        c.original = new android.text.SpannableString(current);
        c.hidden = new HiddenSoc(width);
        styled.setSpan(c.hidden, start, styled.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(styled);
    }
    static boolean owns(TextView tv) {
        Card c=CARDS.get(tv.getRootView());
        return c!=null && c.source!=null && c.source.get()==tv;
    }
    private static final WeakHashMap<View, String> STATUS = new WeakHashMap<>();
    private static void status(View root, String message) {
        if (!message.equals(STATUS.put(root,message))) ReportLog.i("NatArrivalUi", "Integrated frame: " + message);
    }
    private static boolean visibleText(View v) {
        return v instanceof TextView && !(v instanceof android.widget.EditText)
            && !((TextView)v).isTextSelectable() && v.isShown() && v.getGlobalVisibleRect(new Rect());
    }
    private static void collect(View v,List<TextView> text,int depth) {
        if(depth>40 || NatMinimalEv.owned(v) || !v.isShown() || !v.getGlobalVisibleRect(new Rect())) return;
        if(visibleText(v)) { if(!NatNavigationSummary.normalize(((TextView)v).getText()).isEmpty()) text.add((TextView)v); }
        else if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) collect(g.getChildAt(i),text,depth+1);
        }
    }
    // Resource names observed in the supplied APK. They are hints, not a verified navigation state hook.
    private static boolean panel(View v) {
        try {
            if(v.getId()==View.NO_ID) return false;
            String name=v.getResources().getResourceEntryName(v.getId());
            return name.equals("status_panel_visible_content") || name.equals("status_panel_single_row_center_view")
                || name.equals("status_panel_single_row_start_view");
        } catch(android.content.res.Resources.NotFoundException e) { return false; }
    }
    private static final class Match {
        final TextView anchor; final int soc; final String kind; final View panel;
        Match(TextView anchor,int soc,String kind){this.anchor=anchor;this.soc=soc;this.kind=kind;this.panel=summaryPanel(anchor);}
    }
    static boolean isNavigationSource(TextView v) {
        return summaryPanel(v)!=null && (NatNavigationSummary.parse(v.getText())!=null || NatNavigationSummary.parseSocPart(v.getText())!=null);
    }
    private static View summaryPanel(View v) {
        View best=null;
        for(android.view.ViewParent parent=v.getParent(); parent instanceof ViewGroup; parent=parent.getParent()) {
            View candidate=(View)parent;
            if(panel(candidate)) best=candidate;
        }
        return best;
    }
    private static List<Match> matches(View root) {
        ArrayList<TextView> all=new ArrayList<>(); collect(root,all,0);
        ArrayList<Match> result=new ArrayList<>();
        for(TextView tv:all) {
            Integer n=NatNavigationSummary.parse(tv.getText());
            if(n!=null) {
                Match m=new Match(tv,n,"single");
                if(m.panel!=null || NatNavigationSummary.parseLegacy(tv.getText())!=null) result.add(m);
                continue;
            }
            Integer part=NatNavigationSummary.parseSocPart(tv.getText());
            if(part==null) continue;
            // Unlabelled standalone SOC must be in a known status-panel subtree with one complete summary.
            View nativePanel=summaryPanel(tv);
            android.view.ViewParent parent=tv.getParent();
            for(int depth=0;depth<12 && parent instanceof ViewGroup;depth++,parent=parent.getParent()) {
                View group=(View)parent;
                if(!panel(group)) {
                    // The nearest compact row inside a named status panel may itself have an obfuscated ID.
                    boolean insideKnown=nativePanel!=null && ancestor(nativePanel,group);
                    if(!insideKnown && (!NatNavigationSummary.isExplicitSoc(tv.getText()) || depth>1)) continue;
                    float density=group.getResources().getDisplayMetrics().density;
                    if(group.getHeight()>200*density || group.getWidth()>900*density) continue;
                }
                ArrayList<TextView> nearby=new ArrayList<>(); collect(group,nearby,0);
                if(nearby.size()<2 || nearby.size()>6) continue;
                ArrayList<String> pieces=new ArrayList<>();
                for(TextView t:nearby) pieces.add(NatNavigationSummary.normalize(t.getText()));
                Integer combined=NatNavigationSummary.parsePanelParts(pieces);
                if(combined!=null && combined.equals(part)) { result.add(new Match(tv,part,"split")); break; }
                if(group==nativePanel) break;
            }
        }
        boolean known=false;
        for(Match m:result) if(m.panel!=null) known=true;
        if(known) result.removeIf(m->m.panel==null);
        return result;
    }
    static boolean hasVerifiedRoute(View root) { List<Match> m=matches(root); return m.size()==1 && m.get(0).panel!=null; }
    private static final WeakHashMap<View,Long> VERIFIED=new WeakHashMap<>();
    private static final WeakHashMap<View,double[]> ROUTES=new WeakHashMap<>();
    static boolean recentlyVerified(View root){Long t=VERIFIED.get(root);long now=android.os.SystemClock.elapsedRealtime();return root.hasWindowFocus()&&t!=null&&now>=t&&now-t<=2000;}
    private static final WeakHashMap<View,RouteRead> SPLIT_READS=new WeakHashMap<>();
    static final class RouteRead {
        final int soc; final double km; final String eta, duration; final long at,session,routeVersion; final boolean held; boolean explicitlyFinal;
        final java.lang.ref.WeakReference<View> panel;
        RouteRead(int soc,double km,String eta,String duration,long at,long session,long version,View panel,boolean held){
            this.soc=soc;this.km=km;this.eta=eta;this.duration=duration;this.at=at;this.session=session;this.panel=new java.lang.ref.WeakReference<>(panel);this.held=held;
            routeVersion=version;
        }
    }
    static void invalidateSplitRead(View root){SPLIT_READS.remove(root);}
    static RouteRead splitRead(View root,NatPrediction.Snapshot f){
        if(root==null||!root.isShown()||!root.hasWindowFocus()||!SafeMode.on(root.getContext(),SafeMode.BYD_BATTERY)){SPLIT_READS.remove(root);return null;}
        long now=android.os.SystemClock.elapsedRealtime(),version=NatNativeGuidance.routeVersion();
        List<Match> list=matches(root);
        if(list.size()==1&&list.get(0).panel!=null){
            Match m=list.get(0);double km=matchKm(m);String eta=panelEta(m.panel);
            boolean linked=f!=null&&f.routeVersion==version
                    &&(matchesFinal(m.soc,km,f)||(f.charges>0&&NatStabilityMath.matches(m.soc,km,f.next,f.nextKm)));
            RouteRead read=new RouteRead(m.soc,km,eta,panelDuration(m.panel),now,linked?f.session:-1,version,m.panel,false);
            read.explicitlyFinal=NatNavigationSummary.explicitFinal(m.anchor.getText())
                    ||NatNavigationSummary.explicitFinal(m.anchor.getContentDescription());
            lastNativeArrivalAt=now;
            SPLIT_READS.put(root,read);return read;
        }
        // Never hold across ambiguous summaries, focus loss, missing panel, or a changed forecast session.
        RouteRead last=SPLIT_READS.get(root);View panel=last==null?null:last.panel.get();
        if(list.size()!=0||last==null||panel==null||panel.getRootView()!=root||!panel.isShown()||!panel.getGlobalVisibleRect(new Rect())||f==null
                ||last.routeVersion!=f.routeVersion||last.routeVersion!=NatNativeGuidance.routeVersion()){
            SPLIT_READS.remove(root);
            return list.isEmpty()&&NatNativeGuidance.hasRouteIdentity()?summaryWithoutSoc(root,now,version):null;
        }
        ArrayList<TextView> parts=new ArrayList<>();collect(panel,parts,0);
        double km=Double.NaN;int count=0;boolean contradictory=false;
        for(TextView v:parts){
            double d=NatArrivalUi.routeKm(v.getText());if(Double.isFinite(d)){km=d;count++;}
            Integer soc=NatNavigationSummary.parseSocPart(v.getText());
            if(soc!=null&&soc!=last.soc)contradictory=true;
            Integer full=NatNavigationSummary.parse(v.getText());if(full!=null&&full!=last.soc)contradictory=true;
        }
        String eta=panelEta(panel);
        boolean forecastAgrees=NatStabilityMath.matches(last.soc,last.km,f.google,f.km)||(f.charges>0&&NatStabilityMath.matches(last.soc,last.km,f.next,f.nextKm));
        if(contradictory||count!=1||!forecastAgrees||!NatSplitMath.holdArrival(now,last.at,last.session,f.session,last.km,km,last.eta,eta)){
            SPLIT_READS.remove(root);return !contradictory?summaryWithoutSoc(root,now,version):null;
        }
        return new RouteRead(last.soc,km,eta,panelDuration(panel),last.at,last.session,last.routeVersion,panel,true);
    }
    private static RouteRead summaryWithoutSoc(View root,long now,long version){
        List<View> panels=new ArrayList<>();
        collectPanels(root,panels,0);
        RouteRead found=null;
        for(View panel:panels){
            List<TextView> fields=new ArrayList<>();
            collect(panel,fields,0);
            List<String> parts=new ArrayList<>();
            double distance=Double.NaN;
            for(TextView field:fields){
                parts.add(field.getText().toString());
                double km=NatNavigationSummary.routeKm(field.getText());
                if(Double.isFinite(km))distance=km;
            }
            if(!NatNavigationSummary.routeFieldsWithoutSoc(parts)||!Double.isFinite(distance))continue;
            if(found!=null)return null;
            found=new RouteRead(Integer.MIN_VALUE,distance,panelEta(panel),panelDuration(panel),now,-1,version,panel,false);
        }
        return found;
    }

    private static void collectPanels(View view,List<View> result,int depth){
        if(depth>38||!view.isShown()||NatMinimalEv.owned(view))return;
        if(panel(view)){result.add(view);return;}
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)collectPanels(group.getChildAt(i),result,depth+1);
        }
    }
    private static final NatRouteBattery.Hold FINAL_ARRIVAL=new NatRouteBattery.Hold();
    private static long lastNativeArrivalAt=-1;
    private static NatRouteBattery.Reading stickyArrival;
    private static String arrivalReason="Waiting for native arrival";
    static final class CockpitReading {
        final NatSocHold.Value current;
        final NatRouteBattery.Reading arrival;
        CockpitReading(NatSocHold.Value current,NatRouteBattery.Reading arrival){
            this.current=current;this.arrival=arrival;
        }
    }

    // All consumers use one route-scoped hold on the Maps UI thread.
    static CockpitReading cockpitReading(View root,RouteRead route,NatPrediction.Snapshot forecast,boolean gpsLost){
        return new CockpitReading(NatVehicleData.currentSoc(),sharedArrival(root,route,forecast,gpsLost));
    }

    private static NatRouteBattery.Reading sharedArrival(View root,RouteRead route,NatPrediction.Snapshot forecast,boolean gpsLost) {
        long version=NatNativeGuidance.routeVersion();
        long now=android.os.SystemClock.elapsedRealtime();
        boolean rerouting=NatNativeGuidance.rerouting();
        boolean identity=NatNativeGuidance.hasRouteIdentity();
        boolean idle=NatNativeGuidance.verifiedIdle();
        boolean enabled=root==null||SafeMode.on(root.getContext(),SafeMode.BYD_BATTERY);
        boolean signalLost=gpsLost||!NatNativeGuidance.freshRouteProgress(now)&&!idle;
        NatRouteBattery.Reading candidate=finalArrival(route,forecast,signalLost);
        NatRouteBattery.Reading shared=FINAL_ARRIVAL.update(candidate,version,
                BydBatteryPatch.arrivalForecastSession(),now,identity&&NatNativeGuidance.freshRouteProgress(now),rerouting||NatNativeGuidance.confirmedEnd()||NatNativeGuidance.routeEnded()||!enabled); // V5.5.5: cancel clears
        if(enabled&&idle&&!rerouting&&!NatNativeGuidance.confirmedEnd()&&!NatNativeGuidance.routeEnded()&&shared.percent==null&&candidate.freshPercent()!=null)shared=candidate;
        // V5.9.9 (Claude): never blank the arrival battery mid-trip. Keep the last real reading (shown as Last Known)
        // across route-version changes, reroutes and brief signal loss; clear only when the trip ends or the feature is off.
        if(!enabled||NatNativeGuidance.confirmedEnd()||NatNativeGuidance.routeEnded())stickyArrival=null;
        else if(shared.percent!=null&&!shared.stale)stickyArrival=shared;
        else if(shared.percent==null&&stickyArrival!=null&&now>=stickyArrival.at&&now-stickyArrival.at<30*60000L)shared=stickyArrival.held(true);
        if(rerouting)arrivalReason="Rerouting";
        else if(!enabled)arrivalReason="Disabled or no active view";
        else if(shared.stale)arrivalReason="Last verified reading; fresh arrival unavailable";
        else if(shared.percent!=null)arrivalReason="Accepted "+shared.source.name();
        else if(idle)arrivalReason="No accepted route preview or active route";
        else if(!identity)arrivalReason="Route identity unavailable";
        else if(signalLost)arrivalReason="Native progress or GPS unavailable";
        else if(route==null||!NatSplitMath.validSoc(route.soc))arrivalReason="Native summary has no verified arrival SOC";
        else arrivalReason="Native SOC could not be linked to final destination";
        return shared;
    }

    static String arrivalDiagnostics(long now){
        long accepted=FINAL_ARRIVAL.lastAccepted();
        return "Arrival source event age: "+elapsedLabel(now,lastNativeArrivalAt)
                +" · accepted age: "+elapsedLabel(now,accepted)
                +"\nArrival route generation: "+NatNativeGuidance.routeVersion()
                +" · energy session: "+FINAL_ARRIVAL.session()+" · "+arrivalReason;
    }

    private static String elapsedLabel(long now,long at){return at<0||now<at?"—":(now-at)/1000+" s";}

    static String arrivalStatus(NatRouteBattery.Reading reading) {
        if(reading.percent==null)return NatNativeGuidance.rerouting()?"RECALCULATING":NatNativeGuidance.confirmedEnd()||NatNativeGuidance.routeEnded()?"NO ACTIVE ROUTE":"Waiting for estimate";
        String source=reading.source.name().replace('_',' ');
        long age=Math.max(0,android.os.SystemClock.elapsedRealtime()-reading.at)/1000;
        return reading.stale ? (reading.identityUnknown?"Latest route":"Last Known")+" · "+(age<60?age+" s":age/60+" min")+" · "+source : source;
    }

    private static boolean matchesFinal(int soc,double km,NatPrediction.Snapshot f){
        return NatStabilityMath.matches(soc,km,f.google,f.km)
               ||f.oneLeg&&NatSplitMath.validSoc(soc)&&NatStabilityMath.matches(soc,km,soc,f.km);
    }

    /** A displayed charging stop may match the next leg, so only promote verified final values. */
    static NatRouteBattery.Reading finalArrival(RouteRead route,NatPrediction.Snapshot forecast,boolean gpsLost) {
        long version=NatNativeGuidance.routeVersion();
        long now=android.os.SystemClock.elapsedRealtime();
        boolean blocked=gpsLost||NatNativeGuidance.rerouting()||route!=null&&route.held&&NatNativeGuidance.verifiedIdle();
        if(route==null)return NatRouteBattery.resolve(version,true,false,-1,now,null,false,false,false,null);
        boolean linked=forecast!=null&&route.session>=0&&route.session==forecast.session
                &&route.session==BydBatteryPatch.arrivalForecastSession()
                &&route.routeVersion==forecast.routeVersion&&version==forecast.routeVersion;
        boolean finalMatch=linked&&matchesFinal(route.soc,route.km,forecast);
        boolean stopMatch=linked&&forecast.charges>0&&NatStabilityMath.matches(route.soc,route.km,forecast.next,forecast.nextKm);
        Integer estimate=linked?NatRouteBattery.finalSoc(route.session,forecast.session,route.routeVersion,
                forecast.routeVersion,version,blocked,forecast.google):null;
        long observedAt=estimate!=null&&!finalMatch&&!route.explicitlyFinal?Math.min(route.at,forecast.at):route.at;
        return NatRouteBattery.resolve(version,blocked,route.held,route.routeVersion,observedAt,route.soc,
                route.explicitlyFinal,finalMatch,stopMatch,estimate);
    }
    static boolean hasVisibleCard(View root){Card c=CARDS.get(root);return c!=null&&!c.getBounds().isEmpty()&&c.hidden!=null;}
    static Integer verifiedSoc(View root){double[] m=ROUTES.get(root);return m!=null&&recentlyVerified(root)?(int)m[0]:null;}
    static double verifiedKm(View root){double[] m=ROUTES.get(root);return m!=null&&recentlyVerified(root)?m[1]:Double.NaN;}
    static String verifiedEta(View root){
        if(!recentlyVerified(root))return null;
        List<Match> list=matches(root);if(list.size()!=1||list.get(0).panel==null)return null;
        return panelEta(list.get(0).panel);
    }
    private static String panelDuration(View panel) {
        List<TextView> fields = new ArrayList<>();
        collect(panel, fields, 0);
        String found = null;
        for (TextView field : fields) {
            String value = NatNavigationSummary.travelTime(field.getText());
            if (value == null) continue;
            if (found != null && !found.equals(value)) return null;
            found = value;
        }
        return found;
    }

    private static String panelEta(View panel){
        List<TextView> all=new ArrayList<>();collect(panel,all,0);
        java.util.regex.Pattern p=java.util.regex.Pattern.compile("(?<![0-9])(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?:\\s*(?:AM|PM|น\\.?))?",java.util.regex.Pattern.CASE_INSENSITIVE);
        String found=null;
        for(TextView v:all){java.util.regex.Matcher q=p.matcher(NatNavigationSummary.normalize(v.getText()));while(q.find()){String x=q.group();if(found!=null&&!found.equals(x))return null;found=x;}}
        return found;
    }
    static boolean matchesForecast(View root,NatPrediction.Snapshot f){
        double[] m=ROUTES.get(root);if(f==null||m==null||!recentlyVerified(root))return false;
        return NatStabilityMath.matches((int)m[0],m[1],f.google,f.km)||(f.charges>0&&NatStabilityMath.matches((int)m[0],m[1],f.next,f.nextKm));
    }
    private static double matchKm(Match match){
        double km=NatArrivalUi.routeKm(match.anchor.getText());
        if(!Double.isFinite(km)&&match.panel!=null){ArrayList<TextView> parts=new ArrayList<>();collect(match.panel,parts,0);int count=0;for(TextView part:parts){double k=NatArrivalUi.routeKm(part.getText());if(Double.isFinite(k)){km=k;count++;}}if(count!=1)km=Double.NaN;}
        return km;
    }
    static boolean reserves(View root,Rect global){Card c=CARDS.get(root);if(c==null)return false;Rect r=new Rect(c.getBounds());Point offset=new Point();if(!root.getGlobalVisibleRect(new Rect(),offset))return true;r.offset(offset.x,offset.y);return Rect.intersects(r,global);}
    // Measure the actual rendered text, not the width of a match-parent TextView.
    // Layout selection includes ReplacementSpan/emoji widths. Unknown layout fails closed.
    private static Rect textRange(TextView tv,int start,int end) {
        Layout l=tv.getLayout(); Rect visible=new Rect();
        if(l==null || !tv.getGlobalVisibleRect(visible) || start<0 || end>l.getText().length() || start>=end) return null;
        Path path=new Path(); l.getSelectionPath(start,end,path); RectF f=new RectF(); path.computeBounds(f,true);
        if(f.isEmpty()) return null;
        int[] location=new int[2]; tv.getLocationOnScreen(location);
        // Global visible rect uses root coordinates; convert screen location using the root's screen origin.
        View root=tv.getRootView(); int[] screen=new int[2]; root.getLocationOnScreen(screen);
        Rect rootVisible=new Rect(); Point rootOffset=new Point();
        if(!root.getGlobalVisibleRect(rootVisible,rootOffset)) return null;
        int x=location[0]-screen[0]+rootOffset.x+tv.getTotalPaddingLeft()-tv.getScrollX();
        int y=location[1]-screen[1]+rootOffset.y+tv.getTotalPaddingTop()-tv.getScrollY();
        Rect r=new Rect((int)Math.floor(f.left)+x,(int)Math.floor(f.top)+y,(int)Math.ceil(f.right)+x,(int)Math.ceil(f.bottom)+y);
        return r.intersect(visible)?r:null;
    }
    private static final Pattern TAIL=Pattern.compile("(?iu)(?:Arrival battery|Arrive with|Battery on arrival|แบตเมื่อถึง(?:ปลายทาง)?|แบตเตอรี่เมื่อถึง(?:ปลายทาง)?|ไปถึงโดยเหลือ)?\\s*[:：]?\\s*(?:\\uFFFC|🔋)?\\s*("+NatSignedSoc.TOKEN+")(?:\\s|\\uFFFC|🔋)*$");
    private static Rect[] sourceRegions(Match m) {
        TextView tv=m.anchor; CharSequence t=tv.getText();
        Matcher suffix=TAIL.matcher(t.toString().replace('\u00a0',' ').replace('\u202f',' ').replaceAll("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", " "));
        if(!suffix.find()) return null;
        int start=suffix.start();
        while (start>0 && Character.isWhitespace(t.charAt(start-1))) start--;
        if (start>0 && "·•・|".indexOf(t.charAt(start-1))>=0) start--;
        // Preserve ETA, distance, and every unrelated glyph.
        Rect soc=textRange(tv,start,t.length());
        Rect prefix=start==0?null:textRange(tv,0,start);
        if(soc==null || (start>0 && prefix==null)) return null;
        return new Rect[]{soc,prefix};
    }
    private static void restoreIcon(Card c) {
        View v=c.icon==null?null:c.icon.get();
        if(v!=null && v.getAlpha()==0f) v.setAlpha(c.iconAlpha);
        c.icon=null;
    }
    // Only an identified, noninteractive arrival-battery icon inside the verified panel.
    // Never hide arbitrary warning or navigation images based on their size alone.
    private static void findIcons(View v, Match m, Rect soc, List<View> result, int depth) {
        if(depth>40 || !v.isShown()) return;
        if(v instanceof android.widget.ImageView && !v.isClickable() && !v.isLongClickable() && !v.isFocusable()
                 ) {
            try {
                String name="";
                if(v.getId()!=View.NO_ID) try { name=v.getResources().getResourceEntryName(v.getId()).toLowerCase(java.util.Locale.ROOT); } catch(android.content.res.Resources.NotFoundException ignored) {}
                boolean named=name.equals("battery_icon") || name.equals("arrival_battery_icon")
                    || name.equals("status_panel_battery_icon") || name.equals("battery_level_icon")
                    || name.equals("arrival_soc_icon") || name.equals("status_panel_battery")
                    || name.equals("status_panel_arrival_battery_icon");
                CharSequence description=v.getContentDescription();
                String label=description==null?"":description.toString().trim().toLowerCase(java.util.Locale.ROOT);
                named = named || label.equals("arrival battery") || label.equals("battery on arrival")
                    || label.equals("แบตเมื่อถึง") || label.equals("แบตเตอรี่เมื่อถึงปลายทาง");
                Rect r=new Rect(); float d=v.getResources().getDisplayMetrics().density;
                if(named && m.soc>=0 && v.getGlobalVisibleRect(r) && r.width()<=48*d && r.height()<=48*d
                        && Math.abs(r.centerY()-soc.centerY())<=24*d && Math.abs(r.centerX()-soc.centerX())<=96*d)
                    result.add(v);
            } catch(android.content.res.Resources.NotFoundException ignored) {}
        }
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) findIcons(g.getChildAt(i),m,soc,result,depth+1);
        }
    }
    private static void syncIcon(Card c,Match m,Rect soc) {
        List<View> candidates=new ArrayList<>();
        if(m.panel!=null) findIcons(m.panel,m,soc,candidates,0);
        View target=candidates.size()==1?candidates.get(0):null;
        View old=c.icon==null?null:c.icon.get();
        if(old!=target) restoreIcon(c);
        if(target!=null) {
            if(c.icon==null && target.getAlpha()>0f) {
                c.icon=new java.lang.ref.WeakReference<>(target);
                c.iconAlpha=target.getAlpha();
            }
            if(c.icon!=null && target.getAlpha()!=0f) target.setAlpha(0f);
        }
    }
    private static boolean hasDrawable(TextView tv) {
        for(Drawable d:tv.getCompoundDrawables()) if(d!=null) return true;
        for(Drawable d:tv.getCompoundDrawablesRelative()) if(d!=null) return true;
        return false;
    }
    private static boolean ancestor(View v,View child) {
        for(android.view.ViewParent p=child.getParent();p instanceof View;p=p.getParent()) if(p==v) return true;
        return false;
    }
    // The only native content we may visually replace is the complete, verified SOC text.
    // Never intercept touches; protect other text and controls even inside the status panel.
    private static boolean blocked(View v, Rect area, Match match, Rect[] source,View removable,int depth) {
        if(v==removable || NatMinimalEv.owned(v) || depth>40 || !v.isShown()) return false;
        Rect r=new Rect();
        if(!v.getGlobalVisibleRect(r) || !Rect.intersects(r,area)) return false;
        if(v==match.anchor && source!=null && !v.isClickable() && !v.isLongClickable() && !hasDrawable(match.anchor)) {
            if(source[1]!=null && Rect.intersects(source[1],area)) return true;
            // The verified suffix will be hidden before this card is displayed.
            return false;
        }
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            if((g.isClickable() || g.isLongClickable()) && !ancestor(g,match.anchor) && g.getWidth()<=area.width()*3 && g.getHeight()<=area.height()*3) return true;
            for(int i=0;i<g.getChildCount();i++) if(blocked(g.getChildAt(i),area,match,source,removable,depth+1)) return true;
            return false;
        }
        if(v instanceof TextView) {
            TextView tv=(TextView)v;
            if(v.isClickable() || v.isLongClickable() || v.isFocusable() || hasDrawable(tv)) return true;
            if(tv.getText().length()==0) return false;
            Rect text=textRange(tv,0,tv.getText().length());
            return text==null || Rect.intersects(text,area);
        }
        if(v instanceof android.widget.ImageView || v.isClickable() || v.isLongClickable() || v.isFocusable())
            return v.getWidth()<=area.width()*3 && v.getHeight()<=area.height()*3;
        return false;
    }
    private static NatBatteryPlacement.Box box(Rect r){return new NatBatteryPlacement.Box(r.left,r.top,r.width(),r.height());}
    static void refresh(View root) {
        if (!root.isShown() || !root.hasWindowFocus() || !SafeMode.on(root.getContext(), SafeMode.BYD_BATTERY)) { clear(root); status(root,"inactive"); return; }
        List<Match> matches=matches(root);
        if(matches.size()==1&&matches.get(0).panel!=null){VERIFIED.put(root,android.os.SystemClock.elapsedRealtime());ROUTES.put(root,new double[]{matches.get(0).soc,matchKm(matches.get(0))});}else{VERIFIED.remove(root);ROUTES.remove(root);}
        if(matches.size()!=1) { clear(root); status(root,matches.isEmpty()?"no verified summary":"ambiguous summaries"); return; }
        Match match=matches.get(0); TextView tv=match.anchor; int soc=match.soc;
        Rect visible=new Rect(), viewport=new Rect(); Point offset=new Point();
        if(!tv.getGlobalVisibleRect(visible) || !root.getGlobalVisibleRect(viewport,offset)) { clear(root); status(root,"not visible"); return; }
        Rect mapBounds=NatSplitScreen.mapBounds(root);
        if(mapBounds!=null&&!viewport.intersect(mapBounds)){clear(root);return;}
        Rect[] regions=sourceRegions(match);
        Rect anchor=regions==null?visible:regions[0];
        Rect panelRect=new Rect();
        boolean inside=match.panel!=null && match.panel.getGlobalVisibleRect(panelRect) && panelRect.intersect(viewport);
        float d=root.getResources().getDisplayMetrics().density;
        int gap=Math.max(1,Math.round(4*d)); Rect area=null; int chosen=0; String placement="";
        Card existing=CARDS.get(root);
        List<View> removableIcons=new ArrayList<>();
        if(inside&&regions!=null) findIcons(match.panel,match,regions[0],removableIcons,0);
        View removable=removableIcons.size()==1?removableIcons.get(0):null;
        // Keep a single right-aligned card inside the native summary. A verified
        // suffix can share its cell; the distance/ETA prefix and controls cannot.
        if (inside && regions != null && !hasDrawable(tv)) {
            for (int size : new int[]{160}) {
                int w=Math.round(size*d), h=Math.round(size*.50f*d);
                for (NatBatteryPlacement.Box cell : NatBatteryPlacement.rightCell(box(panelRect),box(anchor),regions[1]==null?null:box(regions[1]),w,h,gap)) {
                    Rect candidate=new Rect(cell.x,cell.y,cell.x+cell.w,cell.y+cell.h);
                    if (!blocked(root,candidate,match,regions,removable,0)) {
                        area=candidate; chosen=size; placement="integrated-right"; break;
                    }
                }
                if (area!=null) break;
            }
        }
        if (area==null) {
            clear(root);
            status(root,"no safe right cell; native SOC retained");
            return;
        }
        area.offset(-offset.x,-offset.y);
        boolean thai="th".equals(tv.getResources().getConfiguration().getLocales().get(0).getLanguage()) || tv.getText().toString().matches("(?s).*[\\u0E00-\\u0E7F].*");
        boolean dark=ColorScheme.nightColors(tv.getContext());
        Card c=existing;
        if(c==null) { c=new Card(); CARDS.put(root,c); root.getOverlay().add(c); }
        if(c.source!=null && c.source.get()!=tv) { restoreNative(c); restoreIcon(c); }
        c.source=new java.lang.ref.WeakReference<>(tv); c.placement=placement;
        // Suppress only a verified suffix once a safe card location is available.
        Matcher suffix=TAIL.matcher(tv.getText().toString().replace('\u00a0',' ').replace('\u202f',' ').replaceAll("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", " "));
        if(regions!=null && !hasDrawable(tv) && suffix.find()) {
            int start=suffix.start();
            CharSequence nativeText=tv.getText();
            while(start>0 && Character.isWhitespace(nativeText.charAt(start-1))) start--;
            if(start>0 && "·•・|".indexOf(nativeText.charAt(start-1))>=0) start--;
            hideNative(c,tv,start,regions[0].width());
        } else restoreNative(c);
        // Fail closed: do not display a duplicate if the native suffix could not be hidden.
        if (c.hidden==null || !(tv.getText() instanceof android.text.Spanned)
                || ((android.text.Spanned)tv.getText()).getSpanStart(c.hidden)<0) {
            clear(root);
            status(root,"native suffix not hidden; native SOC retained");
            return;
        }
        syncIcon(c,match,regions[0]);
        // A next-leg summary must never be silently relabelled as the final destination.
        double km=matchKm(match);
        NatPrediction.Snapshot f=NatPrediction.freshSnapshot();
        boolean finalKnown=f!=null&&NatStabilityMath.matches(soc,km,f.google,f.km);
        boolean nextKnown=f!=null&&f.charges>0&&NatStabilityMath.matches(soc,km,f.next,f.nextKm)&&!finalKnown;
        String label=finalKnown?(thai?"แบตปลายทาง":"Final arrival"):nextKnown?(thai?"แบตถึงจุดถัดไป":"Next stop SOC"):(thai?"แบตเมื่อถึง":"Arrival battery");
        status(root,"visible " + placement + " " + match.kind + " " + chosen + "dp native SOC hidden; separate icon " + (c.icon!=null) + (soc<0?" negative warning retained":""));
        if(c.soc==soc && c.thai==thai && c.dark==dark && label.equals(c.label) && c.getBounds().equals(area)) return;
        c.soc=soc; c.thai=thai; c.dark=dark; c.label=label; c.setBounds(area); c.invalidateSelf();
    }
    private static final class Card extends Drawable {
        int soc; boolean thai,dark; String placement="",label="Arrival battery";
        java.lang.ref.WeakReference<TextView> source;
        HiddenSoc hidden;
        java.lang.ref.WeakReference<View> icon;
        float iconAlpha;
        android.text.Spanned original;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            Rect b=getBounds(); float u=b.width()/160f;
            int fg=dark?0xfff5f5f5:0xff263238;
            int accent=NatBatteryColor.resolve(soc,dark,fg);
            p.setStyle(Paint.Style.FILL); p.setColor(dark?0xff202c32:0xfff2f6f4);
            c.drawRoundRect(new RectF(b),10*u,10*u,p);
            p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT); p.setTextSize(11*u); p.setColor(fg);
            c.drawText(label,b.centerX(),b.top+13*u,p);
            float l=b.left+5*u,r=b.right-9*u,t=b.top+18*u,bot=b.top+76*u;
            if(soc>0) {
                float fill=(r-l-6*u)*NatBatteryColor.fill(soc)/100f;
                int save=c.save();
                Path clip=new Path(); clip.addRoundRect(new RectF(l+3*u,t+3*u,r-3*u,bot-3*u),5*u,5*u,Path.Direction.CW);
                c.clipPath(clip);
                p.setColor(accent); p.setAlpha(60);
                c.drawRect(l+3*u,t+3*u,l+3*u+fill,bot-3*u,p); c.restoreToCount(save);
            }
            p.setColor(accent); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2*u);
            c.drawRoundRect(l,t,r,bot,8*u,8*u,p);
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(r+u,(t+bot)/2-9*u,r+5*u,(t+bot)/2+9*u,2*u,2*u,p);
            p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(40*u);
            String number=NatBatteryFormat.text(soc);
            float max=r-l-12*u;
            if(p.measureText(number)>max) p.setTextSize(p.getTextSize()*max/p.measureText(number));
            p.setColor(accent);
            c.drawText(number,(l+r)/2,(t+bot)/2-(p.ascent()+p.descent())/2-(soc<0?5*u:0),p);
            if(soc<0) {
                p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(12*u); p.setColor(accent);
                c.drawText(thai?"ต้องชาร์จ":"Charge required",(l+r)/2,b.top+71*u,p);
            }
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
