package io.github.wificalling.simcontrol;
public final class ReportedProcessTest {
 public static void main(String[] args){
  ReportedProcess ims=new ReportedProcess(),phone=new ReportedProcess();long epoch=1;
  assert !ims.update(null):"A partial report before the first heartbeat must not invent a process";
  if(ims.update(3006))epoch++;if(phone.update(3069))epoch++;
  long ticket=epoch;
  for(int n=0;n<100;n++){
   // Query-start invalidation, registration notification, query result, normal heartbeat.
   if(ims.update(null))epoch++;if(ims.update(null))epoch++;if(ims.update(null))epoch++;
   if(ims.update(3006))epoch++;if(phone.update(3069))epoch++;
   assert epoch==ticket:"Normal status reports cancelled an in-flight operation";
  }
  assert ims.update(4006):"Actual IMS restart must invalidate an operation";
  assert !ims.update(null)&&!ims.update(4006):"Partial reports must retain the new process";
  assert !phone.update(3069):"IMS reports must not alter the phone process";
  assert phone.update(4069):"Actual phone restart must still invalidate an operation";
  for(int invalid:new int[]{-1,0,-20}){
   try{ims.update(invalid);throw new AssertionError("Invalid PID accepted");}catch(IllegalArgumentException expected){}
   assert !ims.update(4006):"Rejected PID must not change the tracked process";
  }
  System.out.println("PASS: 100 interleaved query/notification/heartbeat cycles preserve operation token; real IMS/phone restarts invalidate; absent/invalid PID cannot replace known process");
 }
}
