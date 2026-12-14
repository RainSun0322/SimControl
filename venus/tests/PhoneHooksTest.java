package io.github.wificalling.simcontrol;

import java.util.concurrent.FutureTask;

public class PhoneHooksTest {
    private static class Base {
        private int query(int x) { return x + 1; }
    }
    private static final class Sender extends Base {
        private int query(String s) { return s.length(); }
    }

    public static void main(String[] args) throws Exception {
        assert RecoveryState.settled(false, true, false, true);
        assert RecoveryState.settled(true, true, false, false);
        assert !RecoveryState.settled(false, true, true, true);
        assert !RecoveryState.settled(false, false, false, true);
        assert !RecoveryState.settled(false, true, false, false);
        PhoneCallScope scope = new PhoneCallScope();
        assert !scope.active();
        try (PhoneCallScope.Token outer = scope.enter()) {
            try (PhoneCallScope.Token inner = scope.enter()) {
                assert scope.active();
                throw new IllegalStateException();
            } catch (IllegalStateException expected) {
                assert scope.active();
            }
            FutureTask<Boolean> peer = new FutureTask<>(scope::active);
            new Thread(peer).start();
            assert !peer.get();
        }
        assert !scope.active();
        Sender sender = new Sender();
        assert (int) ImsMethods.find(Sender.class, "query", int.class).invoke(sender, 10) == 11;
        assert (int) ImsMethods.find(Sender.class, "query", String.class).invoke(sender, "ims") == 3;
        try {
            ImsMethods.find(Sender.class, "query", long.class);
            throw new AssertionError("Expected exact parameter match");
        } catch (NoSuchMethodException expected) { }
    }
}
