package io.github.wificalling.simcontrol;
import java.net.*;
import java.util.Arrays;
final class IpAddress {
    static byte[] parse(String raw){
        String v=raw==null?"":raw.trim();
        try{
            byte[] bytes;
            if(v.contains(":")){
                if(!v.matches("[0-9a-fA-F:.]+"))throw new IllegalArgumentException();
                bytes=InetAddress.getByName(v).getAddress();if(bytes.length!=16)throw new IllegalArgumentException();
                if((bytes[0]&0xe0)!=0x20||(bytes[0]==0x20&&bytes[1]==1&&bytes[2]==0x0d&&(bytes[3]&255)==0xb8))throw new IllegalArgumentException();
            }else{
                String[] p=v.split("\\.",-1);if(p.length!=4)throw new IllegalArgumentException();bytes=new byte[4];
                for(int i=0;i<4;i++){if(!p[i].matches("0|[1-9][0-9]{0,2}"))throw new IllegalArgumentException();int n=Integer.parseInt(p[i]);if(n>255)throw new IllegalArgumentException();bytes[i]=(byte)n;}
                int a=bytes[0]&255,b=bytes[1]&255,c=bytes[2]&255;
                if(a==0||a==10||a==127||a>=224||(a==100&&b>=64&&b<=127)||(a==169&&b==254)||(a==172&&b>=16&&b<=31)||(a==192&&b==168)||(a==192&&b==0)||(a==198&&(b==18||b==19))||(a==198&&b==51&&c==100)||(a==203&&b==0&&c==113))throw new IllegalArgumentException();
            }return bytes;
        }catch(Exception e){throw new IllegalArgumentException("请输入有效公网 IP");}
    }
    static boolean same(String a,String b){try{return Arrays.equals(parse(a),parse(b));}catch(Exception e){return false;}}
}
