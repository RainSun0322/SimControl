package io.github.wificalling.simcontrol;
public final class NetworkSwitchStateTest {
 public static void main(String[] args){
  NetworkSwitchState s=new NetworkSwitchState();assert s.wifi(0)==0;
  long first=s.wifi(100);assert s.current(first);assert s.wifi(100)==0;
  s.data();assert !s.current(first);assert s.wifi(0)==0;
  long next=s.wifi(200);assert s.current(next);assert !s.current(first);
  assert s.wifi(200)==0;assert s.wifi(0)==0;
  long reconnected=s.wifi(200);assert s.current(reconnected);assert !s.current(next);
  long replacement=s.wifi(300);assert s.current(replacement);assert !s.current(reconnected);
  for(int i=0;i<1000;i++){s.data();assert !s.current(replacement);replacement=s.wifi(400+i);assert s.current(replacement);assert s.wifi(400+i)==0;}
  System.out.println("PASS: network handovers, duplicate callbacks, reconnect and 1000 queued Wi-Fi/data races");
 }
}
