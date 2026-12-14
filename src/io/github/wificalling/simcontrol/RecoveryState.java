package io.github.wificalling.simcontrol;
/** Persistent intent decisions, independent from network observations. */
final class RecoveryState {
 static boolean settled(boolean available,boolean wfcUser,boolean paused,boolean applied){
  return available||(wfcUser&&!paused&&applied);
 }
 static boolean pause(int protection,int recovery,boolean intent){return protection!=Policy.OFF&&recovery!=Policy.MANUAL&&intent;}
 static boolean clearIntentOnSave(boolean allow,boolean wasAllowed,int protection,int wasProtection){
  return !allow || (protection==Policy.OFF&&wasProtection!=Policy.OFF);
 }
 static long retry(int attempt){return Math.min(300000,15000L<<Math.min(Math.max(0,attempt),5));}
 static boolean stable(long now,long since){return now-since>=3000;}
}
