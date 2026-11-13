package io.github.wificalling.simcontrol;
public final class SmsActivationTest {
 static SmsModel value(int on){return SmsModel.parse("FIRMWARE_PROFILE_VERIFIED\nSMS_STATE slot=2 master="+on+" cached="+on+" home=0x80000005 roaming=0x00000005\nDCI_RELEASE status=1001\nLSM_DEINIT status=1\n",2,false);}
 static final class Session implements SmsActivation.Session {
  int reads,writes,checks;boolean reset,alwaysReset,uncertain,cancel;SmsModel current=value(0);
  public SmsModel read(){reads++;if(alwaysReset||(reset&&reads==1))current=value(0);return current;}
  public SmsModel apply()throws Exception{writes++;if(uncertain)throw new Exception("uncertain write");return current=value(1);}
  public void check()throws Exception{checks++;if(cancel&&reads>0)throw new Exception("cancelled");}
  public void pause(){}
 }
 static void fails(Session s,boolean overwrite,String expected)throws Exception{try{SmsActivation.settle(s,overwrite,1,5,5,SmsActivation.key(value(1)));throw new AssertionError("accepted failure");}catch(Exception e){assert e.getMessage().contains(expected):e.getMessage();}}
 public static void main(String[] args)throws Exception{
  Session s=new Session();SmsModel out=SmsActivation.settle(s,true,1,5,5,"");assert s.writes==1&&s.reads==3&&out.home==0x80000005L;
  s=new Session();s.current=value(1);SmsActivation.settle(s,true,1,5,5,"");assert s.writes==1:"confirmed override must explicitly sync after startup";
  s=new Session();s.reset=true;SmsActivation.settle(s,true,1,5,5,"");assert s.writes==2&&s.reads==4;
  s=new Session();s.alwaysReset=true;fails(s,true,"未保持");assert s.writes==2;
  s=new Session();s.uncertain=true;fails(s,true,"uncertain");assert s.writes==1&&s.reads==0;
  s=new Session();s.cancel=true;fails(s,true,"cancelled");assert s.writes==1;
  s=new Session();s.current=value(1);SmsActivation.settle(s,false,1,5,5,SmsActivation.key(value(1)));assert s.writes==0&&s.reads==3;
  s=new Session();fails(s,false,"变化");assert s.writes==0;
  assert !SmsActivation.matches(value(0),1,5,5);assert SmsActivation.matches(value(1),1,5,5);
  System.out.println("PASS: post-start explicit sync, three stable reads, bounded repair, uncertain write/cancellation stop, keep-plan no write, unknown-bit preservation");
 }
}
