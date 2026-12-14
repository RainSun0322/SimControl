package io.github.wificalling.simcontrol;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.provider.Settings;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import de.robv.android.xposed.*;

/** Keep native mobile views (signal, roaming and data type), with one ordered group per SIM. */
final class StatusIcons {
 private static final String[] MOBILE={"simcontrol_mobile0","simcontrol_mobile1"};
 private static final String[] PLANE={"simcontrol_airplane0","simcontrol_airplane1"};
 private static final String[] WFC={"simcontrol_vowifi0","simcontrol_vowifi1"};
 private static final String[] ORDER={MOBILE[0],PLANE[0],WFC[0],MOBILE[1],PLANE[1],WFC[1]};
 private static Bundle config=new Bundle();
 private static Context context;
 private static Object controller;
 private static Method mobileMethod;
 private static Class<?> venusMobileState;
 private static boolean venus;
 private static List<Object> latestMobile=new ArrayList<>();
 private static final int[] renderedSub={-1,-1};
 private static boolean routed;
 private static String lastLayout="";
 private static final Handler main=new Handler(Looper.getMainLooper());
 private static final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();

 static void install(ClassLoader loader){try{
  if("venus".equals(Build.DEVICE)){installVenus(loader);return;}
  Class<?> list=XposedHelpers.findClass("com.android.systemui.statusbar.phone.StatusBarIconList",loader);
  XposedHelpers.findAndHookConstructor(list,String[].class,new XC_MethodHook(){
   @Override protected void beforeHookedMethod(MethodHookParam p){
    ArrayList<String> slots=new ArrayList<>(Arrays.asList((String[])p.args[0]));
    if(!slots.contains("mobile"))return;
    slots.remove("airplane");for(String slot:ORDER)slots.remove(slot);
    int i=slots.indexOf("mobile");slots.add(i++,"airplane");i++;
    for(String slot:ORDER)slots.add(i++,slot);
    p.args[0]=slots.toArray(new String[0]);
   }
  });
  Class<?> impl=XposedHelpers.findClass("com.android.systemui.statusbar.phone.StatusBarIconControllerImpl",loader);
  mobileMethod=impl.getDeclaredMethod("setMobileIcons",String.class,List.class);
  mobileMethod.setAccessible(true);
  XposedBridge.hookAllConstructors(impl,new XC_MethodHook(){
   @Override protected void afterHookedMethod(MethodHookParam p){
    if(controller!=null)return;
    context=(Context)p.args[0];controller=p.thisObject;
    worker.scheduleWithFixedDelay(StatusIcons::refresh,0,2,TimeUnit.SECONDS);
   }
  });
  // MIUI's second argument is the blocked-slot list, not an allow-list.
  XposedBridge.hookAllMethods(impl,"addIconGroup",new XC_MethodHook(){
   @Override protected void beforeHookedMethod(MethodHookParam p){
    if(p.args.length!=2||!(p.args[1] instanceof List))return;
    List<?> blocked=(List<?>)p.args[1];if(!blocked.contains("mobile"))return;
    ArrayList<Object> copy=new ArrayList<>(blocked);
    for(String slot:ORDER)if(!copy.contains(slot))copy.add(slot);
    p.args[1]=copy;
   }
  });
  XposedBridge.hookMethod(mobileMethod,new XC_MethodHook(){
   @Override protected void beforeHookedMethod(MethodHookParam p)throws Throwable{
    if(!"mobile".equals(p.args[0])||p.thisObject!=controller)return;
    latestMobile=copyStates((List<?>)p.args[1]);
    if(!config.getBoolean("enabled")){clearCustom();routed=false;return;}
    renderMobile();renderDecorations();p.setResult(null);
   }
  });
  XposedBridge.hookAllMethods(impl,"removeAllIconsForSlot",new XC_MethodHook(){
   @Override protected void afterHookedMethod(MethodHookParam p){
    if(p.thisObject!=controller||!"mobile".equals(p.args[0]))return;
    // Subscription changes must discard old tagged holders and their SIM associations.
    if(clearingOriginal)return;
    latestMobile.clear();clearCustom();routed=false;lastLayout="";
   }
  });
  PhoneRuntime.log("Per-SIM icons installed (native signal/roaming, plane, VoWiFi)");
 }catch(Throwable e){PhoneRuntime.log("Icon hooks: "+e);}}

 private static void installVenus(ClassLoader loader)throws Throwable{
  venus=true;
  hookAirplaneTile(loader,"com.android.systemui.qs.tiles.MiuiAirplaneModeTile");
  hookAirplaneTile(loader,"com.android.systemui.qs.tiles.AirplaneModeTile");
  Class<?> list=XposedHelpers.findClass("com.android.systemui.statusbar.phone.StatusBarIconList",loader);
  XposedHelpers.findAndHookConstructor(list,String[].class,new XC_MethodHook(){
   @Override protected void beforeHookedMethod(MethodHookParam p){
    ArrayList<String> slots=new ArrayList<>(Arrays.asList((String[])p.args[0]));
    if(!slots.contains("mobile"))return;
    slots.remove("airplane");for(String slot:ORDER)slots.remove(slot);
    int i=slots.indexOf("mobile");slots.add(i++,"airplane");i++;
    for(String slot:ORDER)slots.add(i++,slot);
    p.args[0]=slots.toArray(new String[0]);
   }
  });
  venusMobileState=XposedHelpers.findClass(
   "com.android.systemui.statusbar.phone.StatusBarSignalPolicy$MobileIconState",loader);
  Class<?> impl=XposedHelpers.findClass("com.android.systemui.statusbar.phone.StatusBarIconControllerImpl",loader);
  mobileMethod=impl.getDeclaredMethod("setMobileIcons",String.class,List.class);
  mobileMethod.setAccessible(true);
  XposedBridge.hookAllConstructors(impl,new XC_MethodHook(){
   @Override protected void afterHookedMethod(MethodHookParam p){
    if(controller!=null)return;
    context=(Context)p.args[0];controller=p.thisObject;
    worker.scheduleWithFixedDelay(StatusIcons::refresh,0,2,TimeUnit.SECONDS);
   }
  });
  XposedBridge.hookMethod(mobileMethod,new XC_MethodHook(){
   @Override protected void beforeHookedMethod(MethodHookParam p)throws Throwable{
    if(!"mobile".equals(p.args[0])||p.thisObject!=controller)return;
    latestMobile=copyStates((List<?>)p.args[1]);
    if(!config.getBoolean("enabled")){clearCustom();routed=false;return;}
    renderMobile();renderDecorations();p.setResult(null);
   }
  });
  XposedBridge.hookAllMethods(impl,"removeAllIconsForSlot",new XC_MethodHook(){
   @Override protected void afterHookedMethod(MethodHookParam p){
    if(p.thisObject!=controller||!"mobile".equals(p.args[0]))return;
    if(clearingOriginal)return;
    latestMobile.clear();clearCustom();routed=false;lastLayout="";
   }
  });
  PhoneRuntime.log("Venus per-SIM icons and airplane tile installed");
 }

 private static void hookAirplaneTile(ClassLoader loader,String name){
  try{
   Class<?> tile=XposedHelpers.findClass(name,loader);
   XposedBridge.hookAllMethods(tile,"getLongClickIntent",new XC_MethodHook(){
    @Override protected void beforeHookedMethod(MethodHookParam p){
     Intent intent=new Intent();
     intent.setClassName(Contract.PACKAGE,"io.github.wificalling.simcontrol.MainActivity");
     intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
     p.setResult(intent);
    }
   });
   XposedBridge.hookAllMethods(tile,"handleClick",new XC_MethodHook(){
    @Override protected void beforeHookedMethod(MethodHookParam p){
     if(context==null||!config.getBoolean("enabled")||!StatusViewModel.live(config))return;
     try{Contract.call(context,"tile",null);p.setResult(null);}
     catch(Throwable e){PhoneRuntime.log("Tile command: "+e);}
    }
   });
  }catch(Throwable e){PhoneRuntime.log("Airplane tile hook "+name+": "+e);}
 }

 private static boolean clearingOriginal;
 private static void clearOriginal(){
  clearingOriginal=true;
  try{XposedHelpers.callMethod(controller,"removeAllIconsForSlot","mobile");}
  finally{clearingOriginal=false;}
 }
 @SuppressWarnings("unchecked") private static List<Object> copyStates(List<?> states){
  if(venus)return (List<Object>)XposedHelpers.callStaticMethod(venusMobileState,"copyStates",states);
  ArrayList<Object> result=new ArrayList<>();
  for(Object state:states)result.add(XposedHelpers.callMethod(state,"copy"));
  return result;
 }
 private static boolean airplane(){return Settings.Global.getInt(context.getContentResolver(),"airplane_mode_on",0)==1;}
 private static boolean present(int slot){return config.getInt(Contract.k(slot,"subId"),-1)>=0;}
 private static int kind(int slot){return IconPolicy.base(config.getBoolean("enabled"),airplane(),present(slot),config.getBoolean(Contract.k(slot,"cell")));}
 private static void remove(String slot){XposedHelpers.callMethod(controller,"removeAllIconsForSlot",slot);}
 private static void clearCustom(){
  for(String slot:ORDER)remove(slot);
  Arrays.fill(renderedSub,-1);
 }
 private static void renderMobile()throws Throwable{
  if(!routed){clearOriginal();routed=true;}
  for(int slot=0;slot<2;slot++){
   int sub=config.getInt(Contract.k(slot,"subId"),-1);Object found=null;
   if(kind(slot)==IconPolicy.SIGNAL)for(Object state:latestMobile)
    if(XposedHelpers.getIntField(state,"subId")==sub){found=copyStates(Collections.singletonList(state)).get(0);break;}
   if(found==null){if(renderedSub[slot]!=-1)remove(MOBILE[slot]);renderedSub[slot]=-1;continue;}
   if(renderedSub[slot]!=sub){remove(MOBILE[slot]);renderedSub[slot]=sub;}
   // VoWiFi has its own adjacent slot. Every other native mobile field stays unchanged.
   XposedHelpers.setBooleanField(found,"hideVowifi",true);
   XposedHelpers.setBooleanField(found,"vowifi",false);
   XposedBridge.invokeOriginalMethod(mobileMethod,controller,new Object[]{MOBILE[slot],new ArrayList<>(Collections.singletonList(found))});
  }
 }
 private static void icon(String slot,int resource,String description,boolean visible){
  if(resource==0)throw new IllegalStateException("Missing native icon: "+slot);
  if(venus)XposedHelpers.callMethod(controller,"setIcon",description,slot,resource);
  else XposedHelpers.callMethod(controller,"setIcon",slot,resource,description);
  XposedHelpers.callMethod(controller,"setIconVisibility",slot,visible);
 }
 private static void renderDecorations(){
  if(!config.getBoolean("enabled"))return;
  String planeName=venus?"stat_sys_signal_flightmode_tint":"stat_sys_airplane_mode";
  int plane=context.getResources().getIdentifier(planeName,"drawable","com.android.systemui");
  int wifi=context.getResources().getIdentifier("stat_sys_vowifi_tint","drawable","com.android.systemui");
  // Global airplane mode has exactly one system airplane; per-SIM base icons disappear.
  icon("airplane",plane,"飞行模式",airplane());
  for(int slot=0;slot<2;slot++){
   icon(PLANE[slot],plane,"卡 "+(slot+1)+" · 不允许蜂窝搜索",kind(slot)==IconPolicy.PLANE);
   icon(WFC[slot],wifi,"卡 "+(slot+1)+" · VoWiFi 已注册",
    IconPolicy.wfc(config.getBoolean("enabled"),present(slot),config.getBoolean(Contract.k(slot,"wfcAvailable"))));
  }
 }
 private static String layoutKey(){
  String key=config.getBoolean("enabled")+":"+airplane();
  for(int slot=0;slot<2;slot++)key+=":"+config.getInt(Contract.k(slot,"subId"),-1)+":"+kind(slot);
  return key;
 }
 private static void refresh(){
  Bundle next;
  try{
   Bundle report=new Bundle();report.putString("role","ui");report.putInt("uiPid",android.os.Process.myPid());
   next=Contract.call(context,"report",report);
   if(SystemClock.elapsedRealtime()-next.getLong("phoneTime",0)>5000)next=new Bundle();
  }catch(Throwable e){next=new Bundle();}
  final Bundle snapshot=next;
  main.post(()->{try{
   config=snapshot;String key=layoutKey();
   if(!key.equals(lastLayout)){
    if(config.getBoolean("enabled"))renderMobile();
    else if(routed){clearCustom();routed=false;XposedBridge.invokeOriginalMethod(mobileMethod,controller,new Object[]{"mobile",copyStates(latestMobile)});}
    lastLayout=key;
   }
   renderDecorations();
  }catch(Throwable e){PhoneRuntime.log("Icon refresh: "+e);}});
 }
}
