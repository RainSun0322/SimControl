package io.github.wificalling.simcontrol;

public final class VenusPolicyTest {
    public static void main(String[] args) {
        for(int radio=0;radio<=3;radio++)for(int wfc=0;wfc<=3;wfc++){
            Policy.Plan p=new Policy.Plan(Policy.exclusiveRadio(radio,wfc),wfc);
            assert (p.radioMask & p.wfcMask)==0;
            assert (p.radioMask | wfc)==(radio | wfc);
            if(wfc!=0)assert p.wifi==1;
            if(p.radioMask!=0)assert !p.airplane;
        }
        assert Policy.exclusiveRadio(3,1)==2;
        assert Policy.exclusiveRadio(3,2)==1;
        assert Policy.wifiOnlyAirplane(1,2,1);
        assert Policy.wifiOnlyAirplane(2,1,2);
        assert Policy.wifiOnlyAirplane(3,3,3);
        assert !Policy.wifiOnlyAirplane(3,2,1);
        assert !Policy.wifiOnlyAirplane(3,1,2);
        assert !Policy.wifiOnlyAirplane(0,0,3);
        System.out.println("PASS: 16 radio/WFC combinations and other-slot preservation");
    }
}
