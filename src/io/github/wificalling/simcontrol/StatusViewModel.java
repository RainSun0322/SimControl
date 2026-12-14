package io.github.wificalling.simcontrol;
import android.os.*;
import java.util.*;
import java.text.DateFormat;
final class StatusViewModel {
 static final class Item {final String title,target,actual,result,details,carrier;Item(String t,String g,String a,String r,String d){this(t,g,a,r,d,"");}Item(String t,String g,String a,String r,String d,String c){title=t;target=g;actual=a;result=r;details=d;carrier=c;}}
 static boolean live(Bundle b){return b.getInt("phonePid",-1)>0&&SystemClock.elapsedRealtime()-b.getLong("phoneTime",0)<5000;}
 static boolean processing(Bundle b){long time=b.getLong("applyTime",0);return time>0&&System.currentTimeMillis()-time<45000;}
 static String yes(Bundle b,String key){return b.containsKey(key)?b.getBoolean(key)?"开启":"关闭":"未读取";}
 static String stamp(long time){return time==0?"尚未查询":DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM).format(new Date(time));}
 static String country(String code){String valid=CountryPolicy.normalize(code);return valid.isEmpty()?code.isEmpty()?"未设置":code:valid+" · "+new Locale("",valid).getDisplayCountry(Locale.SIMPLIFIED_CHINESE);}
 static String protection(Bundle b,int s){String k=Contract.k(s,"");int mode=b.getInt(k+"protection",2);if(mode==0)return "不启用保护";int mask=b.getInt(k+"sources",1<<(1-s));return (mode==1?"标准":"严格")+" · "+(mask==0?"无数据触发卡":mask==3?"两卡数据触发":"卡 "+(mask==1?1:2)+" 数据触发");}
 static String recovery(Bundle b,int s){String k=Contract.k(s,"");if(b.getInt(k+"protection",2)==0)return "保护未启用";int mode=b.getInt(k+"recovery",0);return mode==1?"指定 Wi-Fi · "+b.getString(k+"ssid",""):mode==2?"指定公网 IP · "+b.getString(k+"ip",""):"手动重新开启";}
 static String wfcState(Bundle b,int s){String k=Contract.k(s,"");if(!live(b))return "等待电话服务";if(b.getInt(k+"subId",-1)<0)return "未插卡";if(b.getBoolean(k+"wfcAvailable"))return "VoWiFi 已注册";if(b.getBoolean("override"))return "普通飞行模式";if(b.getBoolean(k+"paused"))return "等待自动恢复";if(b.getBoolean(k+"wfcUser"))return "已开启，尚未注册";if(b.getBoolean(k+"intent")&&Contract.blocked(b,s))return "等待保护条件解除";String phase=b.getString(k+"phase","");if(phase.contains("数据")||phase.contains("断开"))return "已由保护关闭";return "VoWiFi 已关闭";}
 static String countryPlan(Bundle b,int s){String k=Contract.k(s,"");if(!b.getBoolean(k+"fixCountry",true))return "保持当前国家码";String code=b.getString(k+"country","");return code.isEmpty()?"跟随 SIM · "+country(b.getString(k+"simCountry","")):"修正为 "+country(code);}
 static String imsPlan(Bundle b,int s){String k=Contract.k(s,"");return !b.getBoolean(k+"overwrite")?"保持当前能力":"归属地："+SmsModel.names(b.getInt(k+"home",5))+"\n漫游："+SmsModel.names(b.getInt(k+"roaming",5));}
 static Boolean flag(Bundle b,String key){return b.containsKey(key)?b.getBoolean(key):null;}
 static List<Item> items(Bundle b,int s){
  String k=Contract.k(s,"");ArrayList<Item> out=new ArrayList<>();boolean enabled=b.getBoolean("enabled"),over=b.getBoolean("override"),fresh=live(b),changing=processing(b);
  int radio=b.getInt(k+"radio",-1);String radioText=!fresh||radio<0?"未读取":radio==1?"开启":"关闭";
  out.add(new Item("蜂窝搜索",over?"普通飞行模式覆盖":b.getBoolean(k+"cell")?"允许":"不允许","无线电"+radioText,StatusComparison.radio(enabled,over,b.getBoolean(k+"cell"),radio,fresh,changing),"网络注册："+b.getString(k+"cellRegistration","未读取")+"\n网络："+b.getString(k+"servingOperator","未读取")+" · "+b.getString(k+"networkType","未读取")+"\n漫游："+b.getString(k+"roamingState","未读取")+"\n移动数据开关："+yes(b,k+"data")+"；连接："+b.getString(k+"dataConnection","未读取")+"\n蜂窝语音："+b.getString(k+"cellVoice","未读取")+"；蜂窝数据："+b.getString(k+"cellData","未读取")+"\n采集："+stamp(b.getLong(k+"networkTime"))+(!b.getString(k+"networkConflict","").isEmpty()?"\n"+b.getString(k+"networkConflict"):"")+(!b.getString(k+"networkError","").isEmpty()?"\n读取提示："+b.getString(k+"networkError"):"")));
  if(Contract.VENUS){
   Item cell=out.get(0);
   out.set(0,new Item(cell.title,cell.target,cell.actual,cell.result,
       "基带驻网："+b.getString(k+"nasState","待查询")+" · "+stamp(b.getLong(k+"efsAttempt"))+"\n"+cell.details));
  }
  boolean allowed=b.getBoolean(k+"wfc"),intent=b.getBoolean(k+"intent"),paused=b.getBoolean(k+"paused"),blocked=Contract.blocked(b,s);
  String goal=over?"普通飞行模式关闭":!allowed?"不允许":paused?"保护关闭 · 等待恢复":!intent?"允许 · 当前手动关闭":blocked?"保护条件阻止开启":"允许 · 已确认开启";
  out.add(new Item("Wi-Fi 通话",goal,wfcState(b,s),StatusComparison.wfc(enabled,over,allowed,intent,paused,blocked,flag(b,k+"wfcUser"),flag(b,k+"wfcAvailable"),fresh,changing),"系统 WFC 开关："+yes(b,k+"wfcUser")+"\nIMS 注册："+yes(b,k+"imsRegistered")+"\nAndroid 汇总能力："+(fresh&&b.getBoolean(k+"imsCapsKnown")?"语音 "+yes(b,k+"imsVoice")+" · 视频 "+yes(b,k+"imsVideo")+" · SMS "+yes(b,k+"imsSms"):"未读取")+"\n流程："+b.getString(k+"phase","等待操作")));
  boolean networkKnown=networkImsFresh(b,s);boolean networkRegistered=networkKnown&&b.getInt(k+"networkImsState",-1)==1;
  String networkActual=!networkKnown?"待查询":!networkRegistered?"未注册":ImsServiceStatus.available(b.getString(k+"networkImsRows",""));
  String networkDetails="来源：本机 IMS HAL 注册与服务查询\n采集："+stamp(b.getLong(k+"networkImsTime"))+"\n"+b.getString(k+"networkImsDetails","尚未查询")+(b.getString(k+"networkImsError","").isEmpty()?"":"\n读取提示："+b.getString(k+"networkImsError"))+"\n服务状态由基带上报；不代表短信已经实际送达。";
  boolean fix=b.getBoolean(k+"fixCountry",true);String target=fix?b.getString(k+"country",""):b.getString(k+"acceptedCountry","");if(fix&&target.isEmpty())target=b.getString(k+"simCountry","");boolean applicable=enabled&&Contract.bound(b,s);
  if(Contract.VENUS){
   String ack=b.getString(k+"imsCountry","");
   String stored=CountryPolicy.normalize(b.getString(k+"efsSnapshot",""));
   boolean differs=!stored.isEmpty()&&!ack.isEmpty()&&!ack.equalsIgnoreCase(stored);
   out.add(new Item("国家码",countryPlan(b,s),(ack.isEmpty()?"等待 IMS 响应":"IMS 回应 "+country(ack))+
     (stored.isEmpty()?"":"\nEFS "+country(stored)),
     StatusComparison.compare(!ack.isEmpty(),applicable&&fix,changing,false,!differs&&ack.equalsIgnoreCase(target)),
     "IMS 已确认："+country(ack)+"\nSIM 归属地："+country(b.getString(k+"simCountry",""))+"\n网络地区："+country(b.getString(k+"netCountryActual",""))+
     "\nEFS 持久值："+b.getString(k+"efsSnapshot","待查询")+" · "+stamp(b.getLong(k+"efsTime"))+error(b,k,"efs")));
   out.add(new Item("IMS 能力","跟随系统与运营商",networkActual,networkKnown?"已查询":"待查询",networkDetails,networkActual));
   return out;
  }
  boolean known=QueryStore.valid(b,s,"country");String actual=b.getString(k+"countryRaw","");String countryActual=!known?"未读取；可查看上次结果":!b.getBoolean(k+"countryPresent")?"IMS 国家码对象尚未建立":actual.isEmpty()?"动态 / 运行缓存尚未一致":country(actual);
  out.add(new Item("国家码",countryPlan(b,s),countryActual,StatusComparison.compare(known,applicable,changing,false,!CountryPolicy.normalize(target).isEmpty()&&CountryPolicy.normalize(target).equals(actual)),"动态值："+display(b,k+"countryDynamic")+"\n运行缓存（RAM）："+display(b,k+"countryStored")+"\n成功采集："+stamp(b.getLong(k+"countryTime"))+"\n最近尝试："+stamp(b.getLong(k+"countryAttempt"))+error(b,k,"country")+"\nEFS（独立参考）："+b.getString(k+"efsSnapshot","未读取")+" · "+stamp(b.getLong(k+"efsTime"))+error(b,k,"efs")+"\nSIM 归属国家："+country(b.getString(k+"simCountry",""))));
  boolean smsKnown=QueryStore.valid(b,s,"sms")&&b.getBoolean(k+"snapshotSmsPresent");boolean overwrite=b.getBoolean(k+"overwrite");boolean match=b.getInt(k+"master",1)==b.getInt(k+"snapshotMaster",-1)&&b.getInt(k+"snapshotCached",-1)==b.getInt(k+"snapshotMaster",-2)&&b.getInt(k+"home",5)==b.getInt(k+"snapshotHome",-1)&&b.getInt(k+"roaming",5)==b.getInt(k+"snapshotRoaming",-1);
  String detail="本机基带配置（不是运营商远端结果）\n启用 IMS 短信："+(b.containsKey(k+"snapshotMaster")?b.getInt(k+"snapshotMaster")==1?"开启":"关闭":"未读取")+"\n本机短信处理缓存："+(b.containsKey(k+"snapshotCached")?b.getInt(k+"snapshotCached")==1?"开启":"关闭":"未读取")+"\n采集："+stamp(b.getLong(k+"smsTime"))+error(b,k,"sms");
  for(int domain=0;domain<2;domain++){String name=domain==0?"home":"roaming",label=domain==0?"归属地":"漫游";int value=b.getInt(k+(domain==0?"snapshotHome":"snapshotRoaming"),0);detail+="\n\n"+label+"能力";for(int i=0;i<SmsModel.BITS.length;i++){boolean actualBit=(value&SmsModel.BITS[i])!=0,expected=(b.getInt(k+name,5)&SmsModel.BITS[i])!=0;detail+="\n"+SmsModel.NAMES[i]+"："+(!smsKnown?"未读取":actualBit?"开启":"关闭")+(overwrite?" / 目标"+(expected?"开启":"关闭")+(smsKnown?(actualBit==expected?" · 一致":" · 不一致"):""):"");}}
  out.add(new Item("IMS 能力",overwrite?"覆盖已确认的能力方案":"保持当前",smsKnown?(b.getInt(k+"snapshotMaster")==0?"本机 IMS 短信未启用\n":"本机 IMS 短信已启用\n")+"归属地："+SmsModel.names(b.getInt(k+"snapshotHome"))+"\n漫游："+SmsModel.names(b.getInt(k+"snapshotRoaming")):"未读取；可查看上次结果",StatusComparison.compare(smsKnown,applicable&&overwrite,changing,false,match),detail+"\n\n运营商返回明细\n"+networkDetails,networkActual));
  return out;
 }
 static boolean networkImsFresh(Bundle b,int s){String k=Contract.k(s,"");long age=SystemClock.elapsedRealtime()-b.getLong(k+"networkImsElapsed",0);return live(b)&&b.getBoolean(k+"networkImsKnown")&&age>=0&&age<120000&&b.getInt(k+"networkImsPid",-2)==b.getInt("imsPid",-1)&&b.getLong(k+"networkImsHal",-2)==b.getLong(k+"imsHalEpoch",-1)&&b.getString(k+"networkImsIdentity","").equals(b.getString(k+"identity",""))&&(b.getInt(k+"networkImsState",-1)==1)==b.getBoolean(k+"imsRegistered");}
 static String display(Bundle b,String key){return b.containsKey(key)?b.getString(key,"").isEmpty()?"动态对象尚未建立 / 未设置":b.getString(key):"未读取";}
 static String error(Bundle b,String k,String kind){String e=b.getString(k+kind+"Error","");return e.isEmpty()?"":"\n最近读取失败："+e;}
 static String readable(Bundle b){StringBuilder out=new StringBuilder("双卡网络状态\n"+stamp(System.currentTimeMillis())+"\n");for(int s=0;s<2;s++){out.append("\n卡 ").append(s+1).append(" · ").append(b.getString(Contract.k(s,"simName"),"未读取")).append('\n');for(Item i:items(b,s)){out.append(i.title).append(" · ").append(i.result).append("\n设置目标：").append(i.target).append(!Contract.VENUS&&i.title.equals("IMS 能力")?"\n内存查询：":"\n实际结果：").append(i.actual).append('\n');if(!i.carrier.isEmpty())out.append("运营商返回：").append(i.carrier).append('\n');}}return out.toString();}
}
