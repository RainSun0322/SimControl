package io.github.wificalling.simcontrol;
import android.content.*;
import android.location.Address;
import android.os.*;
import android.telephony.*;
import java.lang.reflect.*;
import java.util.*;
import de.robv.android.xposed.*;
final class ImsCountryHook {
 private static Context context; private static final Object[] senders=new Object[2];private static Method send;private static Handler worker;
 private static final long[] networkRevision={0,0};
 private static volatile Bundle config=new Bundle();private static final ThreadLocal<Boolean> own=new ThreadLocal<>();private static final long[] generations={0,0};
 static void install(ClassLoader l)throws Throwable{
  Class<?> type=XposedHelpers.findClass("org.codeaurora.ims.ImsSenderRxr",l);send=type.getDeclaredMethod("sendGeolocationInfo",double.class,double.class,Address.class,Message.class);send.setAccessible(true);
  XposedBridge.hookAllConstructors(type,new XC_MethodHook(){@Override protected void afterHookedMethod(MethodHookParam p)throws Throwable{
   for(Object a:p.args)if(a instanceof Context){context=((Context)a).getApplicationContext();if(context==null)context=(Context)a;break;}int s=((Number)XposedHelpers.getObjectField(p.thisObject,"mPhoneId")).intValue();if(s<0||s>1)return;
   synchronized(ImsCountryHook.class){if(worker==null){HandlerThread t=new HandlerThread("SimControlCountry");t.start();worker=new Handler(t.getLooper());worker.post(ImsCountryHook::tick);}}final Object sender=p.thisObject;worker.post(()->{senders[s]=sender;generations[s]++;publish();});
  }});
  XposedBridge.hookAllMethods(type,"notifyServiceUp",new XC_MethodHook(){@Override protected void afterHookedMethod(MethodHookParam p){if(worker!=null)worker.post(()->{for(int s=0;s<2;s++)if(senders[s]==p.thisObject)generations[s]++;publish();});}});
  Class<?> indication=XposedHelpers.findClass("org.codeaurora.ims.ImsSenderRxr$ImsRadioIndication",l);
  for(String method:new String[]{"onRegistrationChanged_1_6","onServiceStatusChanged_1_6"})XposedBridge.hookAllMethods(indication,method,new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam p){try{Object source=XposedHelpers.getObjectField(p.thisObject,"this$0");int slot=((Number)XposedHelpers.getObjectField(source,"mPhoneId")).intValue();if(slot<0||slot>1||worker==null)return;worker.post(()->{networkRevision[slot]++;try{Bundle report=new Bundle();report.putString("role","ims");report.putBoolean(Contract.k(slot,"networkImsKnown"),false);Contract.call(context,"report",report);}catch(Throwable e){PhoneRuntime.log("IMS status invalidation: "+e);}});}catch(Throwable e){PhoneRuntime.log("IMS indication observer: "+e);}}});
  XposedBridge.hookMethod(send,new XC_MethodHook(){@Override protected void beforeHookedMethod(MethodHookParam p)throws Throwable{
   if(Boolean.TRUE.equals(own.get())||!config.getBoolean("enabled"))return;int slot=((Number)XposedHelpers.getObjectField(p.thisObject,"mPhoneId")).intValue();if(slot<0||slot>1)return;Bundle b=config;String k=Contract.k(slot,"");if(!b.getBoolean(k+"intent")||b.getBoolean("override")||!Contract.bound(b,slot))return;
   String target=CountryPolicy.normalize(b.getBoolean(k+"fixCountry",true)?b.getString(k+"country",""):b.getString(k+"acceptedCountry",""));if(target.isEmpty())target=CountryPolicy.normalize(b.getString(k+"simCountry",""));if(target.isEmpty())return;
   List<SubscriptionInfo> list=context.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();boolean match=false;if(list!=null)for(SubscriptionInfo i:list)if(i.getSimSlotIndex()==slot&&i.getSubscriptionId()==b.getInt(k+"subId",-1)&&PhoneRuntime.identity(i.getIccId(),b.getString("salt","")).equals(b.getString(k+"identity","")))match=true;if(!match)return;
   Address a=(Address)p.args[2],copy;if(a==null)copy=new Address(Locale.ROOT);else{Parcel parcel=Parcel.obtain();try{a.writeToParcel(parcel,0);parcel.setDataPosition(0);copy=Address.CREATOR.createFromParcel(parcel);}finally{parcel.recycle();}}copy.setCountryCode(target);p.args[2]=copy;
  }});PhoneRuntime.log("IMS country hooks installed");
 }
 private static void publish(){try{Bundle b=new Bundle();b.putString("role","ims");b.putInt("imsPid",android.os.Process.myPid());b.putLong("imsTime",SystemClock.elapsedRealtime());b.putBoolean("imsNetworkQueryReady",true);for(int s=0;s<2;s++){b.putBoolean(Contract.k(s,"imsSender"),senders[s]!=null);b.putLong(Contract.k(s,"imsHalEpoch"),generations[s]);}config=Contract.call(context,"report",b);}catch(Throwable e){PhoneRuntime.log("IMS publish: "+e);}}
 private static void tick(){try{config=Contract.call(context,"snapshot",null);publish();Bundle q=new Bundle();q.putString("role","ims");Bundle cmd=Contract.call(context,"poll",q);if(cmd.containsKey("op"))execute(cmd);}catch(Throwable e){PhoneRuntime.log("IMS poll: "+e);}finally{worker.postDelayed(ImsCountryHook::tick,500);}}
 private static void reply(Bundle cmd,boolean ok,String error){Bundle b=new Bundle();b.putLong("nonce",cmd.getLong("nonce"));b.putBoolean("ok",ok);b.putString("error",error);Contract.call(context,"reply",b);}
 private static void execute(Bundle cmd){int s=cmd.getInt("slot",-1);try{
  Bundle b=Contract.call(context,"snapshot",null);if(cmd.getLong("epoch")!=b.getLong("epoch")||s<0||s>1||(!cmd.getString("op","").equals("networkStatus")&&!Contract.bound(b,s))||!cmd.getString("identity","").equals(b.getString(Contract.k(s,"identity"),"")))throw new IllegalStateException("SIM 或请求已变化");if(cmd.getString("op","").equals("networkStatus")){Object sender=senders[s];long generation=generations[s],revision=networkRevision[s];final int slot=s;if(sender==null)throw new IllegalStateException("等待 IMS 就绪");ImsNetworkQuery.query(context,worker,sender,cmd,slot,()->{Bundle fresh=Contract.call(context,"snapshot",null);if(networkRevision[slot]!=revision||senders[slot]!=sender||generations[slot]!=generation||fresh.getLong("epoch")!=cmd.getLong("epoch")||!cmd.getString("identity","").equals(fresh.getString(Contract.k(slot,"identity"),"")))throw new IllegalStateException("SIM 或 IMS 已变化");},(ok,error)->reply(cmd,ok,error));return;}if(!cmd.getString("op","").equals("country"))throw new IllegalArgumentException();if(senders[s]==null)throw new IllegalStateException("等待 IMS 就绪");String country=CountryPolicy.normalize(cmd.getString("country",""));if(country.isEmpty())throw new IllegalArgumentException("请选择有效国家码");
  long generation=generations[s];Object sender=senders[s];final boolean[] completed={false};Handler callback=new Handler(worker.getLooper()){@Override public void handleMessage(Message m){if(completed[0])return;completed[0]=true;try{Bundle fresh=Contract.call(context,"snapshot",null);if(generation!=generations[s]||sender!=senders[s]||fresh.getLong("epoch")!=cmd.getLong("epoch"))throw new IllegalStateException("IMS 或请求已变化");Object error=XposedHelpers.getObjectField(m.obj,"exception");reply(cmd,error==null,error==null?"":error.toString());}catch(Throwable e){reply(cmd,false,e.toString());}}};
  worker.postDelayed(()->{if(!completed[0]){completed[0]=true;reply(cmd,false,"国家码更新响应超时");}},30000);Address a=new Address(Locale.ROOT);a.setCountryCode(country);own.set(true);try{send.invoke(sender,0.0,0.0,a,callback.obtainMessage(1));}finally{own.remove();}
 }catch(Throwable e){reply(cmd,false,e instanceof InvocationTargetException?String.valueOf(e.getCause()):e.toString());}}
}
