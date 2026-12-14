package io.github.wificalling.simcontrol;
import android.content.Context;
import java.io.*;
import java.util.*;

/** All diagnostics share one queue and a kernel lock. No untrusted shell fragments. */
final class NativeTools {
    static final Object LOCK=new Object();
    static final class Output{final int code;final String text;Output(int c,String t){code=c;text=t;}}
    static String quote(String s){return "'"+s.replace("'","'\\''")+"'";}
    static Output shell(String script)throws Exception{
        Process p=new ProcessBuilder("su","-c",script).redirectErrorStream(true).start();ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=p.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){int keep=Math.min(n,Math.max(0,1024*1024-out.size()));out.write(b,0,keep);}}
        return new Output(p.waitFor(),out.toString("UTF-8"));
    }
    static String root(String script)throws Exception{Output r=shell(script);if(r.code!=0)throw new IOException("Root 操作未完成："+r.text);return r.text;}
    static Output run(Context context,String helper,String[] args)throws Exception{
        if(!Arrays.asList("ram0","ram1","efs","sms-flags").contains(helper))throw new IllegalArgumentException();
        synchronized(LOCK){File dir=new File(context.getCacheDir(),"native");dir.mkdirs();File binary=new File(dir,helper),profile=new File(dir,"firmware.sha256");
            try{
                copy(context,"native/"+helper,binary);copy(context,"country-reader/firmware.sha256",profile);
                StringBuilder command=new StringBuilder("\"$d/tool\"");for(String a:args){if(!a.matches("[a-zA-Z0-9_-]+"))throw new IllegalArgumentException();command.append(' ').append(quote(a));}
                String script="umask 077\ncd /vendor/firmware_mnt/image || exit 20\nsha256sum -c "+quote(profile.getAbsolutePath())+" || { echo FIRMWARE_UNSUPPORTED; exit 21; }\n"
                    +"d=$(mktemp -d /dev/simcontrol.XXXXXX) || exit 22\ntrap 'rm -f \"$d/tool\"; rmdir \"$d\" && echo TEMP_CLEANED' EXIT\ntrap 'exit 23' HUP INT TERM\n"
                    +"cp "+quote(binary.getAbsolutePath())+" \"$d/tool\" || exit 24\nchmod 700 \"$d/tool\" || exit 25\n"
                    +"SMS_DIAG_VERBOSE=0 "+command+"\nrc=$?\nexit \"$rc\"\n";
                Output r=shell(script);context.openFileOutput("native-last.log",0).close();try(OutputStream o=context.openFileOutput("native-last.log",0)){o.write(r.text.getBytes("UTF-8"));}
                if(!r.text.contains("TEMP_CLEANED"))throw new IOException("诊断执行未完成，请检查 Root 授权");
                if(r.code!=0&&!(helper.startsWith("ram")&&r.code==16&&r.text.contains("SINGO_INSTANCE_NULL")&&r.text.contains("OEM_READ_SUMMARY complete=0 aborted=0 stopped=0")&&r.text.contains("DCI_RELEASE status=1001")&&r.text.contains("LSM_DEINIT status=1")))throw new IOException(r.text.contains("FIRMWARE_")?"当前固件不匹配":"诊断操作未完成（"+r.code+"），请重新查询");return r;
            }finally{binary.delete();profile.delete();dir.delete();}
        }
    }
    static void copy(Context c,String name,File f)throws Exception{try(InputStream in=c.getAssets().open(name);OutputStream out=new FileOutputStream(f)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}
    static final class Country{
        final String dynamic,stored,display;final boolean present;
        Country(String d,String s,String text,boolean p){dynamic=d;stored=s;display=text;present=p;}
        String valid(){String d=CountryPolicy.normalize(dynamic),s=CountryPolicy.normalize(stored);return !d.isEmpty()&&d.equals(s)?d:"";}
    }
    static Country country(Context c,int slot)throws Exception{
        String raw=run(c,"ram"+slot,new String[]{"--read","--request-timeout","5"}).text;
        String display=CountrySnapshot.memory(raw);
        if(raw.contains("SINGO_INSTANCE_NULL"))return new Country("","",display,false);
        String d=raw.contains("DYNAMIC_COUNTRY_NULL")?"动态对象尚未建立":CountrySnapshot.field(raw,"dynamic_country_string",8);
        return new Country(d,CountrySnapshot.field(raw,"stored_country_string",16),display,true);
    }
    static String servingNetwork(int slot)throws Exception{
        if(slot<0||slot>1)throw new IllegalArgumentException("slot");
        synchronized(LOCK){
            Output r=shell("/data/adb/modules/vowifix/system/bin/vowifix-efs --timeout 5 cell-status slot"+slot+"\n");
            if(r.code!=0)return "基带查询失败";
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("CELL_NAS sub="+slot+" .*?bind=(\\S+).*?reg_state=(\\d+)\\(([^)]+)\\)").matcher(r.text);
            if(!m.find())return "等待基带回报";
            if(!m.group(1).startsWith("OK"))return "卡槽绑定待确认 · "+m.group(3);
            return "0".equals(m.group(2))?"已脱网":m.group(3);
        }
    }
    static String venusCountry(Context c,String op)throws Exception{
        boolean sync=!CountryPolicy.normalize(op).isEmpty()&&op.matches("[A-Z]{2}");
        if(!Contract.VENUS||!sync&&!Arrays.asList("read","restore").contains(op))throw new IllegalArgumentException();
        String args=sync?"sync "+op:op;
        synchronized(LOCK){
            File f=File.createTempFile("venus-country", ".bin",c.createDeviceProtectedStorageContext().getCacheDir());
            try{
                copy(c,"native/venus-country",f);
                Output r=shell("set -e\numask 077\nd=$(mktemp -d /dev/simcontrol.XXXXXX)\n"+
                    "trap 'rm -f \"$d/tool\"; rmdir \"$d\"' EXIT\n"+
                    "cp "+quote(f.getAbsolutePath())+" \"$d/tool\"\nchmod 700 \"$d/tool\"\n\"$d/tool\" "+args+"\n");
                String result=r.text.trim();
                if(r.code!=0||!result.matches("country=([A-Z]{2}|--) changed=(0|1 verified=1024)"))
                    throw new IOException("卡 1 地区校验失败，代码 "+r.code);
                ActivationTrace.write(c,0,op+" "+result);
                return result.substring(8,10);
            }finally{f.delete();}
        }
    }
    static String efs(Context c,int slot)throws Exception{
        if(!Contract.VENUS)return CountrySnapshot.efs(run(c,"efs",new String[]{"--read","--request-timeout","5"}).text,slot);
        if(slot==0)try{return venusCountry(c,"read");}catch(IOException otherFirmware){/* 通用读取见下方 */}
        if(slot<0||slot>1)throw new IllegalArgumentException("slot");
        String path="/nv/item_files/ims/ims_sip_config"+(slot==1?"_Subscription01":"");
        synchronized(LOCK){
            Output r=shell("set -e\numask 077\n"+
                "tool=/data/adb/modules/vowifix/system/bin/vowifix-efs\n"+
                "test -x \"$tool\" || exit 20\n"+
                "d=$(mktemp -d /dev/simcontrol.XXXXXX)\n"+
                "trap 'rm -f \"$d/sip\"; rmdir \"$d\"' EXIT\n"+
                "\"$tool\" --backend=diag-router --timeout 5 read "+path+" \"$d/sip\" >/dev/null\n"+
                "test \"$(stat -c %s \"$d/sip\")\" = 1024 || exit 21\n"+
                "od -An -tx1 -j62 -N10 \"$d/sip\"\n");
            if(r.code!=0)throw new IOException(r.code==20?"请检查 VoWiFiX 读取服务":"EFS 查询失败："+r.code);
            String hex=r.text.replaceAll("\\s+","");
            if(hex.length()!=20)throw new IOException("EFS 国家字段长度异常");
            return CountrySnapshot.country(CountrySnapshot.hex(hex),0,10);
        }
    }
    static SmsModel sms(Context c,int slot)throws Exception{return SmsModel.parse(run(c,"sms-flags",new String[]{"read",Integer.toString(slot+1)}).text,slot+1,false);}
    static String smsKey(SmsModel s){return s.present?s.master+":"+s.cached+":"+s.home+":"+s.roaming:"absent";}
    interface Guard{void check()throws Exception;}
    static SmsModel applySms(Context c,int slot,int master,int home,int roaming,Guard guard)throws Exception{
        if((slot&~1)!=0||master<0||master>1||((home|roaming)&~SmsModel.KNOWN)!=0)throw new IllegalArgumentException();
        guard.check();SmsModel before=sms(c,slot);guard.check();if(!before.present)throw new IOException("当前卡槽无 IMS SMS 对象");
        if((before.home&SmsModel.KNOWN)!=home||(before.roaming&SmsModel.KNOWN)!=roaming){guard.check();SmsModel.parse(run(c,"sms-flags",new String[]{"services",Integer.toString(slot+1),Integer.toString(home),Integer.toString(roaming)}).text,slot+1,true);}
        // Use the original master command on the live IMS context, and always synchronize it.
        guard.check();SmsModel.parse(run(c,"sms-flags",new String[]{"set",Integer.toString(slot+1),"--master",Integer.toString(master),"--sync"}).text,slot+1,true);
        guard.check();SmsModel after=sms(c,slot);
        if(after.master!=master||after.cached!=master||(after.home&SmsModel.KNOWN)!=home||(after.roaming&SmsModel.KNOWN)!=roaming||(after.home&~(long)SmsModel.KNOWN)!=(before.home&~(long)SmsModel.KNOWN)||(after.roaming&~(long)SmsModel.KNOWN)!=(before.roaming&~(long)SmsModel.KNOWN))throw new IOException("IMS 能力读回不一致，请重新查询");return after;
    }
}
