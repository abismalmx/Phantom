package dev.phantom.app.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Pending freeze queue backed by a persistent store so that the list of apps
// waiting to be frozen survives process death and reboots.
public final class PendingFreezeQueue {
    public interface Store {
        List<String> load();
        void save(List<String> queue);
    }

    private final Store mStore;
    private final List<String> mQueue = new ArrayList<>();

    public PendingFreezeQueue(Store store) {
        mStore = store;
        List<String> persisted = store.load();
        if (persisted != null) {
            for (String pkg : persisted) {
                if (pkg != null && !pkg.isEmpty() && !mQueue.contains(pkg)) {
                    mQueue.add(pkg);
                }
            }
        }
    }

    public synchronized boolean add(String packageName) {
        if (packageName == null || packageName.isEmpty() || mQueue.contains(packageName)) {
            return false;
        }
        mQueue.add(packageName);
        persist();
        return true;
    }

    public synchronized boolean isEmpty() {
        return mQueue.isEmpty();
    }

    public synchronized List<String> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(mQueue));
    }

    public synchronized void clear() {
        mQueue.clear();
        persist();
    }

    private void persist() {
        mStore.save(new ArrayList<>(mQueue));
    }
}
