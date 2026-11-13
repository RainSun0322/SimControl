package io.github.wificalling.simcontrol;
import android.os.Bundle;
import android.telephony.*;
import java.util.*;
import de.robv.android.xposed.XposedHelpers;
final class PhoneStatus {
 static void collect(Bundle b,String k,Object phone,TelephonyManager tm,int radio){
  b.putLong(k+"networkTime",System.currentTimeMillis());b.putString(k+"networkError","");b.putBoolean(k+"imsCapsKnown",false);
  for(String key:new String[]{"cellRegistration","cellVoice","cellData","networkType","roamingState","dataConnection","servingOperator"})b.putString(k+key,"未读取");b.putString(k+"networkConflict","");
  try{
   ServiceState ss=(ServiceState)XposedHelpers.callMethod(phone,"getServiceState");
   List<?> raw=(List<?>)XposedHelpers.callMethod(ss,"getNetworkRegistrationInfoList");ArrayList<CellStatus.Record> records=new ArrayList<>();
   for(Object n:raw)records.add(new CellStatus.Record(num(n,"getDomain"),num(n,"getTransportType"),num(n,"getRegistrationState"),num(n,"getAccessNetworkTechnology"),num(n,"getRoamingType")));
   CellStatus status=new CellStatus(radio,records,(Boolean)XposedHelpers.callMethod(ss,"isEmergencyOnly"));
   b.putString(k+"cellRegistration",status.registration);b.putString(k+"cellVoice",status.voice);b.putString(k+"cellData",status.data);b.putString(k+"networkType",status.technology);b.putString(k+"roamingState",status.roaming);b.putString(k+"networkConflict",status.conflict);
   b.putString(k+"servingOperator",radio==0?"—":ss.getOperatorAlphaLong()==null?"未读取":ss.getOperatorAlphaLong());
  }catch(Throwable e){b.putString(k+"networkError",e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage()));}
  try{int state=tm.getDataState();b.putString(k+"dataConnection",state==0?"未连接":state==1?"正在连接":state==2?"已连接":state==3?"已暂停":"未读取");}catch(Throwable ignored){}
  try{Object ims=XposedHelpers.callMethod(phone,"getImsPhone");Object caps=XposedHelpers.getObjectField(XposedHelpers.callMethod(ims,"getCallTracker"),"mMmTelCapabilities");
   b.putBoolean(k+"imsVoice",(Boolean)XposedHelpers.callMethod(caps,"isCapable",1));b.putBoolean(k+"imsVideo",(Boolean)XposedHelpers.callMethod(caps,"isCapable",2));b.putBoolean(k+"imsSms",(Boolean)XposedHelpers.callMethod(caps,"isCapable",8));b.putBoolean(k+"imsCapsKnown",true);
  }catch(Throwable ignored){}
 }
 private static int num(Object x,String method){return ((Number)XposedHelpers.callMethod(x,method)).intValue();}
}
