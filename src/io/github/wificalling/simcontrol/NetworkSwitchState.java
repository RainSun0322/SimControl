package io.github.wificalling.simcontrol;
/** Used under dataLock. New user data requests invalidate queued Wi-Fi work. */
final class NetworkSwitchState {
 private long generation,network;
 long wifi(long handle){if(handle==0){network=0;return 0;}if(handle==network)return 0;network=handle;return ++generation;}
 void data(){generation++;network=0;}
 boolean current(long ticket){return ticket>0&&ticket==generation;}
}
