package com.iot.gatewaymock.fault;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class FaultSchedulerTest {

    private static final long START = 1_000_000L;

    @Test
    public void disabledWhenDropAfterIsZero() {
        FaultScheduler scheduler = new FaultScheduler(START, 0, 10, 0);
        assertFalse(scheduler.inDropWindow(START + 60_000));
        assertFalse(scheduler.shouldDisconnect(START + 60_000));
    }

    @Test
    public void noDropBeforeAfterSeconds() {
        FaultScheduler scheduler = new FaultScheduler(START, 60, 10, 0);
        assertFalse(scheduler.inDropWindow(START + 59_000));
        assertFalse(scheduler.shouldDisconnect(START + 59_000));
    }

    @Test
    public void dropWindowOpensAfterSecondsAndClosesAfterDuration() {
        FaultScheduler scheduler = new FaultScheduler(START, 60, 10, 0);
        long openAt = START + 60_000;
        assertTrue(scheduler.shouldDisconnect(openAt), "window entry triggers disconnect");
        assertTrue(scheduler.shouldDisconnect(openAt + 500), "entry grace covers one tick");
        assertFalse(scheduler.shouldDisconnect(openAt + 2_000),
                "only the window entry triggers disconnect");
        assertTrue(scheduler.inDropWindow(openAt));
        assertTrue(scheduler.inDropWindow(openAt + 9_999));
        assertFalse(scheduler.inDropWindow(openAt + 10_001), "window closes after duration");
        assertFalse(scheduler.shouldDisconnect(openAt + 10_001),
                "no re-trigger after window closes");
    }

    @Test
    public void periodicDropRepeatsEveryPeriod() {
        FaultScheduler scheduler = new FaultScheduler(START, 60, 10, 60);
        long firstOpen = START + 60_000;
        assertTrue(scheduler.inDropWindow(firstOpen));
        assertFalse(scheduler.inDropWindow(firstOpen + 10_001));
        long secondOpen = firstOpen + 60_000;
        assertTrue(scheduler.inDropWindow(secondOpen), "second window opens after period");
        assertTrue(scheduler.shouldDisconnect(secondOpen));
        assertFalse(scheduler.inDropWindow(secondOpen + 10_001));
        assertFalse(scheduler.inDropWindow(secondOpen + 59_999), "gap between windows");
        long thirdOpen = firstOpen + 2 * 60_000;
        assertTrue(scheduler.inDropWindow(thirdOpen));
    }
}
