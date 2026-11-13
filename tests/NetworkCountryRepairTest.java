package io.github.wificalling.simcontrol;

import java.util.Set;

public final class NetworkCountryRepairTest {
    private static int checks;

    private static void yes(boolean cond, String msg) {
        checks++;
        if (!cond) throw new AssertionError("Check " + checks + " failed: " + msg);
    }

    public static void main(String[] args) {
        // 1. Network country arbitration (Scheme A)
        yes(CountryPolicy.resolveNetworkCountry(true, CountryPolicy.NET_MODE_AUTO, true, true, "", "GB", "gb", "GB").equals("gb"),
                "Slot with radio off resolves lowercase gb");
        yes(CountryPolicy.resolveNetworkCountry(true, CountryPolicy.NET_MODE_AUTO, true, true, "", "", "", "gb").equals("gb"),
                "Early boot cached SIM fallback before live SIM loads");
        yes(CountryPolicy.resolveNetworkCountry(true, CountryPolicy.NET_MODE_AUTO, true, false, "", "FR", "fr", "FR").isEmpty(),
                "Active cellular slot must not override real serving country");
        yes(CountryPolicy.resolveNetworkCountry(false, CountryPolicy.NET_MODE_AUTO, true, true, "JP", "GB", "gb", "GB").isEmpty(),
                "Disabled Scheme A never overrides");
        yes(CountryPolicy.resolveNetworkCountry(true, CountryPolicy.NET_MODE_OFF, true, true, "JP", "GB", "gb", "GB").isEmpty(),
                "Per-slot OFF never overrides");
        yes(CountryPolicy.resolveNetworkCountry(true, CountryPolicy.NET_MODE_ALWAYS, false, false, "jp", "GB", "fr", "").equals("jp"),
                "ALWAYS mode overrides regardless of radio state using explicit custom ISO first");
        yes(CountryPolicy.targetNetworkIso("us", "gb", "fr", "cn").equals("US"),
                "Target priority prefers explicit override over vfc/live/cached");
        yes(CountryPolicy.targetNetworkIso("invalid", "gb", "fr", "cn").equals("GB"),
                "Invalid explicit code falls through to valid vfc country");

        // 2. ICCID matching with trailing F normalization
        yes(CallRepairPolicy.iccidMatches("8944110068625086322F", "8944110068625086322"),
                "Telecom ICCID with trailing F matches SubscriptionInfo ICCID");
        yes(!CallRepairPolicy.iccidMatches("8981090230020267164F", "8944110068625086322"),
                "Different SIM ICCIDs do not match");
        yes(!CallRepairPolicy.iccidMatches("", ""), "Empty ICCIDs do not match");

        // 3. Call log record evaluation matching real device observations
        CallRepairPolicy.Plan cnCorrupted = CallRepairPolicy.evaluate(
                "07536143942", "CN", "0753 614 3942", "+867536143942", "07536143942",
                true, true, false, "GB", "07536 143942", "+447536143942", "英国", "+44");
        yes(cnCorrupted.shouldUpdate, "Misclassified CN UK mobile must be repaired");
        yes("GB".equals(cnCorrupted.newIso) && "+447536143942".equals(cnCorrupted.newNormalized)
                && "07536 143942".equals(cnCorrupted.newFormatted) && "英国".equals(cnCorrupted.newGeo),
                "Repaired fields match healthy UK formatting");

        CallRepairPolicy.Plan frNational = CallRepairPolicy.evaluate(
                "07536145139", "FR", "07536145139", "07536145139", "07536145139",
                true, true, false, "GB", "07536 145139", "+447536145139", "英国", "+44");
        yes(frNational.shouldUpdate && "GB".equals(frNational.newIso) && "+447536145139".equals(frNational.newNormalized),
                "Early FR row repairs to GB +44");

        CallRepairPolicy.Plan frIntl = CallRepairPolicy.evaluate(
                "+447529709816", "FR", "+44 7529 709816", "+447529709816", "7529709816",
                true, true, false, "GB", "+44 7529 709816", "+447529709816", "英国", "+44");
        yes(frIntl.shouldUpdate && "GB".equals(frIntl.newIso) && "+447529709816".equals(frIntl.newNormalized),
                "+44 call tagged FR still fixes countryiso to GB");

        CallRepairPolicy.Plan healthyGb = CallRepairPolicy.evaluate(
                "07761954864", "GB", "07761 954864", "+447761954864", "07761954864",
                true, true, false, "GB", "07761 954864", "+447761954864", "英国", "+44");
        yes(!healthyGb.shouldUpdate, "Already healthy GB record must be skipped");

        CallRepairPolicy.Plan invalidShort = CallRepairPolicy.evaluate(
                "0784821312", "CN", "0784821312", "0784821312", "0784821312",
                true, true, false, "GB", "0784821312", null, "", "+44");
        yes(invalidShort.shouldUpdate && "GB".equals(invalidShort.newIso)
                && "0784821312".equals(invalidShort.newNormalized) && "".equals(invalidShort.newGeo),
                "Unparseable national number fixes countryiso while keeping raw number safely");

        CallRepairPolicy.Plan crossDisabled = CallRepairPolicy.evaluate(
                "07761954864", "CN", "0776 195 4864", "+867761954864", "07761954864",
                false, true, false, "GB", "07761 954864", "+447761954864", "英国", "+44");
        yes(!crossDisabled.shouldUpdate, "Other-SIM call skipped when cross-SIM flag is off");

        CallRepairPolicy.Plan crossEnabled = CallRepairPolicy.evaluate(
                "07761954864", "CN", "0776 195 4864", "+867761954864", "07761954864",
                false, true, true, "GB", "07761 954864", "+447761954864", "英国", "+44");
        yes(crossEnabled.shouldUpdate && crossEnabled.crossSimMatch && "+447761954864".equals(crossEnabled.newNormalized),
                "Known target-SIM number on other SIM repaired when cross-SIM flag is enabled");

        CallRepairPolicy.Plan unknownOtherSim = CallRepairPolicy.evaluate(
                "075512345678", "CN", "0755 1234 5678", "+8675512345678", "075512345678",
                false, false, true, "GB", "", "", "", "+44");
        yes(!unknownOtherSim.shouldUpdate, "Unknown Chinese landline on other SIM must never be mis-repaired");

        Set<String> keys = CallRepairPolicy.staleLookupKeys("07536143942", "+867536143942", "+447536143942");
        yes(keys.contains("+867536143942") && keys.contains("07536143942") && keys.contains("+447536143942"),
                "Stale Dialer lookup keys cover corrupted, raw and canonical forms");

        System.out.println("PASS: " + checks + " network country & call repair checks");
    }
}
