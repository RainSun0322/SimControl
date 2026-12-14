package io.github.wificalling.simcontrol;
import android.content.Context;
import android.os.Bundle;
/** Each diagnostic keeps its own successful value, attempt/error and IMS generation. */
final class QueryStore {
 static Bundle start(Bundle state,int s){Bundle b=new Bundle();b.putString("cacheIdentity"+s,state.getString(Contract.k(s,"identity"),""));b.putLong("cacheEpoch",state.getLong("epoch"));return b;}
 static void country(Bundle b,int s,NativeTools.Country c,Bundle state){String k=Contract.k(s,"");long now=System.currentTimeMillis();b.putString(k+"countryDynamic",c.dynamic);b.putString(k+"countryStored",c.stored);b.putBoolean(k+"countryPresent",c.present);b.putString(k+"countrySnapshot",c.display);b.putString(k+"countryRaw",c.valid());b.putLong(k+"countryTime",now);b.putLong(k+"countryAttempt",now);b.putLong(k+"countryHal",state.getLong(k+"imsHalEpoch",-1));b.putInt(k+"countryPid",state.getInt("imsPid",-1));b.putString(k+"countryError","");}
 static void sms(Bundle b,int s,SmsModel sms,Bundle state){String k=Contract.k(s,"");long now=System.currentTimeMillis();b.putString(k+"smsSnapshot",sms.display());b.putString(k+"smsKeySnapshot",NativeTools.smsKey(sms));b.putBoolean(k+"snapshotSmsPresent",sms.present);b.putInt(k+"snapshotMaster",sms.master);b.putInt(k+"snapshotCached",sms.cached);b.putInt(k+"snapshotHome",(int)(sms.home&SmsModel.KNOWN));b.putInt(k+"snapshotRoaming",(int)(sms.roaming&SmsModel.KNOWN));b.putLong(k+"snapshotHomeAll",sms.home);b.putLong(k+"snapshotRoamingAll",sms.roaming);b.putLong(k+"smsTime",now);b.putLong(k+"smsAttempt",now);b.putLong(k+"snapshotTime",now);b.putLong(k+"smsHal",state.getLong(k+"imsHalEpoch",-1));b.putInt(k+"smsPid",state.getInt("imsPid",-1));b.putString(k+"smsError","");}
 static void error(Bundle b,int s,String kind,Exception e){String k=Contract.k(s,"");b.putLong(k+kind+"Attempt",System.currentTimeMillis());b.putString(k+kind+"Error",e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
 static boolean valid(Bundle b,int s,String kind){String k=Contract.k(s,"");return StatusViewModel.live(b)&&b.getInt(k+kind+"Pid",-2)==b.getInt("imsPid",-1)&&b.getLong(k+kind+"Time",0)>0&&b.getString(k+kind+"Error","").isEmpty()&&b.getLong(k+kind+"Hal",-2)==b.getLong(k+"imsHalEpoch",-1);}
 static void recordEfs(Context context,Coordinator c,Bundle initial,int s,String value){
  Bundle sample=start(initial,s);String k=Contract.k(s,"");long now=System.currentTimeMillis();
  sample.putString(k+"efsSnapshot",value);
  sample.putLong(k+"efsTime",now);sample.putLong(k+"efsAttempt",now);
  sample.putLong(k+"efsHal",initial.getLong(k+"imsHalEpoch",-1));
  sample.putInt(k+"efsPid",initial.getInt("imsPid",-1));sample.putString(k+"efsError","");
  commit(context,c,sample,initial.getLong("epoch"));
 }
 static void query(Context context,Coordinator c,Coordinator.Progress progress)throws Exception{
  Bundle initial=c.state();long epoch=initial.getLong("epoch");
  if(android.os.SystemClock.elapsedRealtime()-initial.getLong("phoneTime",0)>5000)throw new IllegalStateException("电话服务尚未连接");
  for(int s=0;s<2;s++){
   String k=Contract.k(s,"");if(initial.getInt(k+"subId",-1)<0)continue;
   if(initial.getBoolean("imsNetworkQueryReady")){progress.show("正在查询卡 "+(s+1)+" · 注册后的 IMS 服务");Bundle request=new Bundle();request.putString("identity",initial.getString(k+"identity",""));try{Rpc.request(context,"ims","networkStatus",s,request,epoch);}catch(Exception e){if(c.state().getLong("epoch")!=epoch)throw e;progress.show("IMS 服务查询未完成："+e.getMessage());}}
   if(Contract.VENUS){
    progress.show("正在读取卡 "+(s+1)+" · IMS 持久国家码");
    Bundle sample=start(initial,s);
    try{sample.putString(k+"nasState",NativeTools.servingNetwork(context,s));}
    catch(Exception e){sample.putString(k+"nasState","等待基带回报");}
    try{
     sample.putString(k+"efsSnapshot",NativeTools.efs(context,s));
     long now=System.currentTimeMillis();
     sample.putLong(k+"efsTime",now);sample.putLong(k+"efsAttempt",now);
     sample.putLong(k+"efsHal",initial.getLong(k+"imsHalEpoch",-1));
     sample.putInt(k+"efsPid",initial.getInt("imsPid",-1));sample.putString(k+"efsError","");
    }catch(Exception e){error(sample,s,"efs",e);}
    commit(context,c,sample,epoch);
    continue;
   }
   progress.show("正在查询卡 "+(s+1)+" · 国家码");Bundle cache=start(initial,s);
   try{country(cache,s,NativeTools.country(context,s),initial);}catch(Exception e){error(cache,s,"country",e);}commit(context,c,cache,epoch);
   progress.show("正在查询卡 "+(s+1)+" · IMS 能力");cache=start(initial,s);
   try{sms(cache,s,NativeTools.sms(context,s),initial);}catch(Exception e){error(cache,s,"sms",e);}commit(context,c,cache,epoch);
   progress.show("正在查询卡 "+(s+1)+" · 持久国家码");cache=start(initial,s);
   try{String value=NativeTools.efs(context,s);long now=System.currentTimeMillis();cache.putString(k+"efsSnapshot",value);cache.putLong(k+"efsTime",now);cache.putLong(k+"efsAttempt",now);cache.putLong(k+"efsHal",initial.getLong(k+"imsHalEpoch",-1));cache.putInt(k+"efsPid",initial.getInt("imsPid",-1));cache.putString(k+"efsError","");}catch(Exception e){error(cache,s,"efs",e);}commit(context,c,cache,epoch);
  }
 }
 private static void commit(Context context,Coordinator c,Bundle cache,long epoch){if(c.state().getLong("epoch")!=epoch)throw new IllegalStateException("网络或配置已变化，请重新查询");Contract.call(context,"snapshotCache",cache);}
}
