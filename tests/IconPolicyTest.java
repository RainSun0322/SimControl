package io.github.wificalling.simcontrol;
public final class IconPolicyTest {
 public static void main(String[] args){
  int cases=0;
  for(int permissions=0;permissions<16;permissions++)for(int registered=0;registered<4;registered++)for(int plane=0;plane<2;plane++){
   for(int slot=0;slot<2;slot++){
    boolean cellular=(permissions&(1<<(slot*2)))!=0;
    boolean available=(registered&(1<<slot))!=0;
    int actual=IconPolicy.base(true,plane==1,true,cellular);
    assert actual==(plane==1?IconPolicy.NONE:cellular?IconPolicy.SIGNAL:IconPolicy.PLANE);
    assert IconPolicy.wfc(true,true,available)==available;
    assert IconPolicy.base(true,plane==1,false,cellular)==IconPolicy.NONE;
    assert !IconPolicy.wfc(true,false,available);
    assert IconPolicy.base(false,plane==1,true,cellular)==IconPolicy.NONE;
    assert !IconPolicy.wfc(false,true,available);
   }cases++;
  }
  System.out.println("IconPolicy: "+cases+" dual-SIM permission/registration/airplane combinations passed");
 }
}
