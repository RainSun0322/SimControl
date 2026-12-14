package io.github.wificalling.simcontrol;
import android.content.Context;
import android.os.*;
import java.lang.reflect.*;
import java.util.*;
import de.robv.android.xposed.XposedHelpers;
/** Read-only HAL queries. No capability bit in the user's plan is used as a network result. */
final class ImsNetworkQuery {
 interface Session {void check()throws Exception;}
 interface Reply {void done(boolean ok,String error);}
 static void query(Context context,Handler worker,Object sender,Bundle command,int slot,Session session,Reply reply){
  String k=Contract.k(slot,"");Bundle sampled=Contract.call(context,"snapshot",null);Bundle result=new Bundle();
  result.putString("role","ims");result.putBoolean(k+"networkImsKnown",false);result.putString(k+"networkImsError","");
  final long started=SystemClock.elapsedRealtime();final boolean[] done={false};final int[] state={-1},rat={-1};
  final List<ImsServiceStatus.Entry> entries=new ArrayList<>();
  class Flow {
   void finish(Throwable error){if(done[0])return;done[0]=true;try{
    session.check();result.putLong(k+"networkImsTime",System.currentTimeMillis());result.putLong(k+"networkImsElapsed",started);
    result.putLong(k+"networkImsHal",sampled.getLong(k+"imsHalEpoch",-1));result.putInt(k+"networkImsPid",android.os.Process.myPid());result.putString(k+"networkImsIdentity",sampled.getString(k+"identity",""));
    result.putBoolean(k+"networkImsKnown",error==null);result.putString(k+"networkImsError",error==null?"":error.getMessage()==null?error.getClass().getSimpleName():error.getMessage());
    if(error==null){result.putInt(k+"networkImsState",state[0]);result.putInt(k+"networkImsRat",rat[0]);result.putString(k+"networkImsRows",ImsServiceStatus.rows(entries,state[0],rat[0]));result.putString(k+"networkImsDetails",ImsServiceStatus.details(entries));}
    Contract.call(context,"report",result);reply.done(error==null,error==null?"":result.getString(k+"networkImsError"));
   }catch(Throwable failure){reply.done(false,String.valueOf(failure));}}
   void request(String method,int step){if(done[0])return;try{session.check();
    Handler callback=new Handler(worker.getLooper()){@Override public void handleMessage(Message message){
     if(done[0])return;try{session.check();Object error=XposedHelpers.getObjectField(message.obj,"exception");if(error!=null)throw new IllegalStateException(String.valueOf(error));Object value=XposedHelpers.getObjectField(message.obj,"result");if(value==null)throw new IllegalStateException("IMS 未返回数据");
      if(step==0){state[0]=num(value,"getState");rat[0]=num(value,"getRadioTech");request("queryServiceStatus",1);}
      else if(step==1){if(!(value instanceof List))throw new IllegalStateException("未知 IMS 服务响应格式");for(Object service:(List<?>)value){if(service==null)continue;boolean valid=XposedHelpers.getBooleanField(service,"isValid");int type=XposedHelpers.getIntField(service,"type");Object[] access=(Object[])XposedHelpers.getObjectField(service,"accessTechStatus");if(access==null)continue;
       for(Object a:access)if(a!=null)entries.add(new ImsServiceStatus.Entry(type,XposedHelpers.getIntField(a,"networkMode"),XposedHelpers.getIntField(a,"registered"),XposedHelpers.getIntField(a,"status"),XposedHelpers.getIntField(a,"restrictCause"),valid));}
       request("getImsRegistrationState",2);
      }else{if(state[0]!=num(value,"getState")||rat[0]!=num(value,"getRadioTech"))throw new IllegalStateException("查询期间 IMS 注册发生变化，请刷新");finish(null);}
     }catch(Throwable e){finish(e);}
    }};Method request=sender.getClass().getDeclaredMethod(method,Message.class);request.invoke(sender,callback.obtainMessage(1));
   }catch(InvocationTargetException e){finish(e.getCause()==null?e:e.getCause());}catch(Throwable e){finish(e);}}
  }
  // Invalidate the old result immediately; a failed refresh must not leave a green cached result.
  Contract.call(context,"report",result);Flow flow=new Flow();worker.postDelayed(()->flow.finish(new IllegalStateException("IMS 服务状态查询超时")),20000);flow.request("getImsRegistrationState",0);
 }
 private static int num(Object value,String method){return ((Number)XposedHelpers.callMethod(value,method)).intValue();}
}
