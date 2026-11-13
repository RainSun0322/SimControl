package io.github.wificalling.simcontrol;

public final class SmsModelTest {
    static final String PREFIX="FIRMWARE_PROFILE_VERIFIED\n";
    static final String END="\nDCI_RELEASE status=1001\nLSM_DEINIT status=1\n";
    static void rejects(Runnable f){try{f.run();throw new AssertionError("accepted invalid data");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        assert SmsModel.DEFAULT==5;
        assert SmsModel.command(1,5,5).equals("services 1 5 5");
        assert SmsModel.command(2,0x87ff,0).equals("services 2 34815 0");
        assert SmsModel.masterCommand(1,true).equals("set 1 --master 1 --sync");
        assert SmsModel.masterCommand(2,false).equals("set 2 --master 0 --sync");
        rejects(()->SmsModel.masterCommand(0,true));rejects(()->SmsModel.masterCommand(3,false));
        rejects(()->SmsModel.command(3,5,5));rejects(()->SmsModel.command(1,2048,5));rejects(()->SmsModel.command(1,-1,5));
        String before="SMS_STATE slot=1 master=0 cached=0 home=0x80000001 roaming=0x00000001\n";
        String after="SMS_STATE slot=1 master=1 cached=1 home=0x80000005 roaming=0x00000005\n";
        SmsModel r=SmsModel.parse(PREFIX+before+after+"RESULT success=1 confirmed_writes=3 sync_requested=1"+END,1,true);
        assert r.present&&r.master==1&&r.cached==1&&r.home==0x80000005L&&r.roaming==5;
        assert SmsModel.names(5).equals("语音、SMS 短信");
        assert SmsModel.names(0x80000005L).contains("其他位 0x80000000");
        assert !SmsModel.parse(PREFIX+"SMS_SLOT slot=2 objects=absent"+END,2,false).present;
        rejects(()->SmsModel.parse(PREFIX+before+"RESULT success=0"+END,1,true));
        rejects(()->SmsModel.parse(PREFIX+before,1,false));
        rejects(()->SmsModel.parse(before+END,1,false));
        rejects(()->SmsModel.parse(PREFIX+before+END,2,false));
        rejects(()->SmsModel.parse(PREFIX+before.replace("cached=0","cached=2")+END,1,false));
        rejects(()->SmsModel.parse(PREFIX+before.replace("0x80000001","0x180000001")+END,1,false));
        System.out.println("PASS: defaults, exact commands, mask validation, unsigned 32-bit masks, final snapshot selection, partial failure, cleanup and slot checks");
    }
}
