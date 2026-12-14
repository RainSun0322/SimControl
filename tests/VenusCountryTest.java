package io.github.wificalling.simcontrol;

public final class VenusCountryTest {
    public static void main(String[] args) {
        for (String country : java.util.Locale.getISOCountries()) {
            String selected = CountryPolicy.select("", country.toLowerCase(java.util.Locale.ROOT), "GB");
            assert selected.equals(country);
            assert CountryPolicy.sameHome(country, selected);
            assert !CountryPolicy.sameHome(country, "");
        }
        assert CountryPolicy.select("", "", "jp").equals("JP");
        assert CountryPolicy.select("", null, null).isEmpty();
        assert !CountryPolicy.sameHome("gb","fr");
        assert !CountryPolicy.sameHome("","");
        assert CountryPolicy.epdg("23415").equals("epdg.epc.mnc015.mcc234.pub.3gppnetwork.org");
        assert CountryPolicy.epdg("310260").equals("epdg.epc.mnc260.mcc310.pub.3gppnetwork.org");
        assert CountryPolicy.epdg("44010").contains("mnc010.mcc440");
        for (String bad : new String[]{null,"","123","23415,310260","2341a","1234567"})
            assert CountryPolicy.epdg(bad).isEmpty();
        System.out.println("PASS SIM home country, SIM change and carrier DNS");
    }
}
