package io.github.wificalling.simcontrol;
public final class IntegrationPolicyTest {
 static int checks;
 static void yes(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 static void noAddress(String v){boolean rejected=false;try{IpAddress.parse(v);}catch(IllegalArgumentException e){rejected=true;}yes(rejected);}
 public static void main(String[]a){
  for(int r=0;r<4;r++)for(int w=0;w<4;w++){Policy.Plan p=new Policy.Plan(r,w);yes(p.radioMask==r&&p.wfcMask==w);yes(p.airplane==(r==0));yes(p.wifi==(w!=0?1:r==0?0:-1));}
  for(int level=0;level<3;level++)for(int source=0;source<4;source++)for(int data=0;data<4;data++)for(boolean wifi:new boolean[]{true,false})yes(Policy.blocks(level,source,data,wifi)==(level!=0&&((source&data)!=0||(level==2&&!wifi))));
  // Recovery must never override close, data protection, unknown SIM, missing intent or disconnected Wi-Fi.
  yes(Policy.recover(1,1,true,true,false,true,true,false,true,true));
  for(int i=0;i<10;i++){
   boolean paused=i!=0,intent=i!=1,override=i==2,allowed=i!=3,bound=i!=4,blocked=i==5,wifi=i!=6,match=i!=7;int mode=i==8?0:2,level=i==9?0:1;
   yes(!Policy.recover(level,mode,paused,intent,override,allowed,bound,blocked,wifi,match));
  }
  yes(RecoveryState.pause(1,2,true));yes(!RecoveryState.pause(0,2,true));yes(!RecoveryState.pause(1,0,true));yes(!RecoveryState.pause(2,1,false));
  yes(RecoveryState.clearIntentOnSave(false,true,1,1));yes(RecoveryState.clearIntentOnSave(true,true,0,1));yes(!RecoveryState.clearIntentOnSave(true,true,0,0));
  yes(RecoveryState.retry(0)==15000);yes(RecoveryState.retry(1)==30000);yes(RecoveryState.retry(2)==60000);yes(RecoveryState.retry(99)==300000);
  yes(Policy.ssid("\"Home WiFi \"").equals("Home WiFi "));yes(Policy.ssid("<unknown ssid>").isEmpty());yes(!Policy.ssid("home").equals("Home"));yes(!RecoveryState.stable(2999,0));yes(RecoveryState.stable(3000,0));
  yes(IpAddress.same("2001:4860:4860::8888","2001:4860:4860:0:0:0:0:8888"));yes(!IpAddress.same("8.8.8.8","8.8.4.4"));yes(IpAddress.parse("1.1.1.1").length==4);
  for(String v:new String[]{"localhost","8.8.8.8.evil","10.0.0.1","127.0.0.1","100.64.0.1","192.168.1.1","203.0.113.1","0.0.0.0","224.0.0.1","255.255.255.255","::1","fe80::1","fc00::1","2001:db8::1","1.1.1.256","01.1.1.1","8.8.8.8/32","2001:4860::1%eth0"})noAddress(v);
  yes(Policy.sameKeep("GB","GB"));yes(!Policy.sameKeep("null","GB"));yes(!Policy.sameKeep("",""));
  System.out.println("PASS "+checks+" integration policy checks: combinations, protection-off, restoration arbitration, SSID and IP parsing");
 }
}
