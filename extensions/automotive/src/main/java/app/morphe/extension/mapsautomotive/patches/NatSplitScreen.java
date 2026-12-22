package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.lang.ref.WeakReference;

/** Dedicated native viewport, with a separately owned dashboard and footer.
 * Never reparent the renderer. Restore native layout on unverified geometry.
 */
final class NatSplitScreen {
 private static final String OWN="nat_v201_overlay";
 private static final WeakHashMap<Activity,State> states=new WeakHashMap<>();
 private static volatile Motion sample;
 private static final class Motion {final long at;final double speed;Motion(long t,double s){at=t;speed=s;}}
 static void observe(long at,double speed){sample=new Motion(at,speed);}
 static boolean active(Activity a){return attached(states.get(a));}
 private static boolean attached(State s){
  return s!=null&&s.host!=null&&s.nativeView!=null&&s.nativeView.getParent()==s.host
    &&s.footer!=null&&s.footer.getParent()==s.host
    &&matchesAttachment(s,s.navigation,NatSplitMath.NAVIGATION)&&matchesAttachment(s,s.panel,NatSplitMath.BYD)
    &&(s.cockpit.has('C')?s.control!=null&&s.control.getParent()==s.host:s.control==null);
 }
 private static boolean matchesAttachment(State s,View v,int flag){
  return NatSplitMath.has(s.layout,flag)?v!=null&&v.getParent()==s.host:v==null;
 }
 static boolean ownsRoot(View root){
  if(root==null)return false;
  for(State s:states.values())if(attached(s)&&s.panel!=null&&s.host.getRootView()==root)return true;
  return false;
 }
 static Rect mapBounds(View root){
  for(State s:states.values())if(attached(s)&&s.host.getRootView()==root){Rect b=new Rect();if(s.nativeView.getGlobalVisibleRect(b))return b;}
  return null;
 }
 static String aliGps(Activity a){
  State s=states.get(a);
  return s==null?"":s.location.status(android.os.SystemClock.elapsedRealtime());
 }
 static boolean gpsSignalLost(Activity a){
  State s=states.get(a);return s!=null&&s.gpsWasLost;
 }
 static boolean enabled(Activity a){State s=states.get(a);return s!=null&&s.requested;}
 static String status(Activity a){State s=states.get(a);return s==null?"Waiting for map":s.reason;}
 static void toggle(Activity a){if(enabled(a))choose(a,0);else layoutMenu(a);}
 static void temporaryToggle(Activity a){
  State s=state(a);boolean enabled=s.requested;
  restore(s);s.requested=!enabled;
  
  s.blocked=null;s.retryAt=0;
 }
 private static State state(Activity a){
  State s=states.get(a);
  if(s==null){s=new State();states.put(a,s);}
  return s;
 }
 private static NatCockpitLayout savedLayout(Activity a){
  String order=NatCockpitUi.prefs(a).getString("order",null);
  if(order!=null)return NatCockpitLayout.parse(order);
  android.content.SharedPreferences old=customPrefs(a);
  return old.contains("layout_v50")?NatCockpitLayout.legacy(old.getInt("layout_v50",2)):NatCockpitLayout.parse(NatCockpitLayout.DEFAULT_ORDER);
 }
 static void layoutMenu(Activity a){
  if(a==null||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;
  State s=state(a);
  NatCockpitLayout current=s.resumeChecked?s.cockpit:savedLayout(a);
  String[] choices={"Map | Nav | BYD · 60:20:20","Map | BYD · 80:20","Map | Nav · 80:20",
      "BYD | Map · 20:80","Nav | Map · 20:80","Full Map · 100%","จัดแผงเพิ่มเติม"};
  String[] orders={"MND","MD","MN","DM","NM","M"};
  NatCockpitStyle.dialog(a).setTitle("Screen Layout").setItems(choices,(dialog,index)->{
   if(index<orders.length)chooseCockpit(a,NatCockpitLayout.parse(orders[index]));
   else a.getWindow().getDecorView().post(()->NatUiInteraction.whenEditable(a,
       ()->NatCockpitUi.layoutEditor(a,current,layout->chooseCockpit(a,layout))));
  }).setNegativeButton("ปิด",null).show();
 }
 private static void choose(Activity a,int layout){chooseCockpit(a,NatCockpitLayout.legacy(layout));}
 private static void chooseCockpit(Activity a,NatCockpitLayout layout){
  if(a.isFinishing()||a.isDestroyed())return;
  State s=state(a);
  if(!NatCockpitUi.save(a,"order",layout.order))return;
  s.cockpit=layout;s.layout=layout.flags();s.layoutDirty=true;s.requested=true;s.resumeChecked=true;
  s.blocked=null;s.retryAt=0;
  View root=a.getWindow().peekDecorView();
  if(root!=null&&a.hasWindowFocus())refresh(a,root);
 }
 private static void refreshChrome(Activity a,State s){
  s.layoutDirty=true;
  View root=a.getWindow().peekDecorView();
  if(root!=null&&a.hasWindowFocus())refresh(a,root);
 }
 private static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
 private static final class State {int failStreak;long lastFail;
  FrameLayout host;View nativeView;FrameLayout.LayoutParams original,applied;
  LinearLayout panel,navigation,footer,detailsBody,header;TextView headerStatus,headerSoc,fullArrival,footerVoltage;ScrollView bydDetails;AlertDialog detailsDialog;TextView[] wheelValues;NatBatteryCardView navCurrent,navDestination,navZoomGauge,navZoomSource;TextView nextTurn,navDetail,navRoute,navDistance,navDuration,navPlan;TextView maneuverIcon;TextView[] stepIcon,stepText,stepDistance;LinearLayout[] stepRows;TextView stepsEmpty;String[] arrowKeys;TextView driverSummary;Button smartButton;TextView soc,arrival,arrivalLabel,speed,power,remaining,rate,distance,eta,gps,byd,heading;
  ImageView hero;FrameLayout heroFrame;LinearLayout zoomCard;TextView zoomTitle,zoomValue,zoomHint,zoomSource,zoomLabel;NatBatteryCardView zoomBattery;TextView todayDuration,todayRate,todayPerKm;TextView range,sdkRange,learnedRate,odo,acDriver,acPassenger,todayKm,todayEnergy,tariff,todayCost,dayNote,outside,battTemp,motorTemp,thermalStatus,soh,battery12v,tyreFront,tyreRear;
  WeakReference<View> blocked;int blockedW,blockedH;
  long navReadAt=-1,uiAt=-1,navChangedAt=-1,routeChangedAt=-1;
  String lastRoute;
  NatChargingRescue rescue;
  LinearLayout normalMetrics,modules;
  int mapHeight;
  TextView notice,thenTitle,footerNotice,navDiagnostic;
  int maneuverInput,maneuverRendered,viewCandidates,notificationCandidates;
  NatRouteBattery.Reading arrivalReading;
  TextView navArrivalLabel;
  long checkedCandidatesAt=-1;
  ScrollView navTimeline;
  NatNavigationDisplay navDisplay;
  boolean hadFix,hadVehicle,gpsWasLost;
  final NatNoticeBoard notices=new NatNoticeBoard();
  final java.util.Map<String,TextView> largeDisplayMetrics=new java.util.LinkedHashMap<>();
  NatCockpitLayout cockpit=NatCockpitLayout.parse("MD");boolean layoutDirty;
  WeakReference<View> mapsCard;
  NatBydControl control;NatBatteryCardView headerGauge;TextView headerGear,headerReady,headerSpeed;Button dockStations;
  NatDashboardModel dashboard;String dashboardShown;
  int layout;
  long bearingAt=-1,started,lastEvidence=-1,retryAt;
  long forecastAt=-1,forecastSession=-1,forecastVersion=-1;double forecastEnergy=Double.NaN,forecastKm=Double.NaN;int forecastSoc;WeakReference<View> forecastPanel;
  int heroNormalHeight,heroZoomHeight;
  double bearing=Double.NaN,turn=Double.NaN;
  final NatHybridLocationEngine location=new NatHybridLocationEngine(fix->{
   long at=fix.getElapsedRealtimeNanos()/1000000;
   if(!fix.hasBearing()||!fix.hasSpeed()||
       (fix.hasBearingAccuracy()&&fix.getBearingAccuracyDegrees()>30)){
    bearingAt=-1;bearing=turn=Double.NaN;return;
   }
   turn=NatSplitMath.turn(bearing,fix.getBearing(),fix.getSpeed()*3.6,at-bearingAt);
   bearing=fix.getBearing();bearingAt=at;
  });

  boolean dark,requested,resumeChecked;String reason="Full Map (default)";
 }
 private static boolean shown(View v){return v!=null&&v.isShown()&&v.getAlpha()>0&&v.getWidth()>0&&v.getHeight()>0;}
 private static String id(View v){try{return v.getId()==View.NO_ID?"":v.getResources().getResourceEntryName(v.getId());}catch(RuntimeException ignored){return "";}}
 private static boolean evidence(View v,int depth,boolean renderer){
  if(v==null||depth>40||!shown(v)||NatMinimalEv.owned(v))return false;
  if("map_buttons_view_container".equals(id(v))||(renderer&&(v instanceof SurfaceView||v instanceof TextureView)))return true;
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(evidence(g.getChildAt(i),depth+1,renderer))return true;}return false;
 }
 private static boolean withinViewport(View v,View frame,int depth){
  if(depth>40||!shown(v)||NatMinimalEv.owned(v))return true;
  boolean target=v instanceof SurfaceView||v instanceof TextureView||"map_buttons_view_container".equals(id(v));
  if(target){
   int[] p=new int[2],q=new int[2];v.getLocationOnScreen(p);frame.getLocationOnScreen(q);
   // V5.6.0 (Claude): buttons NAT itself moved left are judged where Maps put them, not where NAT moved them.
   p[0]-=NatTeslaCards.movedBy(v);
   if(p[0]<q[0]-2||p[0]+v.getWidth()>q[0]+frame.getWidth()+2||p[1]<q[1]-2||p[1]+v.getHeight()>q[1]+frame.getHeight()+2)return false;
  }
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(!withinViewport(g.getChildAt(i),frame,depth+1))return false;}
  return true;
 }
 private static void remove(View v){if(v!=null&&v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);}
 private static void stopGps(State s){
  s.location.stop();
  s.bearingAt=-1;s.bearing=s.turn=Double.NaN;
 }
 /** V5.5.5 SI (Claude): Google Maps' own ETA / km / % card drawn at 70% (30% smaller), anchored to its
  *  bottom-left corner, so more of the map shows. Layout is untouched; only the drawing scale changes. */
 static final float MAPS_CARD_SCALE=.7f;
 private static void shrinkMapsCard(State s,View panel){
  View previous=s.mapsCard==null?null:s.mapsCard.get();
  if(previous!=null&&previous!=panel)restoreMapsCard(s);
  if(panel==null||panel.getWidth()<=0)return;
  if(panel.getScaleX()!=MAPS_CARD_SCALE){
   panel.setPivotX(panel.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?panel.getWidth():0);
   panel.setPivotY(panel.getHeight());panel.setScaleX(MAPS_CARD_SCALE);panel.setScaleY(MAPS_CARD_SCALE);
  }
  s.mapsCard=new WeakReference<>(panel);
 }
 private static void restoreMapsCard(State s){
  View card=s.mapsCard==null?null:s.mapsCard.get();
  if(card!=null){card.setScaleX(1f);card.setScaleY(1f);}
  s.mapsCard=null;
 }
 private static void removeUi(State s){
  restoreMapsCard(s);
  if(s.detailsDialog!=null)s.detailsDialog.dismiss();
  remove(s.control);s.control=null;s.headerGear=s.headerReady=s.headerSpeed=null;s.headerGauge=null;s.dockStations=null;s.dashboard=null;s.dashboardShown=null;
  remove(s.header);s.header=null;s.headerStatus=s.headerSoc=s.fullArrival=s.footerVoltage=s.navArrivalLabel=null;s.bydDetails=null;s.wheelValues=null;s.navCurrent=s.navDestination=s.navZoomGauge=s.navZoomSource=null;
  if(s.rescue!=null){s.rescue.closeDetails();remove(s.rescue.view);}s.rescue=null;s.normalMetrics=s.modules=null;s.notice=s.thenTitle=s.footerNotice=null;s.largeDisplayMetrics.clear();
  s.navTimeline=null;s.navDiagnostic=null;s.maneuverInput=s.maneuverRendered=s.viewCandidates=s.notificationCandidates=0;
  s.checkedCandidatesAt=-1;
  remove(s.panel);remove(s.navigation);remove(s.footer);s.panel=s.navigation=s.footer=s.detailsBody=null;s.nextTurn=s.navDetail=s.navRoute=s.navDistance=s.navDuration=s.navPlan=s.maneuverIcon=s.stepsEmpty=null;s.stepIcon=s.stepText=s.stepDistance=null;s.stepRows=null;s.arrowKeys=null;s.navReadAt=s.navChangedAt=s.routeChangedAt=-1;s.lastRoute=null;s.hero=null;s.heroFrame=null;s.zoomCard=null;s.zoomBattery=null;s.zoomTitle=s.zoomValue=s.zoomHint=s.zoomSource=s.zoomLabel=null;s.todayDuration=s.todayRate=s.todayPerKm=null;s.smartButton=null;s.driverSummary=null;
  s.range=s.sdkRange=s.learnedRate=s.odo=s.acDriver=s.acPassenger=s.todayKm=s.todayEnergy=s.tariff=s.todayCost=s.dayNote=s.outside=s.battTemp=s.motorTemp=s.thermalStatus=s.soh=s.battery12v=s.tyreFront=s.tyreRear=null;
  s.soc=s.arrival=s.arrivalLabel=s.speed=s.power=s.remaining=s.rate=s.distance=s.eta=s.gps=s.byd=s.heading=null;
 }
 private static void restore(State s){
  stopGps(s);removeUi(s);
  try{
   if(s.nativeView!=null&&s.nativeView.getParent()==s.host&&s.original!=null&&s.applied!=null){
    ViewGroup.LayoutParams raw=s.nativeView.getLayoutParams();
    if(raw==s.applied)s.nativeView.setLayoutParams(s.original);
    else if(raw instanceof FrameLayout.LayoutParams){
     FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)raw;
     if(NatSplitMath.ownsGeometry(lp.width,lp.height,lp.gravity,s.applied.width,s.applied.height,s.applied.gravity)){
      FrameLayout.LayoutParams back=new FrameLayout.LayoutParams(lp);
      back.width=s.original.width;back.height=s.original.height;back.gravity=s.original.gravity;
      if(lp.topMargin==s.applied.topMargin)back.topMargin=s.original.topMargin;
      if(lp.leftMargin==s.applied.leftMargin)back.leftMargin=s.original.leftMargin;
      s.nativeView.setLayoutParams(back);
     }
    }
   }
  }catch(RuntimeException error){ReportLog.w("NatSplitScreen","Native restore failed",error);}
  finally{s.host=null;s.nativeView=null;s.original=s.applied=null;s.lastEvidence=-1;}
 }
 private static void fail(State s,String reason,boolean block,int w,int h){
  // V5.6.1: never leave the plain Google Maps screen up. Every failure (including geometry/exception)
  // re-attaches the NAT dashboard automatically; repeated failures back off up to 10 s instead of blocking.
  restore(s);
  s.blocked=null;
  s.requested=true;
  long now=SystemClock.elapsedRealtime();
  s.failStreak=(now-s.lastFail<15000)?Math.min(s.failStreak+1,5):1;s.lastFail=now;
  s.retryAt=now+(block?Math.min(10000,2000L*s.failStreak):1200);
  if(!reason.equals(s.reason))ReportLog.i("NatSplitScreen",reason);
  s.reason=reason;
 }
 static void pauseForPower(){for(State s:states.values())stopGps(s);}
 static void suspend(Activity a){View root=a.getWindow().peekDecorView();if(root!=null)NatNavigationCard.invalidateSplitRead(root);State s=states.get(a);if(s!=null)stopGps(s);}
 static void clear(Activity a){View root=a.getWindow().peekDecorView();if(root!=null)NatNavigationCard.invalidateSplitRead(root);State s=states.remove(a);if(s!=null)restore(s);}
 static void refresh(Activity a,View root){
  if(a==null)return;if(a.isDestroyed()||a.isFinishing()){clear(a);return;}
  State s=state(a);
  if(!s.resumeChecked&&a.hasWindowFocus()){s.resumeChecked=true;s.cockpit=savedLayout(a);s.layout=s.cockpit.flags();s.requested=!NatMinimalEv.evMode(a);}
  if(!SafeMode.on(a,SafeMode.BYD_BATTERY)){if(s.nativeView!=null)restore(s);else stopGps(s);return;}
  if(!enabled(a)||!NatMinimalEv.enabled(a)){
   if(s.nativeView!=null)restore(s);
   if(root!=null&&a.hasWindowFocus())s.location.update(a,SystemClock.elapsedRealtime());else stopGps(s);
   return;
  }
  if(root==null||!a.hasWindowFocus()){suspend(a);return;}
  try{
   View content=a.findViewById(android.R.id.content);
   if(!(content instanceof FrameLayout)){fail(s,"Full Map: content is not FrameLayout",false,0,0);return;}
   FrameLayout h=(FrameLayout)content;int w=h.getWidth(),height=h.getHeight();
   int mapW=s.cockpit.width(w,'M'),mapLeft=s.cockpit.left(w,'M'),footer=dp(a,3),header=dp(a,44);
   int mapH=NatSplitMath.viewportHeight(height,footer+header,dp(a,260));
   int navWidth=s.cockpit.width(w,'N');
   int bydWidth=s.cockpit.width(w,'D');
   if(!s.cockpit.fits(w,height,dp(a,260),dp(a,150))||mapH==0){fail(s,"Full Map: viewport too small for safe split",false,w,height);return;}
   long now=SystemClock.elapsedRealtime();
   boolean ownedViewport=s.nativeView!=null&&s.host==h&&s.nativeView.getParent()==h&&s.nativeView.getLayoutParams()==s.applied;
   boolean geometryChanged=ownedViewport&&(s.applied.width!=mapW||s.applied.height!=mapH
       ||s.applied.leftMargin!=mapLeft||s.applied.topMargin!=header);
   if(ownedViewport&&(s.layoutDirty||geometryChanged)){
    removeUi(s);
    if(geometryChanged){
     s.applied.width=mapW;s.applied.leftMargin=mapLeft;s.applied.height=mapH;s.applied.topMargin=header;
     s.nativeView.setLayoutParams(s.applied);
    }
    build(a,s,navWidth,bydWidth,mapH,header,footer);
    s.layoutDirty=false;s.started=s.lastEvidence=now;
   }
   if(s.nativeView!=null){
    if(s.host!=h||!attached(s)||s.nativeView.getLayoutParams()!=s.applied){
     fail(s,"Native view changed; recovering on next map scan",false,w,height);return;
    }
    if(s.applied.width!=mapW||s.applied.height!=mapH||s.applied.topMargin!=header||s.applied.leftMargin!=mapLeft){fail(s,"Viewport resized; rebuilding",false,w,height);return;}
    boolean seen=evidence(s.nativeView,0,true);
    if(seen)s.lastEvidence=now;
    if(!NatSplitMath.keepViewport(seen,now,s.lastEvidence)){fail(s,"Full Map: map renderer no longer visible",false,w,height);return;}
    if(now-s.started>2000){
     if(!NatSplitMath.geometry(s.nativeView.getWidth(),s.nativeView.getHeight(),mapW,mapH,2)||
        (s.panel!=null&&!NatSplitMath.geometry(s.panel.getWidth(),s.panel.getHeight(),bydWidth,mapH,2))||
        (s.navigation!=null&&!NatSplitMath.geometry(s.navigation.getWidth(),s.navigation.getHeight(),navWidth,mapH,2))||
        !NatSplitMath.geometry(s.footer.getWidth(),s.footer.getHeight(),w,footer,2)||
        !withinViewport(s.nativeView,s.nativeView,0)||!disjoint(s)){
      fail(s,"Full Map: renderer / native controls failed geometry check; toggle Split to retry",true,w,height);return;
     }
    }
    // Rebuild only our views for a theme change; keep the renderer and battery source intact.
    if(s.dark!=ColorScheme.nightColors(a)){removeUi(s);build(a,s,navWidth,bydWidth,mapH,header,footer);s.started=now;}
   }else{
    if(now<s.retryAt)return;
    View child=null;
    for(int i=0;i<h.getChildCount();i++){View v=h.getChildAt(i);if(NatMinimalEv.owned(v))continue;if(child!=null){s.reason="Full Map: multiple native children";return;}child=v;}
    if(child==null||!evidence(child,0,false)||!(child.getLayoutParams() instanceof FrameLayout.LayoutParams)){s.reason="Full Map: waiting for recognized native map";return;}
    if(s.blocked!=null&&s.blocked.get()==child&&s.blockedW==w&&s.blockedH==height)return;
    FrameLayout.LayoutParams old=(FrameLayout.LayoutParams)child.getLayoutParams();
    if(old.width!=-1||old.height!=-1||old.leftMargin!=0||old.rightMargin!=0||old.topMargin!=0||old.bottomMargin!=0||
       h.getPaddingLeft()!=0||h.getPaddingRight()!=0||h.getPaddingTop()!=0||h.getPaddingBottom()!=0){s.reason="Full Map: unsupported native layout params";return;}
    NatMinimalEv.clear(a);
    s.host=h;s.nativeView=child;s.original=old;s.applied=new FrameLayout.LayoutParams(old);
    s.applied.width=mapW;s.applied.height=mapH;s.applied.leftMargin=mapLeft;s.applied.topMargin=header;s.applied.gravity=Gravity.TOP|Gravity.LEFT;
    s.layoutDirty=false;
    s.started=s.lastEvidence=now;child.setLayoutParams(s.applied);
    build(a,s,navWidth,bydWidth,mapH,header,footer);
    s.reason="Split attached; awaiting geometry check";
   }
   s.location.update(a,now);
   if(now-s.started>2000)s.reason="Native viewport "+mapW+"px | Navigation "+(s.navigation!=null?"ON":"OFF")
       +" | BYD "+(s.panel!=null?"ON":"OFF");
  }catch(RuntimeException e){fail(s,"Full Map: split exception; restored",true,s.host==null?0:s.host.getWidth(),s.host==null?0:s.host.getHeight());ReportLog.w("NatSplitScreen","Split layout restored",e);}
 }
 private static boolean disjoint(State s){
  List<Rect> bounds=new ArrayList<>();
  for(View view:new View[]{s.nativeView,s.footer,s.panel,s.navigation,s.control}){
   if(view==null)continue;
   Rect next=new Rect();if(!view.getGlobalVisibleRect(next))return false;
   for(Rect other:bounds)if(Rect.intersects(next,other))return false;
   bounds.add(next);
  }
  return true;
 }
 private static int fg(State s){return NatCockpitStyle.primary(s.dark);}
 private static int muted(State s){return NatCockpitStyle.secondary(s.dark);}
 private static int card(State s){return NatCockpitStyle.raised(s.dark);}
 private static int surface(State s){return NatCockpitStyle.surface(s.dark);}
 private static int green(State s){return NatCockpitStyle.green(s.dark);}
 private static int accent(boolean dark){return NatCockpitStyle.accent(dark);}
 private static int blue(State s){return accent(s.dark);}
 private static int divider(State s){return NatCockpitStyle.divider(s.dark);}
 private static final int PANEL_PADDING=8, CARD_RADIUS=NatCockpitStyle.RADIUS, TURN_ARROW=24;
 private static GradientDrawable bg(Context c,int color,int edge,int radius){
  return NatCockpitStyle.rounded(c,color,edge,radius);
 }
 private static TextView text(Context c,String value,int sp,int color,boolean bold){
  TextView v=new TextView(c);v.setText(value);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER);v.setIncludeFontPadding(false);
  if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);v.setFontFeatureSettings("tnum");return v;
 }
 private static LinearLayout vertical(Context c){LinearLayout x=new LinearLayout(c);x.setOrientation(LinearLayout.VERTICAL);return x;}
 private static LinearLayout row(Context c){LinearLayout x=new LinearLayout(c);x.setOrientation(LinearLayout.HORIZONTAL);return x;}
 private static void add(LinearLayout host,View child,int height){host.addView(child,new LinearLayout.LayoutParams(-1,height));}
 private static TextView metric(Activity a,State s,LinearLayout row,String id,String name,int accent,boolean battery,boolean arrival){
  LinearLayout cell=vertical(a);cell.setGravity(Gravity.CENTER);cell.setPadding(dp(a,4),dp(a,5),dp(a,4),dp(a,5));
  boolean primary="range".equals(id)||"sdkRange".equals(id)||"speed".equals(id)||"power".equals(id);
  cell.setBackgroundColor(Color.TRANSPARENT);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(a,2),dp(a,2),dp(a,2),dp(a,2));row.addView(cell,lp);
  TextView label=text(a,name,battery?13:12,muted(s),false);
  label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
  label.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);add(cell,label,dp(a,28));
  NatBatteryCardView gauge=battery?new NatBatteryCardView(a,110):null;
  if(gauge!=null){gauge.showSignatureReading();label.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);}
  TextView value=gauge==null?text(a,"—",21,accent,true):gauge.value;
  if(gauge==null){
   // V5.5.5 SI (Claude): two lines so a long unit (kWh/100 km) wraps under the number instead of being cut.
   value.setSingleLine(false);value.setMaxLines(2);value.setLineSpacing(0,.9f);
   value.setAutoSizeTextTypeUniformWithConfiguration(11,"power".equals(id)?62:primary?44:22,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  }
  label.setTag("nat_metric_caption");value.setTag(id);s.largeDisplayMetrics.put(id,value);
  cell.addView(gauge==null?value:gauge,new LinearLayout.LayoutParams(-1,0,1));if(arrival)s.arrivalLabel=label;
  cell.setClickable(true);cell.setFocusable(true);cell.setTooltipText("แตะเพื่อขยาย "+name);cell.setOnClickListener(v->zoom(a,s,label,value));return value;
 }
 private static void zoom(Activity a,State s,TextView label,TextView value){
  if(s.panel==null||!active(a)||s.zoomCard==null)return;
  if(s.detailsDialog!=null&&s.bydDetails!=null&&s.bydDetails.isAttachedToWindow()){
   s.detailsDialog.dismiss();
   afterSettings(a,()->zoom(a,s,label,value),8);
   return;
  }
  if(!a.hasWindowFocus())return;
  if(s.zoomSource==value){clearLargeDisplay(a,s);return;}
  customPrefs(a).edit().putString("large_display_id",(String)value.getTag()).remove("large_display_metric").apply();
  showLargeDisplay(s,label,value);
 }
 private static void restoreLargeDisplay(Activity a,State s){
  android.content.SharedPreferences prefs=customPrefs(a);
  String id=prefs.getString("large_display_id",null);
  if(id==null){
   String[] legacy={"soc","arrival","range","speed","odo","todayEnergy","battTemp","todayCost","outside","motorTemp","remaining","rate"};
   int index=prefs.getInt("large_display_metric",-1);
   if(index>=0&&index<legacy.length){
    id=legacy[index];prefs.edit().putString("large_display_id",id).remove("large_display_metric").apply();
   }
  }
  TextView value=s.largeDisplayMetrics.get(id);
  if(value!=null&&value.isAttachedToWindow()&&metricCell(value) instanceof LinearLayout){
   View label=((LinearLayout)metricCell(value)).findViewWithTag("nat_metric_caption");
   if(label instanceof TextView)showLargeDisplay(s,(TextView)label,value);
  }
 }
 private static void clearLargeDisplay(Activity a,State s){
  customPrefs(a).edit().remove("large_display_id").remove("large_display_metric").apply();
  closeZoom(s);
 }
 private static void showLargeDisplay(State s,TextView label,TextView value){
  s.zoomLabel=label;s.zoomSource=value;if(s.heroFrame!=null){ViewGroup.LayoutParams lp=s.heroFrame.getLayoutParams();lp.height=s.heroZoomHeight;s.heroFrame.setLayoutParams(lp);}s.hero.setVisibility(View.INVISIBLE);s.zoomCard.setVisibility(View.VISIBLE);refreshZoom(s);
  if(android.animation.ValueAnimator.areAnimatorsEnabled()){
   s.zoomCard.animate().cancel();s.zoomCard.setAlpha(.82f);s.zoomCard.animate().alpha(1f).setDuration(140).start();
  }
 }
 private static void closeZoom(State s){s.zoomSource=s.zoomLabel=null;if(s.heroFrame!=null){ViewGroup.LayoutParams lp=s.heroFrame.getLayoutParams();if(lp!=null){lp.height=s.heroNormalHeight;s.heroFrame.setLayoutParams(lp);}}if(s.zoomCard!=null){s.zoomCard.animate().cancel();s.zoomCard.setAlpha(1f);s.zoomCard.setVisibility(View.GONE);}if(s.hero!=null)s.hero.setVisibility(View.VISIBLE);}
 private static void refreshZoom(State s){
  if(s.zoomSource==null||s.zoomLabel==null||s.zoomCard==null)return;
  set(s.zoomTitle,s.zoomLabel.getText().toString());
  boolean battery=s.zoomSource.getParent() instanceof NatBatteryCardView;
  s.zoomBattery.setVisibility(battery?View.VISIBLE:View.GONE);
  s.zoomValue.setVisibility(battery?View.GONE:View.VISIBLE);
  if(battery){s.zoomBattery.mirror((NatBatteryCardView)s.zoomSource.getParent());s.zoomBattery.setArtworkVisible(s.dashboard==null||s.dashboard.batteryArt);}
  else {set(s.zoomValue,s.zoomSource.getText().toString());s.zoomValue.setTextColor(s.zoomSource.getCurrentTextColor());}
  String value=s.zoomSource.getText().toString();
  String description=s.zoomTitle.getText()+" "+value+" แตะเพื่อปิด";
  if(!description.contentEquals(s.zoomCard.getContentDescription()==null?"":s.zoomCard.getContentDescription()))
   s.zoomCard.setContentDescription(description);
 }
 private static Button action(Activity a,State s,LinearLayout parent,String name,int symbol,Runnable callback){
  Button b=new Button(a);b.setText(name);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(fg(s));b.setGravity(Gravity.CENTER);b.setMinHeight(dp(a,48));b.setMinimumHeight(dp(a,48));
  b.setPadding(dp(a,4),0,dp(a,4),0);b.setSingleLine(true);b.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  b.setBackground(new android.graphics.drawable.RippleDrawable(
      android.content.res.ColorStateList.valueOf(s.dark?0x33ffffff:0x22000000),null,bg(a,0xffffffff,0,8)));
  Icon icon=new Icon(symbol,fg(s));icon.setBounds(0,0,dp(a,NatCockpitStyle.ICON),dp(a,NatCockpitStyle.ICON));b.setCompoundDrawablesRelative(icon,null,null,null);b.setCompoundDrawablePadding(dp(a,3));
  b.setContentDescription(name);b.setTooltipText(name);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(a,3),dp(a,3),dp(a,3),dp(a,3));parent.addView(b,lp);
  b.setOnClickListener(v->{try{callback.run();}catch(RuntimeException e){ReportLog.w("NatSplitScreen","Action unavailable: "+name,e);Toast.makeText(a,"NAT action unavailable",Toast.LENGTH_SHORT).show();}});
  return b;
 }
 private static void build(Activity a,State s,int navWidth,int bydWidth,int mapH,int headerH,int footerH){
  s.navDisplay=NatNavigationDisplay.read(a);
  s.dark=ColorScheme.nightColors(a);
  s.rescue=new NatChargingRescue(a,fg(s),muted(s),s.dark,NatSplitMath.has(s.layout,NatSplitMath.BYD));s.rescue.view.setTag(OWN);
  if(NatSplitMath.has(s.layout,NatSplitMath.BYD))buildByd(a,s,bydWidth,mapH,headerH);
  if(NatSplitMath.has(s.layout,NatSplitMath.NAVIGATION))buildNavigation(a,s,navWidth,mapH,headerH);
  if(s.cockpit.has('C')){
   s.control=new NatBydControl(a,s.dark);s.control.setTag(OWN);
   s.control.setBackground(bg(a,NatCockpitUi.panelColor(a,s.dark),divider(s),14));
   panelSelector(a,s,s.control,'C',"BYD Control");
   s.host.addView(s.control,panelFrame(s,'C',mapH,headerH));
  }
  if(s.modules==null){
   FrameLayout.LayoutParams rescueParams=new FrameLayout.LayoutParams(Math.min(dp(a,320),s.cockpit.width(s.host.getWidth(),'M')/2),Math.min(mapH/2,dp(a,400)),Gravity.LEFT|Gravity.BOTTOM);
   rescueParams.bottomMargin=footerH;rescueParams.leftMargin=s.cockpit.left(s.host.getWidth(),'M');
   s.host.addView(s.rescue.view,rescueParams);
  }
  buildHeader(a,s,headerH);
  buildFooter(a,s,footerH);
 }
 private static FrameLayout.LayoutParams panelFrame(State s,char type,int mapHeight,int headerHeight){
  int total=s.host.getWidth();
  FrameLayout.LayoutParams frame=new FrameLayout.LayoutParams(s.cockpit.width(total,type),mapHeight,Gravity.TOP|Gravity.LEFT);
  frame.topMargin=headerHeight;frame.leftMargin=s.cockpit.left(total,type);return frame;
 }
 private static void panelSelector(Activity a,State s,LinearLayout panel,char type,String label){
  Button selector=new Button(a);selector.setAllCaps(false);selector.setText(label+"  ▾");selector.setSingleLine(true);
  selector.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  NatCockpitStyle.action(selector,s.dark,false);
  panel.addView(selector,0,new LinearLayout.LayoutParams(-1,dp(a,48)));
  selector.setOnClickListener(v->NatCockpitUi.panelMenu(a,type,to->chooseCockpit(a,to=='X'
      ?NatCockpitLayout.parse(s.cockpit.order.replace(String.valueOf(type),"")):s.cockpit.replace(type,to))));
 }
 private static void buildByd(Activity a,State s,int width,int mapH,int headerH){
  LinearLayout panel=vertical(a);panel.setTag(OWN);panel.setBackgroundColor(surface(s));panel.setPadding(dp(a,8),dp(a,10),dp(a,8),dp(a,8));s.panel=panel;
  panel.setBackground(bg(a,NatCockpitUi.panelColor(a,s.dark),divider(s),14));
  panelSelector(a,s,panel,'D',"BYD Dashboard");
  LinearLayout normal=vertical(a);s.normalMetrics=normal;
  panel.addView(normal,new LinearLayout.LayoutParams(-1,0,1));
  s.hero=new ImageView(a);s.hero.setScaleType(ImageView.ScaleType.FIT_CENTER);
  s.hero.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  s.hero.setBackgroundColor(Color.TRANSPARENT);s.hero.setClipToOutline(true);
  int heroH=0;s.heroNormalHeight=0;s.heroZoomHeight=Math.min(dp(a,130),mapH/3);
  s.heroFrame=new FrameLayout(a);add(normal,s.heroFrame,heroH);s.heroFrame.addView(s.hero,new FrameLayout.LayoutParams(-1,-1));
  s.zoomCard=vertical(a);s.zoomCard.setGravity(Gravity.CENTER);s.zoomCard.setPadding(dp(a,6),dp(a,3),dp(a,6),dp(a,3));s.zoomCard.setBackground(bg(a,card(s),0,CARD_RADIUS));
  s.zoomTitle=text(a,"",16,fg(s),true);s.zoomTitle.setSingleLine(true);s.zoomTitle.setAutoSizeTextTypeUniformWithConfiguration(11,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);add(s.zoomCard,s.zoomTitle,dp(a,23));
  s.zoomValue=text(a,"—",48,fg(s),true);s.zoomValue.setMaxLines(2);s.zoomValue.setAutoSizeTextTypeUniformWithConfiguration(16,64,1,android.util.TypedValue.COMPLEX_UNIT_SP);s.zoomCard.addView(s.zoomValue,new LinearLayout.LayoutParams(-1,0,1));
  s.zoomBattery=new NatBatteryCardView(a,72);s.zoomBattery.showApprovedBolt();
  LinearLayout.LayoutParams batteryZoom=new LinearLayout.LayoutParams(-1,0,1);
  batteryZoom.setMargins(dp(a,12),0,dp(a,12),0);s.zoomCard.addView(s.zoomBattery,batteryZoom);
  s.zoomBattery.setVisibility(View.GONE);
  s.zoomHint=text(a,"แตะเพื่อปิด ×",12,muted(s),false);add(s.zoomCard,s.zoomHint,dp(a,18));
  s.heroFrame.addView(s.zoomCard,new FrameLayout.LayoutParams(-1,-1));s.zoomCard.setVisibility(View.GONE);s.zoomCard.setClickable(true);s.zoomCard.setFocusable(true);s.zoomCard.setOnClickListener(v->clearLargeDisplay(a,s));
  
  s.heading=text(a,"—",11,muted(s),true);
  s.heading.setSingleLine(true);
  s.heading.setAutoSizeTextTypeUniformWithConfiguration(9,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(-1,dp(a,20));
  headingParams.setMargins(dp(a,4),dp(a,1),dp(a,4),dp(a,2));
  normal.addView(s.heading,headingParams);s.heading.setVisibility(View.GONE);
  LinearLayout batteries=row(a);add(normal,batteries,Math.max(dp(a,100),mapH*34/100));
  s.soc=metric(a,s,batteries,"soc","แบตเตอรี่ปัจจุบัน",green(s),true,false);
  s.arrival=metric(a,s,batteries,"arrival","ARRIVAL BATTERY",green(s),true,true);
  ((View)metricCell(s.soc)).setVisibility(View.GONE);
  LinearLayout rangeAndSpeed=row(a);
  s.range=metric(a,s,rangeAndSpeed,"range","NAT Real Range",green(s),false,false);
  s.speed=metric(a,s,rangeAndSpeed,"speed","ความเร็ว",fg(s),false,false);
  // Battery cards remain outside the scrollable details, even on smaller displays.
  ScrollView details=new ScrollView(a);details.setFillViewport(true);normal.addView(details,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout body=vertical(a);s.detailsBody=body;details.addView(body,new ScrollView.LayoutParams(-1,-2));
  s.driverSummary=text(a,"",14,fg(s),true);s.driverSummary.setGravity(Gravity.START);s.driverSummary.setPadding(dp(a,6),dp(a,6),dp(a,6),dp(a,6));add(body,s.driverSummary,-2);s.driverSummary.setVisibility(View.GONE);
  int metricsH=dp(a,58);
  section(a,s,body,"พลังงานและการขับขี่");
  LinearLayout rangeEvidence=row(a);rangeEvidence.setTag("nat_custom_range");add(body,rangeEvidence,metricsH);
  s.sdkRange=metric(a,s,rangeEvidence,"sdkRange","BYD SDK Range",muted(s),false,false);
  s.learnedRate=metric(a,s,rangeEvidence,"learnedRate","Learned Consumption",fg(s),false,false);
  LinearLayout m1=row(a);m1.setTag("nat_custom_power");add(body,m1,metricsH);s.odo=metric(a,s,m1,"odo","เลขไมล์สะสม ODO",fg(s),false,false);s.power=metric(a,s,m1,"power","POWER / REGEN",fg(s),false,false);
  LinearLayout m2=row(a);m2.setTag("nat_custom_forecast");add(body,m2,metricsH);s.remaining=metric(a,s,m2,"remaining","พลังงานที่ต้องใช้อีก",fg(s),false,false);s.rate=metric(a,s,m2,"rate","อัตราสิ้นเปลืองคาดการณ์",fg(s),false,false);
  LinearLayout m3=row(a);m3.setTag("nat_custom_route");add(body,m3,metricsH);s.distance=metric(a,s,m3,"distance","ระยะทาง (Maps)",fg(s),false,false);s.eta=metric(a,s,m3,"eta","ถึงเวลา (Maps)",fg(s),false,false);
  LinearLayout ac=row(a);ac.setTag("nat_custom_climate");add(body,ac,metricsH);s.acDriver=metric(a,s,ac,"acDriver","แอร์คนขับ",blue(s),false,false);s.acPassenger=metric(a,s,ac,"acPassenger","แอร์ผู้โดยสาร",blue(s),false,false);
  section(a,s,body,"ค่าไฟและการเดินทางวันนี้");
  LinearLayout daily=row(a);daily.setTag("nat_custom_daily");add(body,daily,metricsH);s.todayKm=metric(a,s,daily,"todayKm","ระยะจาก ODO ที่บันทึก",fg(s),false,false);s.todayEnergy=metric(a,s,daily,"todayEnergy","พลังงานสุทธิช่วงที่วัด",fg(s),false,false);
  LinearLayout costs=row(a);costs.setTag("nat_custom_cost");add(body,costs,metricsH);s.tariff=metric(a,s,costs,"tariff","ค่าไฟ / kWh",blue(s),false,false);s.todayCost=metric(a,s,costs,"todayCost","ค่าไฟช่วงที่วัด (ประมาณ)",green(s),false,false);
  View tariffCell=(View)s.tariff.getParent();
  tariffCell.setTooltipText("แตะเพื่อขยาย · กดค้างเพื่อแก้ไขอัตรา");
  tariffCell.setOnLongClickListener(v->{editTariff(a,s);return true;});
  LinearLayout todayMore=row(a);todayMore.setTag("nat_custom_daily");add(body,todayMore,metricsH);s.todayDuration=metric(a,s,todayMore,"todayDuration","เวลาขับที่บันทึก",fg(s),false,false);s.todayRate=metric(a,s,todayMore,"todayRate","สิ้นเปลืองช่วงที่วัด",fg(s),false,false);
  LinearLayout perKm=row(a);perKm.setTag("nat_custom_cost");add(body,perKm,metricsH);s.todayPerKm=metric(a,s,perKm,"todayPerKm","ค่าไฟช่วงที่วัด / km",green(s),false,false);
  s.dayNote=text(a,"รอข้อมูลรถ • เริ่มนับจากการเปิดแอปวันนี้",10,muted(s),false);add(body,s.dayNote,dp(a,34));
  section(a,s,body,"สุขภาพรถ");
  LinearLayout v1=row(a);v1.setTag("nat_custom_temperature");add(body,v1,metricsH);s.outside=metric(a,s,v1,"outside","อุณหภูมิภายนอก",fg(s),false,false);s.battTemp=metric(a,s,v1,"battTemp","แบตแรงดันสูง • เฉลี่ย",fg(s),false,false);
  LinearLayout thermal=row(a);add(body,thermal,metricsH);
  s.motorTemp=metric(a,s,thermal,"motorTemp","อุณหภูมิมอเตอร์",fg(s),false,false);
  s.thermalStatus=metric(a,s,thermal,"thermalStatus","สัญญาณอุณหภูมิ",fg(s),false,false);
  LinearLayout v3=row(a);v3.setTag("nat_custom_health");add(body,v3,metricsH);s.soh=metric(a,s,v3,"soh","SOH จาก BMS",green(s),false,false);s.byd=metric(a,s,v3,"byd","ข้อมูล BYD",fg(s),false,false);
  LinearLayout tyres=row(a);tyres.setTag("nat_custom_health");add(body,tyres,metricsH);
  s.tyreFront=metric(a,s,tyres,"tyreFront","TPMS หน้า · psi",fg(s),false,false);
  s.tyreRear=metric(a,s,tyres,"tyreRear","TPMS หลัง · psi",fg(s),false,false);
  section(a,s,body,"สถานะระบบ");
  LinearLayout m4=row(a);m4.setTag("nat_custom_gps");add(body,m4,metricsH);s.gps=metric(a,s,m4,"gps","GPS",fg(s),false,false);
  LinearLayout voltage=row(a);voltage.setTag("nat_voltage_status");add(body,voltage,metricsH);
  s.battery12v=metric(a,s,voltage,"battery12v","Battery 12V · ดูประวัติ",muted(s),false,false);
  View voltageCell=(View)s.battery12v.getParent();
  voltageCell.setTooltipText("เปิดประวัติ Battery 12V เมื่อจอด");
  voltageCell.setOnClickListener(v->NatSmartEvMenu.showBattery12v(a));
  s.bydDetails=details;
  remove(details);
  remove(batteries);
  ScrollView vehicleScroll=new ScrollView(a);vehicleScroll.setFillViewport(false);
  normal.addView(vehicleScroll,new LinearLayout.LayoutParams(-1,0,1));
  s.modules=vertical(a);s.mapHeight=mapH;vehicleScroll.addView(s.modules);
  LinearLayout detached=row(a);
  for(NatDashboardModel.Item item:NatDashboardModel.ITEMS){
   if(!s.largeDisplayMetrics.containsKey(item.id))metric(a,s,detached,item.id,item.label,fg(s),false,false);
  }
  ((View)metricCell(s.todayCost)).setOnLongClickListener(v->{editTariff(a,s);return true;});
  rebuildModules(a,s);
  Button customize=new Button(a);
  customize.setText("Customize Vehicle Dashboard");customize.setAllCaps(false);
  customize.setTextSize(12);customize.setTextColor(blue(s));customize.setBackgroundColor(Color.TRANSPARENT);
  add(normal,customize,dp(a,46));customize.setOnClickListener(v->dashboardSettings(a,s));
  s.host.addView(panel,panelFrame(s,'D',mapH,headerH));
  applyCustom(a,s);restoreLargeDisplay(a,s);
 }
 private static void dashboardSettings(Activity a,State s){
  NatDashboardSettings.show(a,()->{
   if(s.headerGauge!=null)s.headerGauge.setVisibility(NatDashboardSettings.header(a)?View.VISIBLE:View.GONE);
   if(s.modules!=null)rebuildModules(a,s);
  });
 }
 private static void rebuildModules(Activity a,State s){
  s.dashboard=NatDashboardSettings.load(a);s.dashboardShown=null;
  reflowModules(a,s);
 }
 private static void reflowModules(Activity a,State s){
  NatDashboardModel model=s.dashboard;
  if(model==null||s.modules==null)return;
  List<String> order=model.visible();
  order.removeIf(id->!s.largeDisplayMetrics.containsKey(id));
  String shown=String.join(",",order);
  if(shown.equals(s.dashboardShown))return;
  s.dashboardShown=shown;closeZoom(s);
  for(NatDashboardModel.Item item:NatDashboardModel.ITEMS){
   TextView value=s.largeDisplayMetrics.get(item.id);
   if(value!=null)remove((View)metricCell(value));
  }
  if(s.rescue!=null)remove(s.rescue.view);
  s.modules.removeAllViews();
  if(order.contains("soc")||order.contains("arrival")){
   LinearLayout batteries=row(a);
   add(s.modules,batteries,Math.max(dp(a,116),s.mapHeight*34/100));
   for(String id:new ArrayList<>(order))if("soc".equals(id)||"arrival".equals(id)){
    TextView value=s.largeDisplayMetrics.get(id);
    ((View)metricCell(value)).setVisibility(View.VISIBLE);
    promoteMetric(batteries,value);
   }
   order.remove("soc");order.remove("arrival");
  }
  for(int i=0;i<order.size();i++){
   String id=order.get(i);
   TextView value=s.largeDisplayMetrics.get(id);
   if(value==null)continue;
   LinearLayout line=row(a);
   int height="power".equals(id)?dp(a,model.large?110:87):dp(a,model.large?82:53);
   add(s.modules,line,height);
   ((View)metricCell(value)).setVisibility(View.VISIBLE);
   promoteMetric(line,value);
   if(!"power".equals(id)&&i+1<order.size()&&!"power".equals(order.get(i+1))){
    TextView next=s.largeDisplayMetrics.get(order.get(++i));promoteMetric(line,next);
   }
  }
  if(s.rescue!=null&&s.rescue.view.getParent()==null)s.modules.addView(s.rescue.view,new LinearLayout.LayoutParams(-1,-2));
  if(s.navPlan!=null&&s.navPlan.getParent()==null)add(s.modules,s.navPlan,dp(a,64));
  restoreLargeDisplay(a,s);
 }
 private static void promoteMetric(LinearLayout row,TextView value){
  LinearLayout cell=(LinearLayout)metricCell(value);
  remove(cell);row.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
  for(int index=0;index<cell.getChildCount();index++){
   View child=cell.getChildAt(index);
   if(child instanceof TextView)((TextView)child).setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
  }
 }
 private static void arrangeApprovedByd(Activity a,State s,LinearLayout normal,LinearLayout batteries,
                                        LinearLayout driving,ScrollView details,int mapH){
  s.bydDetails=details;
  remove(details);remove(batteries);remove(driving);remove(s.heroFrame);remove(s.heading);
  add(normal,batteries,Math.max(dp(a,48),mapH*15/100));
  add(normal,driving,Math.max(dp(a,59),mapH*18/100));
  LinearLayout speedCell=(LinearLayout)metricCell(s.speed);
  driving.removeView(speedCell);driving.addView(speedCell,0);
  for(TextView value:new TextView[]{s.speed,s.range}){
   LinearLayout cell=(LinearLayout)metricCell(value);
   TextView caption=(TextView)cell.findViewWithTag("nat_metric_caption");
   cell.removeView(caption);cell.addView(caption);
   value.setAutoSizeTextTypeUniformWithConfiguration(16,48,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   cell.setBackground(null);
  }
  View divider=new View(a);divider.setBackgroundColor(divider(s));add(normal,divider,dp(a,1));
  s.heroNormalHeight=Math.max(dp(a,68),mapH*39/100);
  s.heroZoomHeight=s.heroNormalHeight;
  add(normal,s.heroFrame,s.heroNormalHeight);
  LinearLayout tiles=row(a);
  add(normal,tiles,Math.max(dp(a,58),mapH*22/100));
  moveTile(a,s,tiles,s.power);
  addTyreCard(a,s,tiles);
  moveTile(a,s,tiles,s.tariff);
  moveTile(a,s,tiles,s.outside);
  metricLabel(s.outside,"อุณหภูมิ");
  s.detailsBody.addView(s.heading,0);
 }
 private static void moveTile(Activity a,State s,LinearLayout row,TextView value){
  LinearLayout cell=(LinearLayout)metricCell(value);
  remove(cell);row.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
  LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)cell.getLayoutParams();
  lp.setMargins(dp(a,2),dp(a,2),dp(a,2),dp(a,2));
  cell.setBackground(bg(a,card(s),divider(s),8));
 }
 private static void addTyreCard(Activity a,State s,LinearLayout tiles){
  LinearLayout cell=vertical(a);cell.setPadding(dp(a,4),dp(a,3),dp(a,4),dp(a,3));
  cell.setBackground(bg(a,card(s),divider(s),8));
  LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(0,-1,1.3f);
  bounds.setMargins(dp(a,2),dp(a,2),dp(a,2),dp(a,2));tiles.addView(cell,bounds);
  TextView label=text(a,"ลมยาง · psi",12,muted(s),true);
  add(cell,label,dp(a,20));
  LinearLayout wheels=row(a);cell.addView(wheels,new LinearLayout.LayoutParams(-1,0,1));
  s.wheelValues=new TextView[4];
  for(int side=0;side<2;side++){
   if(side==1){
    TextView outline=text(a,"",12,muted(s),false);
    Icon car=new Icon(12,muted(s));car.setBounds(0,0,dp(a,20),dp(a,32));
    outline.setCompoundDrawablesRelative(car,null,null,null);
    wheels.addView(outline,new LinearLayout.LayoutParams(dp(a,21),-1));
   }
   LinearLayout stack=vertical(a);wheels.addView(stack,new LinearLayout.LayoutParams(0,-1,1));
   for(int axle=0;axle<2;axle++){
    TextView value=text(a,"—",13,fg(s),true);value.setSingleLine(true);
    value.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    stack.addView(value,new LinearLayout.LayoutParams(-1,0,1));s.wheelValues[axle*2+side]=value;
   }
  }
  cell.setOnClickListener(v->NatSmartEvMenu.showHealth(a));
 }
 private static void showBydDetails(Activity a,State s){
  if(s.bydDetails==null||s.detailsDialog!=null)return;
  ScrollView content=s.bydDetails;
  s.detailsDialog=NatCockpitStyle.dialog(a).setTitle("Custom Dashboard").setView(content)
      .setPositiveButton("ปิด",null).setNeutralButton("เลือกข้อมูล",(dialog,which)->
         afterSettings(a,()->customize(a),8)).create();
  s.detailsDialog.setOnDismissListener(dialog->{remove(content);s.detailsDialog=null;});
  bottomDialog(s.detailsDialog,a);
 }
 private static TextView voltageCard(Activity a,State s,LinearLayout group){
  LinearLayout card=vertical(a);card.setGravity(Gravity.CENTER);
  LinearLayout.LayoutParams dimensions=new LinearLayout.LayoutParams(0,-1,1);
  dimensions.setMargins(dp(a,3),dp(a,2),dp(a,3),dp(a,2));group.addView(card,dimensions);
  card.setBackground(bg(a,card(s),divider(s),8));
  TextView label=text(a,"12V",12,muted(s),true);add(card,label,dp(a,17));
  TextView reading=text(a,"N/A",20,fg(s),true);reading.setSingleLine(true);
  reading.setAutoSizeTextTypeUniformWithConfiguration(10,28,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  card.addView(reading,new LinearLayout.LayoutParams(-1,0,1));
  card.setContentDescription("12V Battery Voltage");
  card.setOnClickListener(v->NatBatteryIntelligence.showVoltage(a));return reading;
 }
 private static NatBatteryCardView navBattery(Activity a,State s,LinearLayout row,String description){
  NatBatteryCardView battery=new NatBatteryCardView(a,66);battery.showSignatureReading();
  LinearLayout.LayoutParams dimensions=new LinearLayout.LayoutParams(0,-1,1);
  dimensions.setMargins(dp(a,8),dp(a,3),dp(a,8),dp(a,3));
  row.addView(battery,dimensions);battery.setContentDescription(description);
  battery.setOnClickListener(v->{
   if(s.detailsDialog!=null)return;
   NatBatteryCardView large=new NatBatteryCardView(a,72);large.mirror(battery);
   s.navZoomGauge=large;s.navZoomSource=battery;
   LinearLayout frame=vertical(a);frame.setPadding(dp(a,16),dp(a,8),dp(a,16),dp(a,8));
   add(frame,large,dp(a,96));
   s.detailsDialog=NatCockpitStyle.dialog(a).setTitle(description).setView(frame).setPositiveButton("ปิด",null).create();
   s.detailsDialog.setOnDismissListener(dialog->{s.detailsDialog=null;s.navZoomGauge=s.navZoomSource=null;});
   bottomDialog(s.detailsDialog,a);
  });
  return battery;
 }
 static String health(Activity activity){
  State s=states.get(activity);
  if(s==null)return "Layout: N/A";
  long now=SystemClock.elapsedRealtime();
  NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
  return s.reason+"\nNAT location: "+s.location.diagnostic(now)
      +"\nNavigation content changed: "+age(now,s.navChangedAt)+" · polled: "+age(now,s.navReadAt)
      +"\nNative route summary changed: "+age(now,s.routeChangedAt)
      +"\nForecast: "+(forecast==null?"unavailable or stale":age(now,forecast.at))
      +"\nNative viewport evidence: "+age(now,s.lastEvidence)+" · UI refresh: "+age(now,s.uiAt)
      +"\nViewport: "+s.reason+" · NAT GPS "+s.location.diagnostic(now)
      +"\n"+NatNavigationCard.arrivalDiagnostics(now)+"\nDashboard save: "+NatDashboardSettings.lastSaveResult()
      +"\nGear: "+NatReadOnlyVehicle.freshGear()
      +batteryDiagnostics("Current Battery",s.soc)+batteryDiagnostics("Arrival Battery",s.arrival);
 }
 private static void section(Activity a,State s,LinearLayout body,String title){
  View line=new View(a);line.setBackgroundColor(divider(s));add(body,line,dp(a,1));
  TextView label=text(a,title,12,muted(s),true);
  label.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);label.setPadding(dp(a,4),0,0,0);
  add(body,label,dp(a,27));
 }
 private static String batteryDiagnostics(String label,TextView value){
  return "\n\n"+label+" • "+(value!=null&&value.getParent() instanceof NatBatteryCardView
      ?((NatBatteryCardView)value.getParent()).diagnostics():"Panel unavailable");
 }
 private static String age(long now,long then){return then<0||now<then?"N/A":(now-then)/1000+" s";}
 private static void panelHeader(Activity a,State s,LinearLayout panel,String title,int flag){
  LinearLayout header=row(a);header.setGravity(Gravity.CENTER_VERTICAL);
  TextView label=text(a,title,14,fg(s),true);
  label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
  header.addView(label,new LinearLayout.LayoutParams(0,-1,1));
  Button close=new Button(a);close.setText("×");close.setTextSize(20);
  close.setMinWidth(0);close.setMinimumWidth(0);close.setPadding(0,0,0,0);
  close.setContentDescription(flag==NatSplitMath.BYD?"ปิดแผง BYD":"ปิดแผงนำทาง");
  header.addView(close,new LinearLayout.LayoutParams(dp(a,48),-1));
  close.setOnClickListener(v->choose(a,s.layout&~flag));
  add(panel,header,dp(a,48));
 }
 private static void buildNavigation(Activity a,State s,int width,int mapH,int headerH){
  s.mapHeight=mapH;
  LinearLayout panel=vertical(a);s.navigation=panel;panel.setTag(OWN);panel.setBackgroundColor(surface(s));
  panel.setPadding(dp(a,8),dp(a,10),dp(a,8),dp(a,8));
  panel.setBackground(bg(a,NatCockpitUi.panelColor(a,s.dark),divider(s),14));
  panelSelector(a,s,panel,'N',"Navigation");
  LinearLayout primary=vertical(a);primary.setGravity(Gravity.START);
  int navSurface=surface(s),navAccent=fg(s),divider=divider(s);
  primary.setBackground(bg(a,navSurface,0,CARD_RADIUS));
  s.maneuverIcon=text(a,"",48,navAccent,true);
  primary.addView(s.maneuverIcon,new LinearLayout.LayoutParams(dp(a,84),dp(a,82)));
  LinearLayout cue=vertical(a);cue.setGravity(Gravity.CENTER_VERTICAL);
  primary.addView(cue,new LinearLayout.LayoutParams(-1,-2));
  s.nextTurn=text(a,"รอเส้นทาง",42,fg(s),true);s.nextTurn.setMaxLines(2);
  s.nextTurn.setAutoSizeTextTypeUniformWithConfiguration(12,65,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  s.navDetail=text(a,"",16,fg(s),false);s.navDetail.setMaxLines(2);s.navDetail.setTextColor(muted(s));s.navDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
  s.nextTurn.setGravity(Gravity.START);s.navDetail.setGravity(Gravity.START);add(cue,s.nextTurn,dp(a,58));add(cue,s.navDetail,-2);add(panel,primary,-2);
  ScrollView timelineScroll=new ScrollView(a);s.navTimeline=timelineScroll;timelineScroll.setVerticalScrollBarEnabled(false);
  LinearLayout timeline=vertical(a);timelineScroll.addView(timeline);
  s.thenTitle=text(a,"THEN · จากจุดก่อนหน้า",11,s.dark?0xffdfc79f:0xff775527,true);
  s.thenTitle.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);add(panel,s.thenTitle,dp(a,17));
  add(panel,timelineScroll,dp(a,48));
  s.stepsEmpty=text(a,"Next maneuver not available",12,muted(s),false);s.stepsEmpty.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);add(timeline,s.stepsEmpty,dp(a,42));
  s.arrowKeys=new String[5];s.stepRows=new LinearLayout[4];s.stepIcon=new TextView[4];s.stepText=new TextView[4];s.stepDistance=new TextView[4];
  for(int i=0;i<4;i++){
   LinearLayout step=row(a);step.setGravity(Gravity.CENTER_VERTICAL);step.setPadding(dp(a,6),0,dp(a,6),0);
   LinearLayout.LayoutParams stepParams=new LinearLayout.LayoutParams(-1,dp(a,49));
   if(i>0){
    android.graphics.drawable.LayerDrawable line=new android.graphics.drawable.LayerDrawable(new Drawable[]{new android.graphics.drawable.ColorDrawable(divider)});
    line.setLayerHeight(0,dp(a,1));line.setLayerGravity(0,Gravity.TOP);
    step.setBackground(line);
   }
   timeline.addView(step,stepParams);s.stepRows[i]=step;
   s.stepIcon[i]=text(a,"",24,navAccent,true);step.addView(s.stepIcon[i],new LinearLayout.LayoutParams(dp(a,28),-1));
   s.stepText[i]=text(a,"",13,fg(s),false);s.stepText[i].setMaxLines(2);s.stepText[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
   step.addView(s.stepText[i],new LinearLayout.LayoutParams(0,-1,1));
   s.stepDistance[i]=text(a,"",14,fg(s),true);s.stepDistance[i].setSingleLine(true);
   s.stepDistance[i].setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
   s.stepDistance[i].setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   step.addView(s.stepDistance[i],new LinearLayout.LayoutParams(dp(a,64),-1));step.setVisibility(View.GONE);
  }
  LinearLayout summary=vertical(a);
  summary.setBackground(bg(a,navSurface,0,10));
  LinearLayout numbers=row(a);
  boolean compact=s.cockpit.has('D');
  s.navRoute=tripValue(a,s,numbers,"เวลาถึง",compact?21:30);
  s.navDistance=compact?tripValue(a,s,numbers,"ระยะทาง",21):null;
  add(summary,numbers,dp(a,compact?50:58)); // V5.5.5 SI (Claude): room for Thai captions and the ETA digits
  s.navDuration=text(a,"เวลาเดินทาง N/A",13,muted(s),false);
  s.navDuration.setSingleLine(true);
  s.navDuration.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  add(summary,s.navDuration,dp(a,22));
  add(panel,summary,-2);
  s.notice=text(a,"",13,muted(s),true);s.notice.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
  s.notice.setMaxLines(2);s.notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  add(panel,s.notice,-2);s.notice.setVisibility(View.GONE);
  if(false&&!NatSplitMath.has(s.layout,NatSplitMath.BYD)){ // V5.9.20: big arrival-battery frame removed from the Navigation panel
   s.navArrivalLabel=text(a,"แบตเตอรี่เมื่อถึง",12,muted(s),false);
   add(panel,s.navArrivalLabel,dp(a,20));
   LinearLayout batteries=row(a);
   s.navDestination=navBattery(a,s,batteries,"แบตเตอรี่เมื่อถึง");
   add(panel,batteries,dp(a,66));
  }
  s.navPlan=text(a,"",13,blue(s),true);
  s.navPlan.setMaxLines(3);s.navPlan.setVisibility(View.GONE);
  s.navPlan.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  s.navPlan.setBackground(bg(a,card(s),divider(s),CARD_RADIUS));
  s.navPlan.setPadding(dp(a,8),dp(a,4),dp(a,8),dp(a,4));
  Icon charger=new Icon(0,blue(s));
  charger.setBounds(0,0,dp(a,20),dp(a,20));s.navPlan.setCompoundDrawablesRelative(charger,null,null,null);
  s.navPlan.setCompoundDrawablePadding(dp(a,5));
  add(panel,s.navPlan,dp(a,52));
  s.navDiagnostic=text(a,"",11,muted(s),false);
  s.navDiagnostic.setSingleLine(true);
  s.navDiagnostic.setVisibility(View.GONE);
  add(panel,s.navDiagnostic,dp(a,20));
  s.navDiagnostic.setOnClickListener(v->showNavigationInspector(a,s));
  s.navPlan.setOnClickListener(v->{
   NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
   NatNavigationCard.RouteRead route=NatNavigationCard.splitRead(a.getWindow().peekDecorView(),forecast);
   if(s.gpsWasLost||!currentPlan(route,forecast))return;
   String plan=NatPrediction.chargingPlan(forecast);
   if(route.duration!=null)plan+="\nเวลาเดินทาง (Maps): "+route.duration;
   NatCockpitStyle.dialog(a).setTitle("Charging Plan · Maps")
       .setMessage(plan).setPositiveButton("กลับไปยังเส้นทางเดิม",null).show();
  });
  s.host.addView(panel,panelFrame(s,'N',mapH,headerH));

 }
 private static TextView tripValue(Activity a,State s,LinearLayout row,String title,int maxSize){
  LinearLayout cell=vertical(a);row.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
  add(cell,text(a,title,11,muted(s),false),dp(a,19));
  TextView value=text(a,"N/A",maxSize,fg(s),true);value.setSingleLine(true);
  value.setAutoSizeTextTypeUniformWithConfiguration(12,maxSize,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  cell.addView(value,new LinearLayout.LayoutParams(-1,0,1));
  return value;
 }
 private static void refreshNavigation(Activity a,State s,NatNavigationCard.RouteRead route){
  long now=SystemClock.elapsedRealtime();
  if(NatNativeGuidance.rerouting()||s.navReadAt<0||now-s.navReadAt>=1000){
   s.navReadAt=now;
   String oldTitle=s.nextTurn.getText().toString(),oldDetail=s.navDetail.getText().toString();
   NatNavigationDisplay style=s.navDisplay;
   boolean rerouting=NatNativeGuidance.rerouting();
   NatNativeGuidance.Snapshot nativeSteps=rerouting?null:NatNativeGuidance.fresh();
   NatNativeGuidance.Maneuver current=nativeSteps==null?null:nativeSteps.current;
   s.maneuverInput=nativeSteps==null?0:1+nativeSteps.upcoming.size();
   updateArrow(a,s,0,s.maneuverIcon,current,style.pixelsDp());
   set(s.nextTurn,current!=null?current.distance():NatNativeGuidance.recovering()?"กำลังกู้ข้อมูลเส้นทาง":NatNativeGuidance.verifiedIdle()?"ไม่มีเส้นทาง":"ไม่มีข้อมูลจุดเลี้ยวจาก Maps");
   set(s.navDetail,current==null?"":mergeCue(current,style));
   int count=NatManeuverType.count(style.upcoming,style.count,nativeSteps==null?0:nativeSteps.upcoming.size());
   s.maneuverRendered=current==null?0:1+count;
   s.thenTitle.setVisibility(style.upcoming?View.VISIBLE:View.GONE);
   s.navTimeline.setVisibility(style.upcoming?View.VISIBLE:View.GONE);
   int timelineDp=count==0?42:49*count;
   int mapDp=(int)(s.mapHeight/a.getResources().getDisplayMetrics().density);
   int roomDp=Math.max(42,mapDp-(s.navDestination==null?285:370));
   ViewGroup.LayoutParams timelineParams=s.navTimeline.getLayoutParams();
   int timelinePx=dp(a,Math.min(timelineDp,roomDp));
   if(timelineParams.height!=timelinePx){timelineParams.height=timelinePx;s.navTimeline.setLayoutParams(timelineParams);}
   s.stepsEmpty.setVisibility(count==0?View.VISIBLE:View.GONE);
   for(int i=0;i<4;i++){
    s.stepRows[i].setVisibility(i<count?View.VISIBLE:View.GONE);
    if(i>=count)continue;
    NatNativeGuidance.Maneuver turn=nativeSteps.upcoming.get(i);
    updateArrow(a,s,i+1,s.stepIcon[i],turn,TURN_ARROW);
    set(s.stepText[i],mergeCue(turn,style));
    set(s.stepDistance[i],turn.distance());
    s.stepDistance[i].setContentDescription(turn.distance()+" จากจุดเลี้ยวก่อนหน้า");
   }
   s.navDiagnostic.setVisibility(style.diagnostic?View.VISIBLE:View.GONE);
   if(style.diagnostic){
    if(s.checkedCandidatesAt<0||now-s.checkedCandidatesAt>=5000){
     s.checkedCandidatesAt=now;
     View root=a.getWindow().peekDecorView();
     NatUpcomingTurns.Current observed=NatUpcomingTurns.current(root);
     s.viewCandidates=observed==null?0:1+NatUpcomingTurns.read(root,new String[]{observed.distance,observed.road}).size();
     s.notificationCandidates=FloatingMaps.guidanceText(a)==null?0:1;
    }
    set(s.navDiagnostic,"NAV · "+s.maneuverRendered+"/"+s.maneuverInput+" · แตะเพื่อดูข้อมูล");
   }
   if(nativeSteps==null)s.navChangedAt=-1;
   else if(!oldTitle.contentEquals(s.nextTurn.getText())||!oldDetail.contentEquals(s.navDetail.getText()))s.navChangedAt=now;
  }
  if(NatNativeGuidance.rerouting())route=null;
  String distance=route!=null&&!route.held&&Double.isFinite(route.km)?routeDistance(route.km):"N/A";
  String eta=route!=null&&!route.held&&route.eta!=null?route.eta:"N/A";
  String duration=route!=null&&!route.held&&route.duration!=null?route.duration:"N/A";
  String summary="เวลาเดินทาง "+duration+"\nถึง "+eta+"  ·  ระยะ "+distance+(route!=null&&route.held?"\nข้อมูลล่าสุด":"");
  if(route==null){s.lastRoute=null;s.routeChangedAt=-1;}
  else if(!route.held&&!summary.equals(s.lastRoute)){s.lastRoute=summary;s.routeChangedAt=now;
   // V5.9.34: what Maps itself printed, to compare with the phone (NAT does not compute ETA).
   ReportLog.i("NatSplitScreen","native route read: km="+route.km+" eta="+route.eta+" duration="+route.duration+" routeVersion="+route.routeVersion);}
  set(s.navRoute,eta);
  {
   NatNativeGuidance.Snapshot teslaSteps=NatNativeGuidance.rerouting()?null:NatNativeGuidance.fresh();
   NatTeslaCards.update(a,teslaSteps==null?null:teslaSteps.current,
     teslaSteps==null||teslaSteps.upcoming.isEmpty()?null:teslaSteps.upcoming.get(0),route!=null&&!route.held?route:null);
   NatTeslaCards.mirrorControls(a);
  }
  if(s.navDestination!=null){
   Integer arrival=finalArrival(s),shown=s.arrivalReading.percent;
   s.navDestination.reading(shown,batteryColor(s,shown));
   set(s.navArrivalLabel,arrivalLabel(s));
   s.navDestination.value.setContentDescription(arrivalLabel(s)+" "+NatBatteryFormat.text(shown));
   if(s.navZoomGauge!=null)s.navZoomGauge.mirror(s.navZoomSource);
  }
  if(s.navDistance!=null)set(s.navDistance,distance);
  String nativeSoc=route!=null&&!route.held&&NatSplitMath.validSoc(route.soc)?" · Maps "+NatBatteryFormat.text(route.soc):"";
  set(s.navDuration,(s.navDistance==null?distance+" · ":"")+duration
      +(route!=null&&route.held?" · ข้อมูลล่าสุด":nativeSoc));
  NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
  boolean planned=!s.gpsWasLost&&currentPlan(route,forecast);
  if(s.rescue!=null)s.rescue.nativeStopVisible(planned);
  s.navPlan.setVisibility(planned&&s.navDisplay.charging?View.VISIBLE:View.GONE);
  if(planned){
   BydForecast.PlannedCharge first=forecast.planned.get(0);
   set(s.navPlan,NatPrediction.chargingStopLabel(first,forecast.capacity)
         +(forecast.planned.size()>1?"  ·  "+forecast.planned.size()+" จุด":""));
  }
 }
 private static void showNavigationInspector(Activity a,State s){
  if(!NatUiInteraction.canEdit(a)){
   Toast.makeText(a,"เปิด Diagnostics เมื่อระบบรถอนุญาต",Toast.LENGTH_SHORT).show();return;
  }
  long now=SystemClock.elapsedRealtime();
  String diagnostic=NatNativeGuidance.diagnostics(now)+"\nGPS Status: "+s.location.status(now)
      +"\nView Scanner Count: "+(s.checkedCandidatesAt<0?"N/A":s.viewCandidates)
      +"\nNotification Maneuver Count: "+(s.checkedCandidatesAt<0?"N/A":s.notificationCandidates)
      +"\nRenderer Input Count: "+s.maneuverInput+"\nRendered Maneuver Count: "+s.maneuverRendered
      +"\nRendering Status: "+(s.navigation==null?"PANEL OFF":s.maneuverInput>=5?"COMPLETE"
          :s.maneuverInput==0?"WAITING FOR VERIFIED ROUTE":"NATIVE_DATA_LIMITED");
  NatCockpitStyle.dialog(a).setTitle("Navigation Data Inspector").setMessage(diagnostic)
      .setNegativeButton("ปิด",null).setPositiveButton("ส่งออกรายงาน",(dialog,which)->{
       if(!NatUiInteraction.canEdit(a))return;
       android.content.Intent send=new android.content.Intent(android.content.Intent.ACTION_SEND)
           .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT,diagnostic);
       try{a.startActivity(android.content.Intent.createChooser(send,"รายงานการนำทาง"));}
       catch(android.content.ActivityNotFoundException noDestination){
        Toast.makeText(a,"ไม่พบแอปสำหรับส่งออกรายงาน",Toast.LENGTH_SHORT).show();
       }
      }).show();
 }
 private static boolean currentPlan(NatNavigationCard.RouteRead route,NatPrediction.Snapshot forecast){
  return currentPlanOrFinal(route,forecast)&&!forecast.planned.isEmpty();
 }
 private static boolean currentPlanOrFinal(NatNavigationCard.RouteRead route,NatPrediction.Snapshot forecast){
  return route!=null&&forecast!=null&&route.session>=0
       &&route.session==forecast.session&&route.routeVersion==forecast.routeVersion
       &&route.routeVersion==NatNativeGuidance.routeVersion()&&!NatNativeGuidance.rerouting();
 }
 private static boolean recalculating(State s,NatNavigationCard.RouteRead route){
  return NatNativeGuidance.rerouting();
 }
 private static Integer finalArrival(State s){
  return s.arrivalReading==null?null:s.arrivalReading.freshPercent();
 }
 private static String arrivalLabel(State s){
  return "ปลายทาง · "+NatNavigationCard.arrivalStatus(s.arrivalReading);
 }
 private static String mergeCue(NatNativeGuidance.Maneuver turn,NatNavigationDisplay style){
  String label=turn.label();
  if(label.isEmpty())label="รอข้อมูลจุดเลี้ยว";
  if(style.street&&!turn.road.isEmpty()&&!label.equalsIgnoreCase(turn.road.trim()))label+="\n"+turn.road;
  if(style.lanes&&turn.laneInformation!=null)label+="\n"+turn.laneInformation;
  return label;
 }
 private static void updateArrow(Activity a,State s,int index,TextView target,
                                  NatNativeGuidance.Maneuver turn,int size){
  boolean bold=index==0&&s.navDisplay.bold;
  String key=(turn==null?"unknown":turn.type+"|"+turn.side)+"|"+size+"|"+bold;
  if(key.equals(s.arrowKeys[index]))return;
  boolean animate=s.arrowKeys[index]!=null&&index==0&&android.animation.ValueAnimator.areAnimatorsEnabled();
  s.arrowKeys[index]=key;
  Drawable icon=new NatNavigationArrow(turn,s.dark,bold);
  icon.setBounds(0,0,dp(a,size),dp(a,size));
  target.animate().cancel();
  target.setCompoundDrawablesRelative(icon,null,null,null);
  target.setAlpha(animate?.78f:1f);
  if(animate)target.animate().alpha(1f).setDuration(160).start();
 }
 private static String routeDistance(double km){
  return km<1 ? String.format(Locale.US,"%.0f ม.",km*1000) : fmt(km,"กม.");
 }
 /** V5.7.2 (Claude): how Maps draws the map (decides whether a Tesla-style colour filter can work). */
 static String renderer(View v,int depth){
  if(v==null||depth>25)return "?";
  if(v instanceof android.view.TextureView)return "TextureView";
  if(v instanceof android.view.SurfaceView)return "SurfaceView";
  if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;
   for(int i=0;i<g.getChildCount();i++){String r=renderer(g.getChildAt(i),depth+1);if(!"?".equals(r))return r;}}
  return "?";
 }
 /** V5.7.3 (Claude): bottom of NAT's header bar on screen (0 if none), so Tesla cards stay inside the map. */
 static int headerBottom(Activity a){
  State s=states.get(a);
  if(s==null||s.header==null||!s.header.isShown())return 0;
  int[] p=new int[2];s.header.getLocationOnScreen(p);return p[1]+s.header.getHeight();
 }
 private static void buildHeader(Activity a,State s,int height){
  LinearLayout header=row(a);s.header=header;header.setTag(OWN);
  header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(a,12),0,dp(a,12),0);
  header.setBackgroundColor(NatCockpitStyle.background(s.dark));
  TextView brand=text(a,"Map Version "+NatBuildInfo.release().replaceFirst("^V","").replaceFirst("\\s.*$",""),13,fg(s),true);
  brand.setMaxLines(1);brand.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  header.addView(brand,new LinearLayout.LayoutParams(Math.min(dp(a,176),s.host.getWidth()/6),-1));
  header.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));
  s.headerReady=text(a,"READY —",20,muted(s),true);
  header.addView(s.headerReady,new LinearLayout.LayoutParams(dp(a,104),-1));
  s.headerGear=text(a,"BYD SEAL · —",16,muted(s),false);
  s.headerGear.setSingleLine();header.addView(s.headerGear,new LinearLayout.LayoutParams(dp(a,124),-1));
  s.headerGauge=new NatBatteryCardView(a,24);
  s.headerSoc=s.headerGauge.value;
  LinearLayout.LayoutParams batteryBounds=new LinearLayout.LayoutParams(dp(a,80),dp(a,34));
  batteryBounds.setMargins(dp(a,4),0,dp(a,4),0);
  header.addView(s.headerGauge,batteryBounds);
  s.headerGauge.setVisibility(NatDashboardSettings.header(a)?View.VISIBLE:View.GONE);
  s.headerSoc.setOnClickListener(v->{
   if(s.soc!=null&&s.zoomCard!=null)zoom(a,s,(TextView)((LinearLayout)metricCell(s.soc)).getChildAt(0),s.soc);
   else showHeaderBattery(a,"แบตเตอรี่ปัจจุบัน",s.headerSoc);
  });
  s.headerSpeed=text(a,"—",20,fg(s),true);s.headerSpeed.setSingleLine();
  header.addView(s.headerSpeed,new LinearLayout.LayoutParams(dp(a,104),-1));
  s.headerStatus=text(a,"",16,fg(s),true);
  header.addView(s.headerStatus,new LinearLayout.LayoutParams(dp(a,56),-1));
  if(!s.cockpit.has('N')&&!s.cockpit.has('D')){
   s.fullArrival=text(a,"—",23,green(s),true);
   s.fullArrival.setAutoSizeTextTypeUniformWithConfiguration(11,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   header.addView(s.fullArrival,new LinearLayout.LayoutParams(dp(a,94),-1));
   s.fullArrival.setOnClickListener(v->showHeaderBattery(a,"แบตเตอรี่เมื่อถึง",s.fullArrival));
  }
  Button gearBtn=signatureButton(a,s,header,"⚙",false,()->settings(a,s));
  gearBtn.setContentDescription("Settings");gearBtn.setTextSize(24);gearBtn.setTextColor(fg(s));gearBtn.setMinWidth(dp(a,52));gearBtn.setMinimumWidth(dp(a,52));
  s.host.addView(header,new FrameLayout.LayoutParams(-1,height,Gravity.TOP));
 }
 private static void showHeaderBattery(Activity a,String label,TextView value){
  if(value==null)return;
  TextView reading=text(a,value.getText().toString(),56,value.getCurrentTextColor(),true);
  reading.setPadding(dp(a,16),dp(a,10),dp(a,16),dp(a,10));
  bottomDialog(NatCockpitStyle.dialog(a).setTitle(label).setView(reading).setPositiveButton("ปิด",null).create(),a);
 }
 private static void bottomDialog(AlertDialog dialog,Activity a){
  dialog.show();
  Window window=dialog.getWindow();
  if(window!=null){window.setGravity(Gravity.BOTTOM|Gravity.END);window.setLayout(Math.min(dp(a,360),a.getResources().getDisplayMetrics().widthPixels),-2);window.setDimAmount(0f);}
 }
 private static void buildFooter(Activity a,State s,int footerH){
  // V5.9.7 (Claude): the dock buttons moved into the ⚙ Settings menu; keep a thin strip so the split geometry stays valid.
  LinearLayout footer=row(a);s.footer=footer;footer.setTag(OWN);
  footer.setBackgroundColor(NatCockpitStyle.background(s.dark));
  s.footerNotice=text(a,"",11,muted(s),true);s.footerNotice.setVisibility(View.GONE);
  s.host.addView(footer,new FrameLayout.LayoutParams(-1,footerH,Gravity.BOTTOM|Gravity.LEFT));
 }
 private static Button signatureButton(Activity a,State s,LinearLayout group,String label,boolean fill,Runnable action){
  Button button=new Button(a);button.setText(label);button.setAllCaps(false);
  button.setContentDescription(label);
  button.setTextSize(13);button.setTextColor(muted(s));button.setMinWidth(0);button.setMinimumWidth(0);
  button.setPadding(dp(a,6),0,dp(a,6),0);button.setBackgroundColor(Color.TRANSPARENT);
  group.addView(button,new LinearLayout.LayoutParams(fill?0:-2,-1,fill?1:0));
  button.setOnClickListener(v->action.run());return button;
 }
 private static void settings(Activity a,State s){
  // V5.9.7 (Claude): the bottom dock is gone; every dock action lives here, grouped into sub-menus.
  Runnable showNav=()->NatNavigationDisplay.show(a,s.cockpit.has('N'),visible->{
    s.navDisplay=NatNavigationDisplay.read(a);s.navReadAt=-1;
    if(visible!=s.cockpit.has('N'))chooseCockpit(a,s.cockpit.toggleNavigation());
  });
  String[] cats={"แผนที่ & EV","ขับขี่","การแสดงผล","ระบบ & ข้อมูล"};
  String[][] names={
   {"EV Map","Stations","Smart EV","Favorites","EV Charging Settings","Charging History","Energy Cost Settings"},
   {"Overdrive","Snow AI","Driver Intelligence","Clean","Navigation Settings"},
   {"Day / Night","Screen Layout","Appearance","Transparency","Customize Dashboard"},
   {"Diagnostic Show","BYD SDK Status","Navigation Data Inspector","Cloud & History","Daily History","Backup and Restore","Software Update","About Application"}};
  Runnable[][] acts={
   {()->{if(!NatMinimalEv.cockpitStations(a,false))NatEvOfflineMap.show(a);},()->NatMinimalEv.cockpitStations(a,true),()->NatSmartEvMenu.show(a),()->NatFavorites.show(a),
    ()->NatSmartEvMenu.showCharging(a),()->NatChargingReceiptDialog.showHistory(a),()->NatCockpitUi.energy(a,()->updateDaily(a,s))},
   {()->NatV36Shortcuts.control(a),()->NatV36Shortcuts.snow(a),()->NatDriverWork.show(a),()->NatMinimalEv.splitAction(a,3),showNav},
   {()->ColorScheme.cockpitToggle(a),()->layoutMenu(a),()->ColorScheme.cockpitAppearance(a),
    ()->NatCockpitUi.transparencyEditor(a,()->refreshChrome(a,s)),()->dashboardSettings(a,s)},
   {()->NatSystemDiagnostics.show(a),()->NatSmartEvMenu.showHealth(a),()->showNavigationInspector(a,s),()->NatCloudCenter.show(a),
    ()->NatHistoryScreen.show(a),()->NatCloudCenter.show(a),()->UpdateCheck.show(a,a.getWindow().peekDecorView()),
    ()->NatCockpitStyle.dialog(a).setTitle("NAT Maps "+NatBuildInfo.release()).setMessage("Unified Smart Cockpit • BYD Seal").setPositiveButton("ปิด",null).show()}};
  AlertDialog dialog=NatCockpitStyle.dialog(a).setTitle("Settings").setItems(cats,(picker,c)->{
   picker.dismiss();
   AlertDialog sub=NatCockpitStyle.dialog(a).setTitle(cats[c]).setItems(names[c],(p2,i)->{
    p2.dismiss();View target=a.getWindow().getDecorView();target.post(()->afterSettings(a,acts[c][i],8));
   }).setNegativeButton("ย้อนกลับ",(d2,w)->settings(a,s)).create();
   bottomDialog(sub,a);
  }).setNegativeButton("ปิด",null).create();
  bottomDialog(dialog,a);
 }
 private static void afterSettings(Activity a,Runnable action,int retries){
  if(a.isDestroyed()||a.isFinishing())return;
  if(a.hasWindowFocus())action.run();
  else if(retries>0)a.getWindow().getDecorView().postDelayed(()->afterSettings(a,action,retries-1),60);
 }
 private static final String[] CUSTOM_KEYS={"range","power","forecast","route","climate","daily","cost","temperature","health","gps"};
 private static final String[] CUSTOM_NAMES={"ระยะขับได้ / ODO","ความเร็ว / POWER","พลังงานที่ต้องใช้ / อัตราสิ้นเปลือง","ระยะทาง / ETA","อุณหภูมิแอร์","ระยะทาง / พลังงานวันนี้","ค่าไฟต่อหน่วย / ค่าไฟวันนี้","อุณหภูมิภายนอก / แบต","SOH / BYD / TPMS","GPS"};
 private static android.content.SharedPreferences customPrefs(Activity a){return a.getSharedPreferences("nat_v36_dashboard",0);}
 private static void applyCustom(Activity a,State s){
  if(s.detailsBody==null)return;
  boolean driver=NatDriverWork.dashboard(a),clean=customPrefs(a).getBoolean("minimal_drive",false);
  for(int i=0;i<s.detailsBody.getChildCount();i++){View v=s.detailsBody.getChildAt(i);Object tag=v.getTag();boolean show=!driver;if("nat_voltage_status".equals(tag))show=true;else if(v==s.driverSummary)show=driver;else if(tag instanceof String&&((String)tag).startsWith("nat_custom_")){String key=((String)tag).substring(11);show=!driver&&customPrefs(a).getBoolean(key,true)&&(!clean||key.equals("power")||key.equals("route"));}else if(clean)show=false;v.setVisibility(show?View.VISIBLE:View.GONE);}
  if(s.driverSummary!=null&&driver)set(s.driverSummary,NatDriverWork.summary(a));
 }
 static void personalize(Activity a){
  if(!active(a)||!a.hasWindowFocus())return;
  String[] names={"Smart Driving • ซ่อนรายละเอียดเสริม","Driver Dashboard"};
  boolean[] values={customPrefs(a).getBoolean("minimal_drive",false),NatDriverWork.dashboard(a)};
  NatCockpitStyle.dialog(a).setTitle("Personalization • ตั้งค่าขณะจอด").setMultiChoiceItems(names,values,(d,i,b)->values[i]=b).setNegativeButton("ยกเลิก",null).setPositiveButton("บันทึก",(d,w)->{customPrefs(a).edit().putBoolean("minimal_drive",values[0]).apply();NatDriverWork.dashboard(a,values[1]);State s=states.get(a);if(s!=null)applyCustom(a,s);}).show();
 }
 static void customize(Activity a){
  State current=states.get(a);
  if(!active(a)||current==null||current.panel==null||!a.hasWindowFocus())return;
  boolean[] selected=new boolean[CUSTOM_KEYS.length];for(int i=0;i<selected.length;i++)selected[i]=customPrefs(a).getBoolean(CUSTOM_KEYS[i],true);
  NatCockpitStyle.dialog(a).setTitle("Custom Dashboard").setMultiChoiceItems(CUSTOM_NAMES,selected,(d,i,b)->selected[i]=b)
   .setNegativeButton("ยกเลิก",null).setNeutralButton("แสดงทั้งหมด",(d,w)->{android.content.SharedPreferences.Editor editor=customPrefs(a).edit();for(String k:CUSTOM_KEYS)editor.remove(k);editor.apply();State s=states.get(a);if(s!=null)applyCustom(a,s);})
   .setPositiveButton("บันทึก",(d,w)->{android.content.SharedPreferences.Editor e=customPrefs(a).edit();for(int i=0;i<selected.length;i++)e.putBoolean(CUSTOM_KEYS[i],selected[i]);e.apply();State s=states.get(a);if(s!=null)applyCustom(a,s);}).show();
 }
 private static String fmt(double v,String u){return Double.isFinite(v)?String.format(Locale.US,"%.1f %s",v,u):"—";}
 private static void set(TextView v,String value){if(!value.contentEquals(v.getText()))v.setText(value);}
 private static void setPrimary(TextView view,String text){
  if(text.contentEquals(view.getText()))return;
  int unit=text.indexOf(' ');
  if(unit<0){view.setText(text);return;}
  android.text.SpannableString styled=new android.text.SpannableString(text);
  styled.setSpan(new android.text.style.RelativeSizeSpan(.55f),unit+1,text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  view.setText(styled);
 }
 // Called after the native summary has been refreshed in this same UI tick.
 private static String heldGear,heldReady;private static long heldGearAt,heldReadyAt,heldSpeedAt;private static double heldSpeed=Double.NaN;
 static void refreshDashboard(Activity a,View root){
  State s=states.get(a);if(s!=null&&active(a)&&(a.hasWindowFocus()||s.rescue!=null&&s.rescue.showingDetails()||s.detailsDialog!=null&&s.detailsDialog.isShowing())){
   NatPrediction.Snapshot forecast=NatPrediction.freshSnapshot();
   NatNavigationCard.RouteRead route=NatNavigationCard.splitRead(root,forecast);
   shrinkMapsCard(s,route==null?null:route.panel.get());
   if(s.smartButton!=null){
    String accessibility=SendToCarLinks.hasPendingRoute()?"Settings • มีปลายทางรอ":"Settings";
    if(!android.text.TextUtils.equals(accessibility,s.smartButton.getContentDescription()))s.smartButton.setContentDescription(accessibility);
   }
   if(s.dockStations!=null){Boolean layer=NatNativeEvLayer.effective();s.dockStations.setSelected(Boolean.TRUE.equals(layer));
    s.dockStations.setTextColor(Boolean.TRUE.equals(layer)?blue(s):muted(s));}
   if(s.headerGear!=null){
    NatVehicleData.Reading ready=NatVehicleData.get("Vehicle READY");
    String liveGear=NatReadOnlyVehicle.freshGear();
    // V5.9.3 (Claude): the vehicle read can miss a cycle; keep the last gear for 2 min instead of flashing "—".
    long holdNow=SystemClock.elapsedRealtime();
    if(!"—".equals(liveGear)){heldGear=liveGear;heldGearAt=holdNow;}
    else if(heldGear!=null&&holdNow-heldGearAt<=120000)liveGear=heldGear;
    // V5.5.5 SI (Claude): READY from the SDK power level; when that is unreadable, a driving gear read from
    // the gearbox (D, R, N, S) is itself proof of READY on BYD. P alone never shows READY.
    boolean gearReady="D".equals(liveGear)||"R".equals(liveGear)||"N".equals(liveGear)||"S".equals(liveGear);
    boolean sdkKnown=ready!=null&&ready.fresh();
    boolean liveReady=sdkKnown?"YES".equals(ready.value):gearReady;
    String readyText=liveReady?"READY":sdkKnown?"NOT READY":"READY —";
    if(sdkKnown||gearReady){heldReady=readyText;heldReadyAt=holdNow;}
    else if(heldReady!=null&&holdNow-heldReadyAt<=120000){readyText=heldReady;liveReady="READY".equals(heldReady);}
    set(s.headerReady,readyText);
    // V5.5.6 (Claude): READY uses the same colour band as the current battery, so it matches the battery card.
    NatSocHold.Value readyBattery=NatVehicleData.currentSoc();
    Integer readyPercent=readyBattery==null?null:readyBattery.percent;
    s.headerReady.setTextColor(liveReady&&readyBattery!=null&&readyBattery.live?batteryColor(s,readyPercent):muted(s));
    set(s.headerGear,"BYD SEAL · "+liveGear);
    double shownSpeed=freshSpeed(NatV33Telemetry.fast(),holdNow);
    if(Double.isFinite(shownSpeed)){heldSpeed=shownSpeed;heldSpeedAt=holdNow;}
    else if(Double.isFinite(heldSpeed)&&holdNow-heldSpeedAt<=30000)shownSpeed=heldSpeed;
    set(s.headerSpeed,fmt(shownSpeed,"km/h"));
   }
   if(s.headerStatus!=null){
    String clock=android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date());
    set(s.headerStatus,clock);
   }
   if(s.footerVoltage!=null)set(s.footerVoltage,"12V "+("N/A".equals(NatVehicleData.voltage())?"— V":NatVehicleData.voltage()));
   NatSocHold.Value current=updateNotices(a,s,root,route,forecast);
   if(s.headerSoc!=null){
    Integer soc=current==null?null:current.percent;
    s.headerGauge.reading(soc,current!=null&&!current.live?muted(s):batteryColor(s,soc));
    s.headerSoc.setContentDescription("แบตเตอรี่ปัจจุบัน "+NatSplitMath.percent(soc)+" "+NatVehicleData.currentSocLabel(current));
   }
   if(s.fullArrival!=null){
    String status=NatNavigationCard.arrivalStatus(s.arrivalReading);
    set(s.fullArrival,"ถึง "+NatBatteryFormat.text(s.arrivalReading.percent)+(s.arrivalReading.stale?" · "+status:""));
    s.fullArrival.setContentDescription(status+" "+NatBatteryFormat.text(s.arrivalReading.percent));
    s.fullArrival.setTextColor(batteryColor(s,s.arrivalReading.percent));
   }
   if(s.navigation!=null)refreshNavigation(a,s,route);
   else {
    // V5.5.7 (Claude): layouts without the navigation column (Map + BYD Dashboard) also get the NAT cards,
    // the hidden green banner, the search button and the left-hand Maps buttons.
    NatNativeGuidance.Snapshot teslaSteps=NatNativeGuidance.rerouting()?null:NatNativeGuidance.fresh();
    NatTeslaCards.update(a,teslaSteps==null?null:teslaSteps.current,
      teslaSteps==null||teslaSteps.upcoming.isEmpty()?null:teslaSteps.upcoming.get(0),route!=null&&!route.held?route:null);
    NatTeslaCards.mirrorControls(a);
   }
   if(s.control!=null)s.control.refresh();
   if(s.panel!=null){update(a,s,route,forecast,current);reflowModules(a,s);}
   else if(s.rescue!=null){
    double reserve=reserve(a);
    Integer arrival=finalArrival(s);
    boolean recalc=recalculating(s,route);
    boolean recommend=a.getSharedPreferences("nat_v34_smart_ev",0).getBoolean("recommend_below_reserve",true);
    s.rescue.update(arrival,reserve,current!=null&&current.live?current.percent:null,
        arrival==null?null:forecast,recalc,route==null?-1:route.session,recommend);
   }
   s.uiAt=SystemClock.elapsedRealtime();
  }
 }
 private static NatSocHold.Value updateNotices(Activity a,State s,View root,NatNavigationCard.RouteRead route,NatPrediction.Snapshot forecast){
  long now=SystemClock.elapsedRealtime();
  String gps=s.location.status(now);
  boolean fix="GNSS_FIX".equals(gps)||"FUSED_FIX".equals(gps);
  if(fix)s.hadFix=true;
  s.notices.observe("gpsLost",s.hadFix&&!fix,"GPS signal lost",2,now,12000);
  boolean gpsLost=s.hadFix&&!fix;
  if(s.gpsWasLost!=gpsLost){
   NatNativeGuidance.invalidateForGps();s.navReadAt=-1;
   if(fix)s.notices.fire("gpsRecovered","GPS signal recovered",1,now,8000);
  }
  s.gpsWasLost=gpsLost;
  boolean reroute=NatNativeGuidance.rerouting();
  s.notices.observe("reroute",reroute,"Route recalculating",3,now,12000);
  NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
  boolean available=fast!=null&&(Double.isFinite(fast.soc)||Double.isFinite(fast.speed))||NatVehicleData.diagnosticSoc()!=null;
  s.hadVehicle|=available;
  s.notices.observe("vehicle",s.hadVehicle&&!available,"Vehicle data unavailable",2,now,12000);
  s.notices.observe("sdk",s.hadVehicle&&!available&&BydBatteryPatch.isActive(),"BYD SDK no fresh data",3,now,15000);
  s.notices.observe("oem12v","LOW".equals(NatReadOnlyVehicle.voltageLevel()),"OEM 12V battery warning",4,now,30000);
  s.notices.observe("tpms",Boolean.TRUE.equals(NatFieldTelemetry.lowTire()),"OEM tire pressure warning",4,now,30000);
  s.notices.observe("charger",s.rescue!=null&&s.rescue.hasNearbyCandidate(now),"EV charging option nearby",1,now,9000);
  boolean live=route!=null&&!route.held&&!reroute;
  s.notices.observe("approach",live&&Double.isFinite(route.km)&&route.km>0&&route.km<=.3,"Destination approaching",1,now,9000);
  NatNavigationCard.CockpitReading cockpit=NatNavigationCard.cockpitReading(root,route,forecast,s.gpsWasLost);
  s.arrivalReading=cockpit.arrival;
  Integer arrival=finalArrival(s);
  s.notices.observe("arrival",arrival!=null&&arrival<reserve(a),"Low estimated arrival battery",3,now,18000);
  NatNoticeBoard.Notice top=s.notices.top(now);
  TextView target=s.notice!=null?s.notice:s.footerNotice;
  if(target!=null){
   boolean show=s.navDisplay==null||s.navDisplay.notices;
   target.setVisibility(!show||top==null?View.GONE:View.VISIBLE);
   if(top!=null){set(target,top.message);target.setTextColor(top.priority>=4?NatCockpitStyle.red(s.dark):top.priority>=2?NatCockpitStyle.amber(s.dark):green(s));}
  }
  return cockpit.current;
 }
 private static void editTariff(Activity a,State s){
  if(active(a))NatTariffDialog.show(a,()->updateDaily(a,s));
 }
 private static void updateDaily(Activity a,State s){
  if(s.tariff==null)return;
  double price=NatV33Telemetry.tariff(a);NatV33Telemetry.Today t=NatV33Telemetry.today();
  set(s.tariff,String.format(Locale.US,"฿%.2f",price));
  metricLabel(s.tariff,NatV33Telemetry.useReceiptTariff(a)?"ค่าไฟ / kWh · โหมดใบเสร็จ":"ค่าไฟ / kWh · กำหนดเอง");
  set(s.todayKm,fmt(t==null?Double.NaN:t.km,"km"));set(s.todayEnergy,fmt(t==null?Double.NaN:t.kwh,"kWh"));
  double cost=t==null||t.pairs==0?Double.NaN:NatDailyMath.cost(t.kwh,price);
  set(s.todayCost,Double.isFinite(cost)?String.format(Locale.US,"฿%.2f",cost):"UNAVAILABLE");
  if(s.dashboard!=null&&s.dashboard.enabled.contains("chargingPaid")){
   Long cents=NatHistoryStore.get(a).todayActualChargingCents();
   module(s,"chargingPaid",cents==null?"UNAVAILABLE":String.format(Locale.US,"฿%.2f",cents/100.0));
  }
  NatV36Daily.Summary times=NatV36Daily.read(a);set(s.todayDuration,times==null?"—":NatV36Daily.duration(times.moving));
  double observed=t!=null&&t.detailPairs>0?Math.max(0,t.observedNet):Double.NaN,covered=t!=null&&t.detailPairs>0?t.observedKm:Double.NaN;
  set(s.todayRate,unitBreak(fmt(NatDailyMath.forecastRate(observed,covered),"kWh/100km")));double per=NatDailyMath.perKm(NatDailyMath.cost(observed,price),covered);set(s.todayPerKm,Double.isFinite(per)?String.format(Locale.US,"฿%.2f/km",per):"—");
  if(t==null)set(s.dayNote,"รอข้อมูลรถ • เริ่มนับจากการเปิดแอปวันนี้");
  else {
   double missing=Math.max(0,t.km-t.observedKm);
   String coverage=t.km>0?String.format(Locale.US,"วัดพลังงาน %.1f/%.1f km (%.0f%%)",t.observedKm,t.km,100*t.observedKm/t.km):"ยังไม่มีระยะที่วัดพลังงาน";
   set(s.dayNote,coverage+" • ระยะขาดข้อมูล "+String.format(Locale.US,"%.1f km",missing)+"\nเริ่มนับเมื่อแอปอ่าน ODO • ไม่ใช่ยอดรถทั้งวัน • ไม่รวมการชาร์จ");
  }
 }
 static void refreshFast(Activity a){
  State s=states.get(a);if(s==null||s.panel==null||!active(a)||!a.hasWindowFocus())return;
  if(BydBatteryPatch.isActive())NatV33Telemetry.request();
  NatV33Telemetry.Fast f=BydBatteryPatch.isActive()?NatV33Telemetry.fast():null;
  updateCurrentBattery(s,NatVehicleData.currentSoc());
  updatePower(s);
  setPrimary(s.speed,fmt(freshSpeed(f,SystemClock.elapsedRealtime()),"km/h"));
  refreshZoom(s);
 }
 private static void updateCurrentBattery(State s,NatSocHold.Value current){
  Integer percent=current==null?null:current.percent;
  String status=NatVehicleData.currentSocLabel(current);
  metricLabel(s.soc,"แบตปัจจุบัน · "+status);
  ((NatBatteryCardView)s.soc.getParent()).reading(percent,current!=null&&!current.live?muted(s):batteryColor(s,percent));
  s.soc.setContentDescription("แบตเตอรี่ปัจจุบัน "+NatSplitMath.percent(percent)+" "+status);
 }
 private static double freshSpeed(NatV33Telemetry.Fast fast,long now){
  if(!BydBatteryPatch.isActive())return Double.NaN;
  if(fast!=null&&Double.isFinite(fast.speed))return fast.speed;
  Motion motion=sample;
  return motion==null?Double.NaN:NatSplitMath.speed(motion.speed,now,motion.at,1800);
 }
 private static android.view.ViewParent metricCell(TextView value){
  return value.getParent() instanceof NatBatteryCardView ? value.getParent().getParent() : value.getParent();
 }
 private static void metricLabel(TextView value,String label){if(value!=null&&metricCell(value) instanceof LinearLayout){View v=((LinearLayout)metricCell(value)).findViewWithTag("nat_metric_caption");if(v instanceof TextView)set((TextView)v,label);}}
 private static double reserve(Activity a){
  float value=a.getSharedPreferences("nat_v34_smart_ev",0).getFloat("reserve",15f);
  return Float.isFinite(value)&&value>=0&&value<=100?value:15;
 }
 private static int batteryColor(State s,Integer percent){
  return NatBatteryColor.resolve(percent,s.dark,muted(s));
 }
 private static void batteryStatus(State s,TextView value,Integer percent,boolean held){
  Integer fresh=held?null:percent;
  ((NatBatteryCardView)value.getParent()).reading(fresh,batteryColor(s,fresh));
 }
 private static void updatePower(State s){
  if(s.power==null)return;
  NatDrivePower.Reading direct=BydBatteryPatch.isActive()?NatDrivePower.fresh():null;
  double kw=direct!=null?direct.kw:Double.NaN;
  String label=NatDrivePowerRules.signatureLabel(kw);
  setPrimary(s.power,Double.isFinite(kw)?String.format(Locale.US,kw==0?"%.0f kW":"%+.1f kW",kw).replace(".0 kW"," kW").replace('-', '−'):"—");
  if(s.power.getParent() instanceof LinearLayout){View v=((LinearLayout)s.power.getParent()).getChildAt(0);if(v instanceof TextView)set((TextView)v,label);}
  s.power.setTextColor(direct==null?muted(s):kw<0?green(s):fg(s));
 }
 private static void update(Activity a,State s,NatNavigationCard.RouteRead route,NatPrediction.Snapshot f,NatSocHold.Value current){
  long now=SystemClock.elapsedRealtime();
  NatV33Telemetry.request();NatV33Telemetry.Fast fast=NatV33Telemetry.fast();
  double speed=freshSpeed(fast,now);
  double turn=NatSplitMath.fresh(now,s.bearingAt,3000)&&Double.isFinite(speed)&&speed>=5?s.turn:Double.NaN;
  Integer arrival=finalArrival(s);
  boolean recalc=recalculating(s,route);
  Integer shown=s.arrivalReading.percent;
  set(s.arrivalLabel,arrivalLabel(s));
  s.arrival.setContentDescription(arrivalLabel(s)+" "+NatBatteryFormat.text(shown));
  double reserve=reserve(a);
  updateCurrentBattery(s,current);
  ((NatBatteryCardView)s.arrival.getParent()).reading(shown,batteryColor(s,shown));
  if(s.rescue!=null){
   boolean recommend=a.getSharedPreferences("nat_v34_smart_ev",0).getBoolean("recommend_below_reserve",true);
   s.rescue.update(arrival,reserve,current!=null&&current.live?current.percent:null,
       arrival==null?null:f,recalc,route==null?-1:route.session,recommend);
  }
  setPrimary(s.speed,fmt(speed,"km/h"));
  String motion=!Double.isFinite(speed)?"ข้อมูลความเร็ว —":speed<=1?"จอดนิ่ง  •  PARKED":!Double.isFinite(turn)?"เคลื่อนที่  •  ทิศทาง —":turn<-3?"แนวโน้มเลี้ยวซ้าย":turn>3?"แนวโน้มเลี้ยวขวา":"แนวโน้มขับตรง";
  int motionColor=!Double.isFinite(speed)?muted(s):speed<=1?green(s):Double.isFinite(turn)&&Math.abs(turn)>3?(s.dark?0xffe8b66d:0xff945313):blue(s);
  if(!motion.contentEquals(s.heading.getText())||s.heading.getCurrentTextColor()!=motionColor||s.heading.getBackground()==null){
   set(s.heading,motion);s.heading.setTextColor(motionColor);
   s.heading.setBackground(bg(a,s.dark?0xff1a2c3b:0xfff6f7f9,s.dark?0xff344a5d:0xffcddbe4,10));
  }
  NatV33Telemetry.Slow tele=BydBatteryPatch.isActive()?NatV33Telemetry.slow():null;
  updatePower(s);
  NatRealRange.Snapshot actual=BydBatteryPatch.isActive()?NatRealRange.fresh():null;
  setPrimary(s.range,fmt(actual==null?Double.NaN:actual.estimate.range,"km"));
  metricLabel(s.range,"NAT Real Range · "+(actual==null?"Insufficient Data":actual.label())
      +(actual!=null&&Double.isFinite(actual.estimate.consumption)?String.format(Locale.US," · ใช้ %.1f kWh/100km",actual.estimate.consumption):""));
  set(s.sdkRange,fmt(NatFieldTelemetry.range(),"km"));
  set(s.learnedRate,fmt(actual==null?Double.NaN:actual.estimate.consumption,"kWh/100km"));
  set(s.odo,tele!=null&&Double.isFinite(tele.odo)?String.format(Locale.US,"%,.1f km",tele.odo):"—");
  NatVehicleExtras.Values extra=NatVehicleExtras.read();
  set(s.acDriver,extra==null?"—":extra.driver);set(s.acPassenger,extra==null?"—":extra.passenger);
  set(s.tyreFront,extra==null?"—":extra.front);set(s.tyreRear,extra==null?"—":extra.rear);
  if(s.wheelValues!=null){
   String[] front=extra==null?new String[0]:extra.front.split(" / ",-1);
   String[] rear=extra==null?new String[0]:extra.rear.split(" / ",-1);
   for(int wheel=0;wheel<4;wheel++){
    String[] axle=wheel<2?front:rear;int offset=wheel%2;
    set(s.wheelValues[wheel],axle.length>offset?axle[offset]:"—");
   }
  }
  int outside=BydBatteryPatch.natFreshOutsideC();set(s.outside,outside==BydOutsideTemperature.UNAVAILABLE?"—":outside+"°C");

  String temp="N/A",health="—",thermal="NO SIGNAL";try{
   org.json.JSONObject j=BydBatteryPatch.natHealthSnapshot();
   if(j!=null){long age=j.optLong("soh_read_age_s",-1),ta=j.optLong("temp_read_age_s",-1);
    org.json.JSONObject t=j.optJSONObject("temp_c");
    if(age>=0&&age<=3600&&!j.isNull("soh_percent"))health=j.optString("soh_percent")+"%";
    thermal=NatThermalWarning.dataStatus(ta,t);
    if(thermal.startsWith("AVAILABLE")||thermal.startsWith("PARTIAL")){
     Object average=t.opt("average");
     if(average instanceof Number&&((Number)average).doubleValue()>=-30&&((Number)average).doubleValue()<=70)temp=average+"°C";
    }
   }
  }catch(Exception ignored){}
  set(s.battTemp,temp);set(s.motorTemp,"N/A");set(s.thermalStatus,thermal.split(" • ",2)[0]);set(s.soh,health);updateDaily(a,s);
  boolean finalMatch=arrival!=null&&currentPlanOrFinal(route,f)&&NatStabilityMath.matches(route.soc,route.km,f.google,f.km);
  double energy=finalMatch&&Double.isFinite(f.remainingKwh)&&f.remainingKwh>=0?f.remainingKwh:Double.NaN;
  boolean estimated=false;
  if(!Double.isFinite(energy)&&arrival!=null&&currentPlanOrFinal(route,f)&&f.charges==0){
   // Same destination evidence, fresh no-charge snapshot and live SOC only; never estimate from a next charging stop.
   double freshSoc=current!=null&&current.live?current.percent:Double.NaN;
   energy=NatReadableRules.estimate(f.soc,f.google,f.km,f.capacity,route.soc,route.km,freshSoc);
   estimated=Double.isFinite(energy);
  }
  boolean held=false;
  double energyKm=route==null?Double.NaN:route.km;
  if(finalMatch&&Double.isFinite(energy)&&!estimated&&route.panel.get()!=null){
   s.forecastAt=now;s.forecastSession=f.session;s.forecastVersion=f.routeVersion;s.forecastPanel=new WeakReference<>(route.panel.get());s.forecastEnergy=energy;s.forecastKm=route.km;s.forecastSoc=route.soc;
  }else if(!Double.isFinite(energy)&&route!=null&&f!=null&&route.session==f.session&&route.routeVersion==f.routeVersion&&f.routeVersion==NatNativeGuidance.routeVersion()&&s.forecastVersion==route.routeVersion&&s.forecastPanel!=null&&s.forecastPanel.get()!=null&&s.forecastPanel.get()==route.panel.get()&&NatFieldRules.hold(now,s.forecastAt,f.session,s.forecastSession,route.soc,s.forecastSoc,route.km,s.forecastKm)){
   energy=s.forecastEnergy;energyKm=s.forecastKm;held=true;
  }else if(route==null||f==null||f.session!=s.forecastSession||s.forecastPanel==null||s.forecastPanel.get()!=route.panel.get()){s.forecastAt=-1;s.forecastPanel=null;}
  set(s.remaining,fmt(energy,"kWh"));set(s.rate,unitBreak(fmt(NatDailyMath.forecastRate(energy,energyKm),"kWh/100km")));
  metricLabel(s.remaining,held?"พลังงาน • ล่าสุด":estimated?"พลังงานที่ต้องใช้อีก ≈":"พลังงานที่ต้องใช้อีก (Maps)");
  metricLabel(s.rate,held?"สิ้นเปลือง • ล่าสุด":estimated?"สิ้นเปลืองคาดการณ์ ≈":"สิ้นเปลืองคาดการณ์ (Maps)");
  set(s.distance,route!=null&&Double.isFinite(route.km)?routeDistance(route.km):"—");
  String eta=route==null?null:route.eta;set(s.eta,eta==null?"—":eta);
  String gps=s.location.status(now);
  set(s.gps,gps);s.gps.setTextColor(gps.equals("GNSS_FIX")||gps.equals("FUSED_FIX")?green(s):muted(s));
  String byd="—";try{org.json.JSONObject v=BydBatteryPatch.diagnosticSnapshot();String state=v.optString("status","unknown");byd="fresh".equals(state)?"Fresh":state.equals("inactive")?"Inactive":"No fresh data";}catch(Exception ignored){}
  NatReadOnlyVehicle.Values vehicle=NatReadOnlyVehicle.read();if(vehicle!=null&&!vehicle.gear.equals("—"))byd+=" • "+vehicle.gear;
  module(s,"gear",NatReadOnlyVehicle.freshGear());
  NatVehicleData.Reading ready=NatVehicleData.get("Vehicle READY");
  module(s,"vehicleReady",ready==null?"N/A":ready.display());
  for(String[] charging:new String[][]{{"chargeStatus","Charging Status"},{"chargePower","Charging Power"},
      {"chargeSoc","Charging SOC"},{"chargeTime","Estimated Charging Time"},{"chargeEnergy","Charging Energy"}}){
   NatVehicleData.Reading reading=NatVehicleData.get(charging[1]);
   module(s,charging[0],reading==null?"N/A":reading.display());
  }
  String low=NatReadOnlyVehicle.voltageLevel();
  boolean normal="NORMAL".equals(low), warning="LOW".equals(low);
  set(s.battery12v,NatVehicleData.voltage());
  module(s,"oemWarning",low);
  module(s,"auxUpdated",vehicle==null?"N/A":age(now,vehicle.at));
  module(s,"hvVoltage",NatVehicleData.displayWithAge("HV Battery Voltage"));
  module(s,"hvCurrent",NatVehicleData.displayWithAge("HV Battery Current"));
  module(s,"accuracy",s.location.accuracy(now));
  module(s,"vehicleUpdated",fast==null?"N/A":age(now,fast.at));
  NatHistoryStore history=NatHistoryStore.get(a);
  module(s,"tripDistance",tele==null?"N/A":fmt(history.tripDistance(),"km"));
  double month=history.monthlyDrivingCost();
  module(s,"monthlyCost",Double.isFinite(month)?String.format(Locale.US,"฿%.2f",month):"N/A");
  // V5.5.5 SI (Claude): Trip Cost was N/A whenever the energy came from NAT's estimate or the last verified
  // forecast. Any finite remaining energy now prices the trip; "≈" marks an estimate or a held value.
  // V5.9.34: with Maps' arrival battery only "last known", energy was NaN and the cost showed N/A. Price the remaining
  // distance with the same measured consumption NAT Real Range uses; marked "≈", arrival battery is not involved.
  double costEnergy=energy;
  NatRealRange.Snapshot rangeNow=BydBatteryPatch.isActive()?NatRealRange.fresh():null;
  if(!Double.isFinite(costEnergy)&&!recalc&&route!=null&&!route.held&&Double.isFinite(route.km)&&rangeNow!=null
      &&Double.isFinite(rangeNow.estimate.consumption)&&rangeNow.estimate.consumption>0)
   costEnergy=route.km*rangeNow.estimate.consumption/100.0;
  module(s,"tripCost",Double.isFinite(costEnergy)
       ?(finalMatch&&!held&&Double.isFinite(energy)?"":"≈ ")+String.format(Locale.US,"฿%.2f",NatDailyMath.cost(costEnergy,NatV33Telemetry.tariff(a))):"N/A");
  if(extra!=null){
   String[] front=extra.front==null?new String[0]:extra.front.split(" / ",-1);
   String[] rear=extra.rear==null?new String[0]:extra.rear.split(" / ",-1);
   wheel(s,"fl",front,0);wheel(s,"fr",front,1);wheel(s,"rl",rear,0);wheel(s,"rr",rear,1);
  }else for(String id:new String[]{"fl","fr","rl","rr"})module(s,id,"N/A");
  module(s,"connection",networkStatus(a));
  Boolean tires=NatFieldTelemetry.lowTire();
  module(s,"tyreWarning",tires==null?"N/A":tires?"OEM warning":"Normal");
  metricLabel(s.battery12v,"12V Battery Voltage");
  s.battery12v.setTextColor(normal?green(s):warning?(s.dark?0xffff9696:0xffae2323):muted(s));
  set(s.byd,byd);s.byd.setTextColor(byd.startsWith("Fresh")?green(s):muted(s));
  applyCustom(a,s);refreshZoom(s);

 }
 private static void module(State s,String key,String value){
  TextView text=s.largeDisplayMetrics.get(key);if(text!=null)set(text,unitBreak(value));
 }
 /** V5.5.5 SI (Claude): puts a long unit on its own line: "19.8 kWh/100 km" → "19.8\nkWh/100 km". */
 static String unitBreak(String value){
  if(value==null)return null;
  int i=value.indexOf(" kWh/");if(i<0)i=value.indexOf(" km/kWh");
  return i>0&&value.indexOf('\n')<0?value.substring(0,i)+"\n"+value.substring(i+1):value;
 }
 private static void wheel(State s,String key,String[] values,int index){
  module(s,key,values.length>index&&!values[index].equals("—")?values[index]:"N/A");
 }
 private static String networkStatus(Context context){
  try{
   android.net.ConnectivityManager cm=context.getSystemService(android.net.ConnectivityManager.class);
   if(cm==null)return "N/A";
   android.net.Network network=cm.getActiveNetwork();
   if(network==null)return "Offline";
   android.net.NetworkCapabilities capabilities=cm.getNetworkCapabilities(network);
   return capabilities==null?"N/A":capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)?"Online":"Unvalidated";
  }catch(SecurityException unavailable){return "N/A";}
 }
 static final class Icon extends Drawable {
  final int kind,color;final Paint p=new Paint(3);final Path path=new Path();
  Icon(int kind,int color){this.kind=kind;this.color=color;}
  public void draw(Canvas c){Rect b=getBounds();c.save();c.translate(b.centerX(),b.centerY());c.scale(b.width()/28f,b.height()/28f);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
   path.rewind();switch(kind){
    case 0:path.moveTo(2,-12);path.lineTo(-9,1);path.lineTo(-1,1);path.lineTo(-3,12);path.lineTo(9,-3);path.lineTo(1,-3);path.close();c.drawPath(path,p);break;
    case 1:c.drawLine(-11,10,11,10,p);path.moveTo(-10,4);path.lineTo(-4,-3);path.lineTo(2,1);path.lineTo(10,-9);c.drawPath(path,p);c.drawLine(4,-9,10,-9,p);c.drawLine(10,-9,10,-3,p);break;
    case 2:for(int y=-8;y<=8;y+=8){c.drawCircle(-9,y,1,p);c.drawLine(-4,y,10,y,p);}break;
    case 3:c.drawCircle(0,0,10,p);c.drawLine(-7,7,7,-7,p);break;
    case 4:c.drawCircle(0,0,11,p);c.drawCircle(0,-5,1,p);c.drawLine(0,-1,0,6,p);break;
    case 7:c.drawRoundRect(-12,-6,12,7,3,3,p);c.drawLine(-8,-6,-5,-11,p);c.drawLine(-5,-11,5,-11,p);c.drawLine(5,-11,8,-6,p);c.drawCircle(-7,8,2,p);c.drawCircle(7,8,2,p);break;
    case 9:path.moveTo(0,-11);path.lineTo(9,9);path.lineTo(0,5);path.lineTo(-9,9);path.close();c.drawPath(path,p);break;
    case 10:c.drawCircle(0,-3,7,p);path.moveTo(-5,2);path.lineTo(0,10);path.lineTo(5,2);c.drawPath(path,p);c.drawCircle(0,-3,2,p);break;
    case 11:c.drawCircle(0,0,7,p);c.drawCircle(0,0,2.5f,p);for(int i=0;i<8;i++){c.drawLine(0,-7,0,-11,p);c.rotate(45);}break;
    case 12:c.drawRoundRect(-6,-12,6,12,3,3,p);c.drawLine(-4,-6,4,-6,p);c.drawLine(-4,6,4,6,p);break;
    case 8:for(int k=0;k<6;k++){c.drawLine(0,0,0,-11,p);c.drawLine(0,-6,-3,-9,p);c.drawLine(0,-6,3,-9,p);c.rotate(60);}break;
    case 6:c.drawRoundRect(-11,-10,11,10,3,3,p);path.moveTo(2,-8);path.lineTo(-5,1);path.lineTo(0,1);path.lineTo(-2,8);path.lineTo(5,-1);path.lineTo(0,-1);path.close();c.drawPath(path,p);break;
    default:c.drawRoundRect(-11,-9,11,9,2,2,p);c.drawLine(3,-9,3,9,p);
   }c.restore();}
  public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
}
