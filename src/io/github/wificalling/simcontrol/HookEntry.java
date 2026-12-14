package io.github.wificalling.simcontrol;
import android.app.Application;
import android.content.*;
import android.os.Build;
import de.robv.android.xposed.*;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
public final class HookEntry implements IXposedHookLoadPackage {
 private static boolean uiInstalled;
 @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam p)throws Throwable{
  if(!Contract.VENUS&&!Contract.ROM.equals(Build.FINGERPRINT))return;
  if(Contract.VENUS&&"com.qualcomm.qti.cne".equals(p.packageName)){
   VenusRelay.install(p.classLoader);return;
  }
  if(Contract.IMS.equals(p.packageName)&&Contract.IMS.equals(p.processName)){ImsCountryHook.install(p.classLoader);return;}
  if("com.android.systemui".equals(p.packageName)&&p.packageName.equals(p.processName)&&!uiInstalled){uiInstalled=true;if(!Contract.VENUS)tiles(p.classLoader);StatusIcons.install(p.classLoader);}
  if("com.android.phone".equals(p.packageName)&&p.packageName.equals(p.processName)){
   PhoneRuntime.installData(p.classLoader);PhoneRuntime.installCountry(p.classLoader);Class<?> tracker=XposedHelpers.findClass("com.android.internal.telephony.ServiceStateTracker",p.classLoader);final java.lang.reflect.Field desired=tracker.getDeclaredField("mDesiredPowerState");desired.setAccessible(true);
   XposedBridge.hookAllMethods(tracker,"setRadioPower",new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam q){if(q.args.length>0&&Boolean.TRUE.equals(q.args[0])&&PhoneRuntime.powerOff(q.thisObject))q.args[0]=false;}});
   XposedBridge.hookAllMethods(tracker,"setPowerStateToDesired",new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam q)throws Throwable{if(PhoneRuntime.powerOff(q.thisObject))desired.setBoolean(q.thisObject,false);}});
   XposedBridge.hookAllConstructors(tracker,new XC_MethodHook(){@Override protected void afterHookedMethod(MethodHookParam q)throws Throwable{if(PhoneRuntime.powerOff(q.thisObject))desired.setBoolean(q.thisObject,false);}});
   XposedHelpers.findAndHookMethod(Application.class,"attach",Context.class,new XC_MethodHook(){@Override protected void afterHookedMethod(MethodHookParam q){PhoneRuntime.start((Context)q.args[0],p.classLoader);}});PhoneRuntime.log("Phone hooks installed build="+PhoneRuntime.BUILD);
  }
 }
 private static Intent menu(){return new Intent().setClassName(Contract.PACKAGE,Contract.PACKAGE+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);}
 private static void tiles(ClassLoader l){for(String name:new String[]{"com.android.systemui.qs.tiles.MiuiAirplaneModeTile","com.android.systemui.qs.tiles.AirplaneModeTile"})try{
  Class<?> tile=XposedHelpers.findClass(name,l);XposedBridge.hookAllMethods(tile,"getLongClickIntent",new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam p){p.setResult(menu());}});
  XposedBridge.hookAllMethods(tile,"handleClick",new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam p){p.setResult(null);try{Context c=(Context)XposedHelpers.getObjectField(p.thisObject,"mContext");Contract.call(c,"tile",null);}catch(Throwable e){PhoneRuntime.log("Tile command failed: "+e);}}});PhoneRuntime.log("Tile hooked "+name);
 }catch(Throwable e){PhoneRuntime.log("Tile unavailable "+e);}}
}
