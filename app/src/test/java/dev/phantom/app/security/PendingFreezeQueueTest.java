package dev.phantom.app.security;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PendingFreezeQueueTest {
    private static final class MemoryStore implements PendingFreezeQueue.Store {
        List<String> saved = new ArrayList<>();

        @Override
        public List<String> load() {
            return new ArrayList<>(saved);
        }

        @Override
        public void save(List<String> queue) {
            saved = new ArrayList<>(queue);
        }
    }

    @Test
    public void addPersistsImmediately() {
        MemoryStore store = new MemoryStore();
        PendingFreezeQueue queue = new PendingFreezeQueue(store);
        assertTrue(queue.add("com.example.app"));
        assertEquals(Arrays.asList("com.example.app"), store.saved);
    }

    @Test
    public void queueSurvivesProcessDeath() {
        MemoryStore store = new MemoryStore();
        PendingFreezeQueue first = new PendingFreezeQueue(store);
        first.add("com.example.one");
        first.add("com.example.two");

        // Simulate process death: brand-new instance reading the same store
        PendingFreezeQueue restored = new PendingFreezeQueue(store);
        assertFalse(restored.isEmpty());
        assertEquals(Arrays.asList("com.example.one", "com.example.two"), restored.snapshot());
    }

    @Test
    public void duplicatesAreRejected() {
        MemoryStore store = new MemoryStore();
        PendingFreezeQueue queue = new PendingFreezeQueue(store);
        assertTrue(queue.add("com.example.app"));
        assertFalse(queue.add("com.example.app"));
        assertEquals(1, queue.snapshot().size());
    }

    @Test
    public void nullAndEmptyAreRejected() {
        PendingFreezeQueue queue = new PendingFreezeQueue(new MemoryStore());
        assertFalse(queue.add(null));
        assertFalse(queue.add(""));
        assertTrue(queue.isEmpty());
    }

    @Test
    public void clearEmptiesStore() {
        MemoryStore store = new MemoryStore();
        PendingFreezeQueue queue = new PendingFreezeQueue(store);
        queue.add("com.example.app");
        queue.clear();
        assertTrue(queue.isEmpty());
        assertTrue(store.saved.isEmpty());
        assertTrue(new PendingFreezeQueue(store).isEmpty());
    }

    @Test
    public void corruptedStoreEntriesAreFiltered() {
        MemoryStore store = new MemoryStore();
        store.saved = new ArrayList<>(Arrays.asList("", null, "com.example.app", "com.example.app"));
        PendingFreezeQueue queue = new PendingFreezeQueue(store);
        assertEquals(Arrays.asList("com.example.app"), queue.snapshot());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void snapshotIsImmutable() {
        PendingFreezeQueue queue = new PendingFreezeQueue(new MemoryStore());
        queue.add("com.example.app");
        queue.snapshot().add("com.evil.app");
    }
}
