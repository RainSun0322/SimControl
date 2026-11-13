package io.github.wificalling.simcontrol;
import android.content.*;
public final class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){c.startForegroundService(new Intent(c,CoordinatorService.class));}
}
