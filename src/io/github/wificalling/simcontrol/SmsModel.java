package io.github.wificalling.simcontrol;

import java.util.HashMap;
import java.util.Map;

/** Capability masks are policy settings, not Android/network service availability. */
public final class SmsModel {
    public static final int KNOWN = 0x87ff;
    public static final int DEFAULT = 5;
    public static final int[] BITS = {1,2,4,8,16,32,64,128,256,512,1024,32768};
    public static final String[] NAMES = {"语音", "视频通话", "SMS 短信", "即时消息", "视频共享", "图像共享", "MSRP", "位置服务", "在线状态", "文件传输", "全部 RCS", "运营商默认"};
    public final int slot;
    public final boolean present;
    public final long home, roaming;
    public final int master, cached;
    private SmsModel(int slot, boolean present, int master, int cached, long home, long roaming) {
        this.slot=slot;this.present=present;this.master=master;this.cached=cached;this.home=home;this.roaming=roaming;
    }
    public static String command(int slot, int home, int roaming) {
        if ((slot!=1 && slot!=2) || home<0 || roaming<0 || ((home|roaming)&~KNOWN)!=0)
            throw new IllegalArgumentException("无效的卡槽或服务选择");
        return "services "+slot+" "+home+" "+roaming;
    }
    public static String masterCommand(int slot, boolean enabled) {
        if(slot!=1 && slot!=2)throw new IllegalArgumentException("无效的卡槽");
        return "set "+slot+" --master "+(enabled?1:0)+" --sync";
    }
    public static SmsModel parse(String raw,int slot,boolean writing) {
        if (!raw.contains("FIRMWARE_PROFILE_VERIFIED") || !raw.contains("DCI_RELEASE status=1001") || !raw.contains("LSM_DEINIT status=1"))
            throw new IllegalArgumentException("固件检查、读取或诊断释放未完整成功");
        if(writing && !raw.contains("RESULT success=1 ")) throw new IllegalArgumentException("写入或同步没有完整完成，请重新读取");
        SmsModel result=null;
        for(String line:raw.replace("\r", "").split("\n")) {
            if(line.equals("SMS_SLOT slot="+slot+" objects=absent")) result=new SmsModel(slot,false,0,0,0,0);
            if(!line.startsWith("SMS_STATE "))continue;
            Map<String,String> fields=new HashMap<>();
            for(String part:line.split(" +")){int at=part.indexOf('=');if(at>0)fields.put(part.substring(0,at),part.substring(at+1));}
            try {
                int actual=Integer.parseInt(fields.get("slot"));if(actual!=slot)continue;
                int master=Integer.parseInt(fields.get("master")),cached=Integer.parseInt(fields.get("cached"));
                long home=Long.decode(fields.get("home")),roaming=Long.decode(fields.get("roaming"));
                if(master<0||master>1||cached<0||cached>1||home<0||home>0xffffffffL||roaming<0||roaming>0xffffffffL)throw new IllegalArgumentException();
                result=new SmsModel(slot,true,master,cached,home,roaming);
            } catch(Exception e){throw new IllegalArgumentException("状态输出不完整或格式无效",e);}
        }
        if(result==null)throw new IllegalArgumentException("未取得所选卡槽的快照");
        return result;
    }
    public static String names(long mask) {
        StringBuilder s=new StringBuilder();
        for(int i=0;i<BITS.length;i++)if((mask&BITS[i])!=0){if(s.length()>0)s.append("、");s.append(NAMES[i]);}
        if(s.length()==0)s.append("无");
        long unknown=mask&~(long)KNOWN;
        if(unknown!=0)s.append("；其他位 0x").append(Long.toHexString(unknown));
        return s.toString();
    }
    public String display() {
        if(!present)return "当前卡槽的基带对象为空";
        return "启用 IMS 短信："+(master==1?"开启":"关闭")+"\nSMSHandler："+(cached==1?"开启":"关闭")
            +"\n\n非漫游："+names(home)+String.format("\n掩码 0x%08X",home)
            +"\n\n漫游："+names(roaming)+String.format("\n掩码 0x%08X",roaming);
    }
}
