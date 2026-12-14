package io.github.wificalling.simcontrol;
import android.content.Context;
import java.io.*;
/** Local bounded execution trace; no subscriber identifiers or network addresses. */
final class ActivationTrace {
 static synchronized void write(Context context,int slot,String event){try{
  if(Contract.VENUS)context=context.createDeviceProtectedStorageContext();
  File f=new File(context.getFilesDir(),"activation.log");boolean append=f.length()<65536;
  try(FileOutputStream out=new FileOutputStream(f,append)){out.write((System.currentTimeMillis()+" slot="+(slot+1)+" "+event.replace('\n',' ')+"\n").getBytes("UTF-8"));}
 }catch(IOException ignored){}}
}
