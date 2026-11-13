package io.github.wificalling.simcontrol;
import java.util.*;
/** Modem-reported access-specific service status; never inferred from the configured mask. */
final class ImsServiceStatus {
 static final class Entry {
  final int type,rat,registration,status,restriction;final boolean valid;
  Entry(int t,int r,int g,int s,int c,boolean v){type=t;rat=r;registration=g;status=s;restriction=c;valid=v;}
 }
 static String name(int type){switch(type){case 0:return "语音";case 1:return "视频（发送）";case 2:return "视频（接收）";case 3:return "视频（双向）";case 5:return "SMS 短信";case 25:return "UT 补充业务";default:return "服务 "+type;}}
 static String rat(int value){switch(value){case 18:return "Wi-Fi / IWLAN";case 14:return "LTE";case 20:return "NR";case 0:case -1:case Integer.MAX_VALUE:return "未上报";default:return "接入类型 "+value;}}
 static String registration(int value){return value==1?"已注册":value==2?"未注册":value==3?"正在注册":"未上报";}
 static String availability(Entry e,int overallState,int overallRat){
  if(!e.valid)return "未上报";
  if(e.status==3)return "不支持";
  if(e.status==0)return "不可用";
  if(e.status!=1&&e.status!=2)return "未上报";
  if(e.rat!=overallRat)return "其他接入网络上报";
  if(overallState!=1||e.registration==2||e.registration==3)return "尚未注册可用";
  if(e.registration!=1)return "可用性已上报，注册状态未上报";
  if(e.status==1||e.restriction!=0)return "受限可用";
  return "已注册可用";
 }
 static String rows(List<Entry> entries,int state,int rat){
  StringBuilder out=new StringBuilder();int[] types={0,3,1,2,5,25};
  for(int t:types){boolean found=false;for(Entry e:entries)if(e.type==t&&e.rat==rat&&e.valid){if(out.length()>0)out.append('\n');out.append(name(t)).append("：").append(availability(e,state,rat));found=true;}
   if(!found){if(out.length()>0)out.append('\n');out.append(name(t)).append("：未上报");}}
  return out.toString();
 }
 /** Summarize the existing HAL rows without treating unregistered or missing reports as available. */
 static String available(String rows){
  LinkedHashMap<String,Boolean> services=new LinkedHashMap<>();
  for(String row:rows.split("\n")){int colon=row.indexOf('：');if(colon<0)continue;String name=row.substring(0,colon),state=row.substring(colon+1).trim();boolean full=state.equals("已注册可用");if(!full&&!state.equals("受限可用"))continue;
   if(name.startsWith("视频"))name="视频";if(name.equals("SMS 短信"))name="SMS";if(name.equals("UT 补充业务"))name="UT";
   services.put(name,full||Boolean.TRUE.equals(services.get(name)));
  }
  StringBuilder out=new StringBuilder();for(Map.Entry<String,Boolean> e:services.entrySet()){if(out.length()>0)out.append(" · ");out.append(e.getKey());if(!e.getValue())out.append("（受限）");}return out.length()==0?"暂无可用服务":out.toString();
 }
 static String details(List<Entry> entries){StringBuilder out=new StringBuilder();for(Entry e:entries){if(out.length()>0)out.append('\n');out.append(name(e.type)).append(" · ").append(rat(e.rat)).append(" · ").append(registration(e.registration)).append(" · 状态 ").append(e.status).append(" · 限制原因 ").append(e.restriction).append(e.valid?"":" · 无效条目");}return out.length()==0?"未上报服务条目":out.toString();}
}
