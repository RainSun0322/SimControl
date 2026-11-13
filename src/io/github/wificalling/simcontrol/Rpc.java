package io.github.wificalling.simcontrol;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
final class Rpc {
    static Bundle request(Context c,String route,String op,int slot,Bundle args,long epoch)throws Exception{
        Bundle b=args==null?new Bundle():new Bundle(args);b.putString("route",route);b.putString("op",op);b.putInt("slot",slot);b.putLong("epoch",epoch);
        long nonce=Contract.call(c,"command",b).getLong("nonce");Bundle query=new Bundle();query.putLong("nonce",nonce);
        long deadline=SystemClock.elapsedRealtime()+40000;
        while(SystemClock.elapsedRealtime()<deadline){
            Bundle state=Contract.call(c,"snapshot",null);if(state.getLong("epoch")!=epoch)throw new IllegalStateException("操作条件已改变，请重新确认");
            Bundle reply=Contract.call(c,"result",query);if(reply.containsKey("ok")){if(!reply.getBoolean("ok"))throw new IllegalStateException(reply.getString("error","操作失败"));return reply;}Thread.sleep(150);
        }throw new IllegalStateException("服务响应超时，请查询状态");
    }
}
