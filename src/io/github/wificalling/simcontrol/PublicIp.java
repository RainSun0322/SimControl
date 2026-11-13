package io.github.wificalling.simcontrol;
import android.content.Context;
import android.net.*;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.*;

final class PublicIp {
    static final String V4="https://api.ipify.org?format=json",V6="https://api6.ipify.org?format=json";
    static final class Result {final String ip;final long network,time;Result(String p,long n){ip=p;network=n;time=android.os.SystemClock.elapsedRealtime();}}
    static byte[] parse(String raw){return IpAddress.parse(raw);}
    static boolean same(String a,String b){return IpAddress.same(a,b);}
    static String endpoint(String target,String v4,String v6){return parse(target).length==4?v4:v6;}
    static void validService(String endpoint)throws Exception {URL u=new URL(endpoint);if(!u.getProtocol().equals("https")||u.getHost().isEmpty()||u.getUserInfo()!=null||u.getRef()!=null)throw new IllegalArgumentException("查询服务需为 HTTPS 地址");}
    static Network wifi(Context context)throws Exception {
        ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);
        for(Network n:cm.getAllNetworks()){NetworkCapabilities c=cm.getNetworkCapabilities(n);if(c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_VPN))throw new IllegalStateException("请先确认 VPN 查询路径；当前不自动恢复");}
        for(Network n:cm.getAllNetworks()){NetworkCapabilities c=cm.getNetworkCapabilities(n);if(c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return n;}
        throw new IllegalStateException("等待连接 Wi-Fi");
    }
    static Result query(Context context,String target,String v4,String v6)throws Exception {
        final Network network=wifi(context);final String endpoint=endpoint(target,v4,v6);validService(endpoint);
        ExecutorService single=Executors.newSingleThreadExecutor();final HttpsURLConnection[] connection={null};
        Future<String> task=single.submit(()->{
            HttpsURLConnection c=(HttpsURLConnection)network.openConnection(new URL(endpoint),java.net.Proxy.NO_PROXY);connection[0]=c;
            c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");
            try{if(c.getResponseCode()!=200)throw new IOException("公网 IP 查询返回 "+c.getResponseCode());
                ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[512];int n;while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>4096)throw new IOException("查询响应过长");}}
                String ip=new JSONObject(out.toString("UTF-8")).getString("ip");if(parse(ip).length!=parse(target).length)throw new IOException("查询返回不同地址族");return ip;
            }finally{c.disconnect();}
        });
        try{String ip=task.get(10,TimeUnit.SECONDS);if(!wifi(context).equals(network))throw new IOException("Wi-Fi 已切换，请重新查询");return new Result(ip,network.getNetworkHandle());}
        catch(ExecutionException e){Throwable x=e.getCause();throw x instanceof Exception?(Exception)x:new IOException(x);}
        catch(TimeoutException e){throw new IOException("公网 IP 查询超时");}
        finally{task.cancel(true);if(connection[0]!=null)connection[0].disconnect();single.shutdownNow();}
    }
}
