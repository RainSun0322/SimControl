package io.github.wificalling.simcontrol;
/** Display policy uses applied cellular permission, never temporary signal/radio availability. */
final class IconPolicy {
 static final int NONE=0,SIGNAL=1,PLANE=2;
 static int base(boolean enabled,boolean airplane,boolean present,boolean allowCell){
  if(!enabled||airplane||!present)return NONE;
  return allowCell?SIGNAL:PLANE;
 }
 static boolean wfc(boolean enabled,boolean present,boolean available){return enabled&&present&&available;}
}
