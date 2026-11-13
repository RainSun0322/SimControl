package io.github.wificalling.simcontrol;
import android.content.Context;
import android.os.Bundle;
final class Migration {
 static boolean run(Context c)throws Exception{
  Bundle before=Contract.call(c,"snapshot",null);if(before.getBoolean("migrated"))return false;
  NativeTools.Output result=NativeTools.shell("settings get global sim2_wifi_only_active\nsettings get global sim2_wifi_only_protection\n");if(result.code!=0)throw new IllegalStateException("请允许 Root 后导入配置");
  String[] values=result.text.trim().split("\\s+");Bundle b=new Bundle();
  boolean old=values.length>=2&&values[0].equals("1");int protection=values.length>=2&&values[1].equals("1")?1:2;
  b.putBoolean("enabled",old);b.putBoolean("s0.cell",true);b.putBoolean("s1.cell",!old);b.putBoolean("s0.wfc",false);b.putBoolean("s1.wfc",old);b.putInt("s0.protection",0);b.putInt("s1.protection",protection);b.putInt("s1.sources",1);
  if(old)NativeTools.root("settings put global simcontrol_radio_mask 1\nsettings put global simcontrol_enabled 1\n");Contract.call(c,"migrate",b);return true;
 }
}
