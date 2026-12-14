package io.github.wificalling.simcontrol;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
public final class Contract {
    public static final boolean VENUS="venus".equals(android.os.Build.DEVICE) && android.os.Build.VERSION.SDK_INT==34;
    public static final String PACKAGE="io.github.wificalling.simcontrol"+(VENUS?".venus":"");
    public static final Uri URI=Uri.parse("content://"+PACKAGE+".config");
    public static final Uri CHANGED=Uri.withAppendedPath(URI,"state");
    public static final String IMS="org.codeaurora.ims";
    public static final String ROM="Xiaomi/raphael_eea/raphael:11/RKQ1.200826.002/V12.5.1.0.RFKEUXM:user/release-keys";
    private Contract(){}
    public static Bundle call(Context c,String method,Bundle b){
        Bundle r=c.getContentResolver().call(URI,method,null,b);
        if(r==null)throw new IllegalStateException("配置服务尚未就绪");return r;
    }
    public static String k(int slot,String key){return "s"+slot+"."+key;}
    public static int mask(Bundle b,String key){int m=0;for(int s=0;s<2;s++)if(b.getBoolean(k(s,key),false))m|=1<<s;return m;}
    public static int dataMask(Bundle b){int m=0;for(int s=0;s<2;s++)if(b.getBoolean(k(s,"data"),false))m|=1<<s;return m;}
    public static boolean blocked(Bundle b,int s){return WifiReconnectPolicy.blocks(b.getInt(k(s,"protection"),2),b.getInt(k(s,"sources"),1<<(1-s)),dataMask(b),b.getBoolean("wifi",false),reconnecting(b));}
    public static boolean reconnecting(Bundle b){return WifiReconnectPolicy.valid(android.os.SystemClock.elapsedRealtime(),b.getLong("wifiReconnectStart",0),b.getLong("wifiReconnectUntil",0),b.getLong("wifiReconnectEpoch",-1),b.getLong("epoch"),b.getInt("wifiReconnectPid",-1),b.getInt("phonePid",-1),b.getBoolean("enabled"),b.getBoolean("override"));}
    public static boolean bound(Bundle b,int s){String id=b.getString(k(s,"identity"),"");return !id.isEmpty()&&id.equals(b.getString(k(s,"confirmedIdentity"),""));}
}
