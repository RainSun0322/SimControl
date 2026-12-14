package io.github.wificalling.simcontrol;

/** Pure planning and arbitration; no Android state is treated as a target. */
public final class Policy {
    public static final int OFF=0, STANDARD=1, STRICT=2;
    public static final int MANUAL=0, SSID=1, PUBLIC_IP=2;
    public static int exclusiveRadio(int radio,int wfc){return radio & ~wfc & 3;}
    public static boolean wifiOnlyAirplane(int active,int radio,int wfc){
        return (active&wfc)!=0 && (active&exclusiveRadio(radio,wfc))==0;
    }
    public static final class Plan {
        public final int radioMask,wfcMask;
        public final boolean airplane;
        public final int wifi; // -1 preserve, 0 off, 1 on
        public Plan(int radio,int wfc){
            if(((radio|wfc)&~3)!=0)throw new IllegalArgumentException("Invalid SIM mask");
            radioMask=radio;wfcMask=wfc;airplane=radio==0;wifi=wfc!=0?1:(radio==0?0:-1);
        }
    }
    public static boolean blocks(int level,int sources,int enabledData,boolean wifi){
        return level!=OFF&&((sources&enabledData)!=0||(level==STRICT&&!wifi));
    }
    public static boolean recover(int level,int mode,boolean paused,boolean intent,boolean override,
                                  boolean allowed,boolean bound,boolean blocked,boolean wifi,boolean match){
        return level!=OFF&&mode!=MANUAL&&paused&&intent&&!override&&allowed&&bound&&!blocked&&wifi&&match;
    }
    public static boolean sameKeep(String observed,String accepted){return observed!=null&&!observed.isEmpty()&&observed.equals(accepted);}
    public static String ssid(String raw){
        if(raw==null||raw.equals("<unknown ssid>"))return "";
        if(raw.length()>=2&&raw.charAt(0)=='"'&&raw.charAt(raw.length()-1)=='"')return raw.substring(1,raw.length()-1);
        return raw;
    }
}
