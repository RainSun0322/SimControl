package io.github.wificalling.simcontrol;
import java.util.*;
public final class ImsServiceStatusTest {
 static ImsServiceStatus.Entry e(int t,int r,int g,int s,int c,boolean v){return new ImsServiceStatus.Entry(t,r,g,s,c,v);}
 public static void main(String[] args){
  assert ImsServiceStatus.availability(e(5,18,1,2,0,true),1,18).equals("已注册可用");
  assert ImsServiceStatus.availability(e(5,18,2,2,0,true),1,18).equals("尚未注册可用");
  assert ImsServiceStatus.availability(e(5,18,1,2,0,true),2,18).equals("尚未注册可用");
  assert ImsServiceStatus.availability(e(5,18,0,2,0,true),1,18).contains("未上报");
  assert ImsServiceStatus.availability(e(5,18,1,2,3,true),1,18).equals("受限可用");
  assert ImsServiceStatus.availability(e(5,18,1,1,0,true),1,18).equals("受限可用");
  assert ImsServiceStatus.availability(e(5,14,1,2,0,true),1,18).equals("其他接入网络上报");
  assert ImsServiceStatus.availability(e(5,18,1,2,0,false),1,18).equals("未上报");
  assert ImsServiceStatus.availability(e(5,18,1,77,0,true),1,18).equals("未上报");
  String rows=ImsServiceStatus.rows(Arrays.asList(e(0,18,1,2,0,true),e(5,18,2,0,0,true),e(25,0,2,0,0,true)),1,18);
  assert rows.contains("语音：已注册可用")&&rows.contains("SMS 短信：不可用")&&rows.contains("UT 补充业务：未上报");
  assert !ImsServiceStatus.rows(Arrays.asList(e(5,14,1,2,0,true)),1,18).contains("已注册可用");
  assert ImsServiceStatus.rows(Collections.emptyList(),1,18).contains("SMS 短信：未上报");
  assert !ImsServiceStatus.rat(19).equals("Wi-Fi");
  assert ImsServiceStatus.available("语音：已注册可用\n视频（发送）：已注册可用\n视频（接收）：已注册可用\nSMS 短信：已注册可用\nUT 补充业务：未上报").equals("语音 · 视频 · SMS");
  assert ImsServiceStatus.available("语音：尚未注册可用\nSMS 短信：不可用\nUT 补充业务：不支持").equals("暂无可用服务");
  assert ImsServiceStatus.available("视频（发送）：受限可用\n视频（双向）：已注册可用\nSMS 短信：受限可用").equals("视频 · SMS（受限）");
  assert ImsServiceStatus.available("").equals("暂无可用服务");
  int checks=0;for(int reg:new int[]{-1,0,1,2,3})for(int overall:new int[]{-1,0,1,2,3})for(int status:new int[]{-1,0,1,2,3,99})for(int restriction:new int[]{0,1}){
   boolean available=ImsServiceStatus.availability(e(5,18,reg,status,restriction,true),overall,18).equals("已注册可用");
   assert available==(reg==1&&overall==1&&status==2&&restriction==0);checks++;
  }
  System.out.println("PASS: "+checks+" registration/capability combinations; missing, invalid, transport mismatch, restriction and observed handset voice/SMS separation");
 }
}
