package io.github.wificalling.simcontrol;
import java.util.*;
/** IWLAN records do not describe a cellular connection, even when vendor labels transport WWAN. */
final class CellStatus {
 static final class Record {
  final int domain,transport,state,technology,roaming;
  Record(int d,int t,int s,int a,int r){domain=d;transport=t;state=s;technology=a;roaming=r;}
 }
 final String registration,voice,data,technology,roaming,conflict;
 CellStatus(int radio,List<Record> records,boolean emergency){
  String cs="未读取",ps="未读取",tech="",roam="未读取",note="";boolean registered=false,searching=false,denied=false;
  for(Record r:records){
   if(r.technology==18||r.transport!=1)continue;
   String text=registration(r.state);if((r.domain&1)!=0)cs=text;if((r.domain&2)!=0)ps=text;
   if(r.state==1||r.state==5){registered=true;if(r.technology!=0)tech=network(r.technology);roam=r.roaming==3?"国际漫游":r.roaming==2?"国内漫游":r.state==5||r.roaming==1?"漫游":"未漫游";}
   searching|=r.state==2;denied|=r.state==3;
  }
  if(radio==0){if(registered)note="无线电关闭，但仍有蜂窝注册记录；可能为旧记录";registration="无线电已关闭";voice=data="未连接";technology="—";roaming="不适用";}
  else {registration=radio<0?"未读取":registered?"已注册":emergency?"仅紧急服务":searching?"搜索中":denied?"注册被拒绝":records.isEmpty()?"未读取":"未注册";voice=cs;data=ps;technology=tech.isEmpty()?"—":tech;roaming=roam;}
  conflict=note;
 }
 static String registration(int s){switch(s){case 0:return "未注册";case 1:case 5:return "已注册";case 2:return "搜索中";case 3:return "注册被拒绝";case 4:return "未知";default:return "未读取";}}
 static String network(int t){switch(t){case 1:return "GPRS";case 2:return "EDGE";case 3:return "UMTS";case 4:return "CDMA";case 5:case 6:case 12:return "EVDO";case 7:return "1xRTT";case 8:return "HSDPA";case 9:return "HSUPA";case 10:case 15:return "HSPA";case 13:case 19:return "LTE";case 16:return "GSM";case 17:return "TD-SCDMA";case 18:return "IWLAN";case 20:return "5G";default:return "未知";}}
}
