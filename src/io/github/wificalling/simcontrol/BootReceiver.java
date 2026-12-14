package io.github.wificalling.simcontrol;
import android.content.*;
import android.os.Build;
public final class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
  String action=i==null?null:i.getAction();
  if(!Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)&&!Intent.ACTION_BOOT_COMPLETED.equals(action)
      &&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))return;
  Intent service=new Intent(c,CoordinatorService.class);
  try{if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O)c.startForegroundService(service);else c.startService(service);}
  catch(RuntimeException failure){android.util.Log.w("SimControl","Boot foreground service start failed",failure);}
 }
}
