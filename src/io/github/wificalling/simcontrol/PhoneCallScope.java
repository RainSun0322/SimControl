package io.github.wificalling.simcontrol;

/** Marks only synchronous operations initiated by this module on the current thread. */
final class PhoneCallScope {
    private final ThreadLocal<Boolean> internal = new ThreadLocal<>();

    boolean active() { return Boolean.TRUE.equals(internal.get()); }

    Token enter() {
        boolean nested = active();
        internal.set(true);
        return () -> {
            if (nested) internal.set(true);
            else internal.remove();
        };
    }

    interface Token extends AutoCloseable {
        @Override void close();
    }
}
