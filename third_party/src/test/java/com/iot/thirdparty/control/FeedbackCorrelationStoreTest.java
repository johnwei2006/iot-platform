package com.iot.thirdparty.control;

import com.iot.thirdparty.model.ThirdControlMapping;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FeedbackCorrelationStoreTest {

    @Test
    public void findsByEventIdAndDeviceFallback() {
        FeedbackCorrelationStore store = new FeedbackCorrelationStore();
        store.register(pending(123, 60_000L));

        assertNotNull(store.find(123));
        assertNotNull(store.findByDevice("JSY", "E1", "JSY_GW_K1", 1));
        assertNotNull(store.findByDevice("JSY", "E1", null, null));
        assertNull(store.findByDevice("JSY", "E2", null, null));
        assertNotNull(store.complete(123));
        assertNull(store.find(123));
    }

    @Test
    public void expiresPendingAndReturnsDuePolls() {
        FeedbackCorrelationStore store = new FeedbackCorrelationStore();
        store.register(pending(1, -1L));
        store.register(pending(2, 60_000L));

        assertEquals(1, store.expired().size());
        assertEquals(1, store.duePolls(1000L).size());
        FeedbackCorrelationStore.Pending due = store.duePolls(1000L).get(0);
        assertTrue(due.getLastPollAt() >= 0);
        store.markPolled(due);
        assertTrue(store.duePolls(60_000L).isEmpty());
    }

    private FeedbackCorrelationStore.Pending pending(int eventId, long ttlMs) {
        return new FeedbackCorrelationStore.Pending(eventId, "JSY", "JSY_GW", "c1",
                "JSY_GW_K1", "E1", 1, "ON", 1, "e1",
                ThirdControlMapping.MODE_POLL, "valveSwitchState", 1,
                System.currentTimeMillis() + ttlMs);
    }
}
