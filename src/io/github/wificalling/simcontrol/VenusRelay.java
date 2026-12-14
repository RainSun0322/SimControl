package io.github.wificalling.simcontrol;

import android.content.Context;
import android.net.LinkProperties;
import android.os.Bundle;
import java.net.InetAddress;
import java.util.Arrays;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

final class VenusRelay {
    private static Bundle policy(){
        Context c=(Context)XposedHelpers.callStaticMethod(XposedHelpers.findClass(
                "android.app.ActivityThread",null),"currentApplication");
        if(c==null)return Bundle.EMPTY;
        try{return Contract.call(c,"venusRelay",null);}
        catch(IllegalArgumentException startup){return Bundle.EMPTY;}
    }
    static void install(ClassLoader loader){
        try {
            String name="com.qualcomm.qti.cne.relay.WlanStaInfoRelay";
            Class<?> relay=XposedHelpers.findClass(name,loader);
            XC_MethodHook dns=new XC_MethodHook(){
                @Override protected void beforeHookedMethod(MethodHookParam p){
                    try{
                        LinkProperties lp=(LinkProperties)p.args[0];
                        if(lp==null||!"wlan0".equals(lp.getInterfaceName())||!lp.getDnsServers().isEmpty()
                                ||lp.isPrivateDnsActive()||lp.getPrivateDnsServerName()!=null)return;
                        if(!policy().getBoolean("dns"))return;
                        LinkProperties copy=LinkProperties.class.getConstructor(LinkProperties.class).newInstance(lp);
                        copy.setDnsServers(Arrays.asList(InetAddress.getByName("1.1.1.1"),
                                InetAddress.getByName("223.5.5.5")));
                        p.args[0]=copy;
                        XposedBridge.log("[SimControl] CNE supplied DNS for "+p.method.getName());
                    }catch(Throwable e){XposedBridge.log("[SimControl] CNE DNS: "+e);}
                }
            };
            for(String fn:new String[]{"cacheIPAvailable","cacheLinkProperties"})
                XposedHelpers.findAndHookMethod(relay,fn,LinkProperties.class,dns);
            XposedBridge.log("[SimControl] Venus CNE relay ready");
            XposedHelpers.findAndHookMethod(name+"$CountryCodeRetriever",loader,"retrieveCountryCode",
                new XC_MethodHook(){
                    @Override protected void afterHookedMethod(MethodHookParam p){
                        try{
                            String iso=policy().getString("iso","");
                            if(!iso.isEmpty())p.setResult(iso);
                        }catch(Throwable e){XposedBridge.log("[SimControl] CNE country: "+e);}
                    }
                });
        }catch(Throwable e){XposedBridge.log("[SimControl] CNE relay: "+e);}
    }
}
