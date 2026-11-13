package io.github.wificalling.simcontrol;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Pure decision rules for identifying and repairing misattributed call log records. */
public final class CallRepairPolicy {
    private CallRepairPolicy() {}

    public static final class Plan {
        public final boolean shouldUpdate;
        public final boolean crossSimMatch;
        public final String newIso;
        public final String newFormatted;
        public final String newNormalized;
        public final String newMatched;
        public final String newGeo;
        public final String reason;

        Plan(boolean shouldUpdate, boolean crossSimMatch, String newIso, String newFormatted,
             String newNormalized, String newMatched, String newGeo, String reason) {
            this.shouldUpdate = shouldUpdate;
            this.crossSimMatch = crossSimMatch;
            this.newIso = newIso;
            this.newFormatted = newFormatted;
            this.newNormalized = newNormalized;
            this.newMatched = newMatched;
            this.newGeo = newGeo;
            this.reason = reason;
        }

        static Plan skip() {
            return new Plan(false, false, "", "", "", "", "", "");
        }
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }

    /** Telecom subscription_id on call rows often appends a trailing 'F' to the SIM ICCID. */
    public static String canonicalIccid(String iccid) {
        String s = nz(iccid).toLowerCase(Locale.ROOT);
        while (s.endsWith("f") && s.length() > 10) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    public static boolean iccidMatches(String a, String b) {
        String ca = canonicalIccid(a);
        String cb = canonicalIccid(b);
        return !ca.isEmpty() && ca.equals(cb);
    }

    /** Distinguishes national numbers from explicitly dialed +CC / 00CC international numbers. */
    public static boolean isNationalDial(String rawNumber) {
        String s = nz(rawNumber);
        return !s.isEmpty() && !s.startsWith("+") && !s.startsWith("00");
    }

    public static Set<String> staleLookupKeys(String rawNumber, String oldNormalized, String newNormalized) {
        Set<String> keys = new LinkedHashSet<>();
        String raw = nz(rawNumber);
        String oldN = nz(oldNormalized);
        String newN = nz(newNormalized);
        if (!oldN.isEmpty() && !oldN.equals(newN)) keys.add(oldN);
        if (!raw.isEmpty() && !raw.equals(newN)) keys.add(raw);
        if (!newN.isEmpty()) keys.add(newN);
        return keys;
    }

    public static Plan evaluate(String rawNumber, String currentIso, String currentFormatted,
                                String currentNormalized, String currentMatched,
                                boolean belongsToTargetSim, boolean numberKnownOnTargetSim,
                                boolean includeCrossSim, String targetIso,
                                String computedFormatted, String computedE164,
                                String computedGeo, String targetDialPrefix) {
        String iso = CountryPolicy.normalize(targetIso);
        String raw = nz(rawNumber);
        if (iso.isEmpty() || raw.isEmpty()) return Plan.skip();

        boolean cross = !belongsToTargetSim && includeCrossSim && numberKnownOnTargetSim;
        if (!belongsToTargetSim && !cross) return Plan.skip();

        String oldIso = nz(currentIso).toUpperCase(Locale.ROOT);
        String oldFmt = nz(currentFormatted);
        String oldNorm = nz(currentNormalized);
        String oldMatched = nz(currentMatched);
        String e164 = nz(computedE164);
        String fmt = nz(computedFormatted);
        String geo = nz(computedGeo);
        String prefix = nz(targetDialPrefix);

        boolean isoOk = iso.equals(oldIso);
        boolean national = isNationalDial(raw);

        String nextNorm;
        if (!e164.isEmpty()) {
            nextNorm = e164;
        } else if (national && !prefix.isEmpty() && oldNorm.startsWith("+") && !oldNorm.startsWith(prefix)) {
            nextNorm = raw;
        } else {
            nextNorm = oldNorm.isEmpty() ? raw : oldNorm;
        }

        String nextFmt;
        if (!fmt.isEmpty()) {
            nextFmt = fmt;
        } else if (!e164.isEmpty() || oldFmt.isEmpty()) {
            nextFmt = raw;
        } else {
            nextFmt = oldFmt;
        }

        String nextMatched = oldMatched;
        if (national && !prefix.isEmpty() && oldMatched.startsWith("+") && !oldMatched.startsWith(prefix)) {
            nextMatched = raw;
        }

        String nextGeo = e164.isEmpty() ? "" : geo;
        boolean normOk = nextNorm.equals(oldNorm);
        boolean fmtOk = fmt.isEmpty() || nextFmt.equals(oldFmt);

        if (isoOk && normOk && fmtOk) return Plan.skip();

        String reason = (!isoOk ? (oldIso.isEmpty() ? "空国家码" : oldIso) + "→" + iso : "格式/E164不一致")
                + (cross ? " (跨卡同号)" : "");
        return new Plan(true, cross, iso, nextFmt, nextNorm, nextMatched, nextGeo, reason);
    }
}
