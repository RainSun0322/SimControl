package io.github.wificalling.simcontrol;

/** Host-side regression tests for mixed SIMs, hot-swap and asynchronous completions. */
public final class CountryPolicyTest {
    private static int checks;
    private static void equal(Object expected, Object actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError("expected=" + expected + " actual=" + actual);
    }
    public static void main(String[] args) {
        equal("GB", CountryPolicy.select("", "gb", "cn"));
        equal("US", CountryPolicy.select("", "us", "gb"));
        equal("JP", CountryPolicy.select("jp", "gb", "cn"));
        equal("DE", CountryPolicy.select("", "", "de"));
        equal("", CountryPolicy.select("", "", ""));
        equal("", CountryPolicy.select("UK", "gb", "gb"));
        equal("", CountryPolicy.select("ZZ", "gb", "gb"));
        equal("GB", CountryPolicy.normalize(" gb "));
        equal("", CountryPolicy.normalize("null"));
        equal("", CountryPolicy.normalize(null));
        equal(false, CountryPolicy.shouldSubmit(false, false, false, false, false, "GB"));
        equal(true, CountryPolicy.shouldSubmit(false, true, false, false, false, "GB"));
        equal(true, CountryPolicy.shouldSubmit(true, false, false, false, false, "GB"));
        equal(false, CountryPolicy.shouldSubmit(true, false, false, true, false, "GB"));
        equal(false, CountryPolicy.shouldSubmit(true, false, false, false, true, "GB"));
        equal(true, CountryPolicy.shouldSubmit(false, true, false, true, true, "GB"));
        equal(false, CountryPolicy.shouldSubmit(true, true, true, false, false, "GB"));
        equal(false, CountryPolicy.shouldSubmit(true, true, false, false, false, ""));
        CountryPolicy.Flight slot0 = new CountryPolicy.Flight();
        CountryPolicy.Flight slot1 = new CountryPolicy.Flight();
        slot0.bind("sub-A"); slot1.bind("sub-B");
        long a = slot0.begin(), b = slot1.begin();
        equal(true, slot0.finish(a, "GB", true));
        equal(true, slot0.completed("GB"));
        equal(false, slot1.completed("GB"));
        equal(true, slot1.pending());
        // Replacement in slot 2 invalidates only slot 2's in-flight response.
        slot1.bind("sub-C");
        equal(false, slot1.finish(b, "CN", true));
        equal(false, slot1.completed("CN"));
        equal(true, slot0.completed("GB"));
        long c = slot1.begin();
        equal(true, slot1.finish(c, "US", false));
        equal(false, slot1.completed("US"));
        equal(false, slot1.finish(c, "US", true));
        // Changing the desired country cancels accounting for the old request.
        long old = slot0.begin(); slot0.invalidate();
        equal(false, slot0.finish(old, "GB", true));
        equal(false, slot0.completed("GB"));
        long next = slot0.begin();
        equal(true, slot0.finish(next, "DE", true));
        equal(false, slot0.finish(next, "DE", true));
        // Removing and reinserting the same SIM must clear deduplication.
        slot0.bind(""); slot0.bind("sub-A");
        equal(false, slot0.completed("DE"));
        // Turning automation off does not suppress the response to a request already sent.
        long manual = slot0.begin();
        equal(false, CountryPolicy.shouldSubmit(false, false, true, true, false, "GB"));
        equal(true, slot0.finish(manual, "GB", true));
        System.out.println("PASS " + checks + " policy/state checks");
    }
}
