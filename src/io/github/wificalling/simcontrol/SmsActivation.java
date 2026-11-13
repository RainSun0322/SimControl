package io.github.wificalling.simcontrol;
/** Reconcile after IMS starts; stable readbacks, bounded repairs, no retries of uncertain writes. */
final class SmsActivation {
 interface Session {
  SmsModel read()throws Exception;
  SmsModel apply()throws Exception;
  void check()throws Exception;
  void pause()throws Exception;
 }
 static boolean matches(SmsModel s,int master,int home,int roaming){return s.present&&s.master==master&&s.cached==master&&(s.home&SmsModel.KNOWN)==home&&(s.roaming&SmsModel.KNOWN)==roaming;}
 static SmsModel settle(Session session,boolean overwrite,int master,int home,int roaming,String accepted)throws Exception{
  int stable=0,repairs=0;SmsModel last=null;
  if(overwrite){session.check();last=session.apply();repairs=1;session.check();if(!matches(last,master,home,roaming))throw new IllegalStateException("IMS 能力写入后读回不一致");}
  for(int i=0;i<7;i++){
   session.check();last=session.read();session.check();
   boolean match=overwrite?matches(last,master,home,roaming):last.present&&key(last).equals(accepted);
   if(!match){
    stable=0;if(!overwrite)throw new IllegalStateException("IMS 能力在启动后变化，请刷新并重新确认");
    if(repairs>=2)throw new IllegalStateException("IMS 能力连续读回未保持目标值");
    // Only an observed mismatch starts a new apply. An exception escapes without retry.
    last=session.apply();repairs++;session.check();
    if(!matches(last,master,home,roaming))throw new IllegalStateException("IMS 能力最终读回不一致");
   }else if(++stable>=3)return last;
   session.pause();
  }
  throw new IllegalStateException("IMS 能力尚未稳定，请重新查询");
 }
 static String key(SmsModel s){return s.present?s.master+":"+s.cached+":"+s.home+":"+s.roaming:"absent";}
}
