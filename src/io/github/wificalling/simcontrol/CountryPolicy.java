package io.github.wificalling.simcontrol;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Country selection deliberately never uses the serving network or Wi-Fi country. */
public final class CountryPolicy {
    private static final Set<String> ISO = new HashSet<>(Arrays.asList(Locale.getISOCountries()));
    private CountryPolicy() {}

    public static final int NET_MODE_AUTO = 0;
    public static final int NET_MODE_ALWAYS = 1;
    public static final int NET_MODE_OFF = 2;

    public static String normalizeLower(String value) {
        String code = normalize(value);
        return code.isEmpty() ? "" : code.toLowerCase(Locale.ROOT);
    }

    public static String targetNetworkIso(String netOverride, String vfcCountry,
                                          String liveSimCountry, String cachedSimCountry) {
        for (String candidate : new String[]{netOverride, vfcCountry, liveSimCountry, cachedSimCountry}) {
            String code = normalize(candidate);
            if (!code.isEmpty()) return code;
        }
        return "";
    }

    /**
     * Scheme-A network country arbitration: stops radio-disabled or early-boot offline
     * slots from falling back to another slot's emergency/serving country.
     */
    public static String resolveNetworkCountry(boolean fixEnabled, int slotMode, boolean moduleEnabled,
                                               boolean slotRadioOff, String netOverride, String vfcCountry,
                                               String liveSimCountry, String cachedSimCountry) {
        if (!fixEnabled || slotMode == NET_MODE_OFF) return "";
        if (slotMode == NET_MODE_AUTO && (!moduleEnabled || !slotRadioOff)) return "";
        if (slotMode != NET_MODE_AUTO && slotMode != NET_MODE_ALWAYS) return "";
        String target = targetNetworkIso(netOverride, vfcCountry, liveSimCountry, cachedSimCountry);
        return target.isEmpty() ? "" : target.toLowerCase(Locale.ROOT);
    }

    public static String normalize(String value) {
        String code = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        return ISO.contains(code) ? code : "";
    }

    public static boolean sameHome(String expected, String live) {
        String iso = normalize(expected);
        return !iso.isEmpty() && iso.equals(normalize(live));
    }

    public static String epdg(String plmn) {
        if (plmn == null || !plmn.matches("[0-9]{5,6}")) return "";
        String mnc = (plmn.length() == 5 ? "0" : "") + plmn.substring(3);
        return "epdg.epc.mnc" + mnc + ".mcc" + plmn.substring(0, 3) + ".pub.3gppnetwork.org";
    }

    public static String select(String override, String subscriptionCountry, String simCountry) {
        if (override != null && !override.trim().isEmpty()) return normalize(override);
        String code = normalize(subscriptionCountry);
        return code.isEmpty() ? normalize(simCountry) : code;
    }

    public static boolean shouldSubmit(boolean automatic, boolean manual, boolean pending,
                                       boolean attempted, boolean completed, String country) {
        return !country.isEmpty() && !pending && (manual || (automatic && !attempted && !completed));
    }

    /** A completion from an old SIM, sender or configuration must not complete a new request. */
    public static final class Flight {
        private long generation;
        private String identity = "";
        private String completed = "";
        private boolean pending;

        public void bind(String next) {
            if (!identity.equals(next)) { identity = next; invalidate(); }
        }
        public void invalidate() { generation++; pending = false; completed = ""; }
        public long begin() { pending = true; return ++generation; }
        public boolean finish(long ticket, String country, boolean success) {
            if (!pending || ticket != generation) return false;
            pending = false;
            if (success) completed = country;
            return true;
        }
        public boolean pending() { return pending; }
        public boolean completed(String country) { return completed.equals(country); }
    }
}
