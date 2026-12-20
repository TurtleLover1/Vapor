package TurtleLover1.vapor;

import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;

public final class VaporBridge {
    private static final VaporBridge INSTANCE = new VaporBridge();

    private final List<VaporLifecycleListener> listeners = new CopyOnWriteArrayList<VaporLifecycleListener>();
    private VaporLifecycle lifecycle = VaporLifecycle.CREATED;
    private boolean servicesLoaded;

    private VaporBridge() {
    }

    public static VaporBridge getInstance() {
        return INSTANCE;
    }

    public synchronized void register(VaporLifecycleListener listener) {
        if (listener == null) {
            throw new IllegalArgumentException("listener cannot be null");
        }
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public synchronized void unregister(VaporLifecycleListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public synchronized VaporLifecycle getLifecycle() {
        return lifecycle;
    }

    public void onForgeLoading(Object server) {
        transition(VaporLifecycle.FORGE_LOADING, server);
    }

    public void onBukkitLoading(Object server) {
        transition(VaporLifecycle.BUKKIT_LOADING, server);
    }

    public void onStarting(Object server) {
        transition(VaporLifecycle.STARTING, server);
    }

    public void onStarted(Object server) {
        if (getLifecycle() == VaporLifecycle.STARTED) {
            return;
        }
        loadServices();
        transition(VaporLifecycle.STARTED, server);
    }

    private synchronized void loadServices() {
        if (!servicesLoaded) {
            for (VaporLifecycleListener service : ServiceLoader.load(
                    VaporLifecycleListener.class, VaporBridge.class.getClassLoader())) {
                register(service);
            }
            servicesLoaded = true;
        }
    }

    public void onStopping(Object server) {
        transition(VaporLifecycle.STOPPING, server);
    }

    public void onStopped(Object server) {
        transition(VaporLifecycle.STOPPED, server);
    }

    private void transition(VaporLifecycle next, Object server) {
        synchronized (this) {
            lifecycle = next;
        }
        for (VaporLifecycleListener listener : listeners) {
            listener.onVaporLifecycle(next, server);
        }
    }

    public synchronized void resetForTesting() {
        lifecycle = VaporLifecycle.CREATED;
        servicesLoaded = false;
        listeners.clear();
    }
}
