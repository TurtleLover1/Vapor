package TurtleLover1.vapor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.After;
import org.junit.Test;

public class VaporBridgeTest {
    @After
    public void resetBridge() {
        VaporBridge.getInstance().resetForTesting();
    }

    @Test
    public void tracksLifecycleAndNotifiesListeners() {
        final Object[] received = new Object[2];
        VaporBridge bridge = VaporBridge.getInstance();
        bridge.register(new VaporLifecycleListener() {
            @Override
            public void onVaporLifecycle(VaporLifecycle lifecycle, Object server) {
                received[0] = lifecycle;
                received[1] = server;
            }
        });

        Object server = new Object();
        bridge.onForgeLoading(server);
        assertEquals(VaporLifecycle.FORGE_LOADING, bridge.getLifecycle());
        assertEquals(VaporLifecycle.FORGE_LOADING, received[0]);
        assertSame(server, received[1]);

        bridge.onBukkitLoading(server);
        bridge.onStarting(server);
        bridge.onStarted(server);
        bridge.onStopping(server);
        bridge.onStopped(server);

        assertEquals(VaporLifecycle.STOPPED, bridge.getLifecycle());
    }

    @Test
    public void rejectsNullListeners() {
        try {
            VaporBridge.getInstance().register(null);
            throw new AssertionError("register(null) should fail");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
