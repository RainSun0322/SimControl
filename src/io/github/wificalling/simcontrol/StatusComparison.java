package io.github.wificalling.simcontrol;
/** Comparison outcomes must distinguish unavailable readings, transients and effective overrides. */
final class StatusComparison {
 static String compare(boolean known,boolean applicable,boolean processing,boolean waiting,boolean matches){
  if(!applicable)return "不适用";if(!known)return "未读取";if(matches)return "已生效";if(processing)return "处理中";if(waiting)return "等待条件";return "不一致";
 }
 static String radio(boolean enabled,boolean override,boolean allow,int actual,boolean fresh,boolean processing){return compare(fresh&&actual>=0,enabled,processing,false,actual==(override||!allow?0:1));}
 static String wfc(boolean enabled,boolean override,boolean allowed,boolean intent,boolean paused,boolean blocked,Boolean user,Boolean available,boolean fresh,boolean processing){
  boolean target=!override&&allowed&&intent&&!paused&&!blocked;
  boolean matches=target?Boolean.TRUE.equals(available):Boolean.FALSE.equals(user)&&Boolean.FALSE.equals(available);
  return compare(fresh&&user!=null&&available!=null,enabled,processing,target||paused||blocked,matches);
 }
}
