package com.iot.gatewaymock.uplink;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.config.GatewayConfig;

public class UplinkScheduleTest {

    @Test
    public void usesHeartbeatThreeMinutesAndSensorFiveMinutesByDefault() {
        GatewayConfig config = new GatewayConfig();
        assertEquals(180_000, config.getHeartbeatIntervalMs());
        assertEquals(300_000, config.getSensorIntervalMs());
    }

    @Test
    public void parsesDedicatedIntervals() {
        GatewayConfig config = GatewayConfig.parse(new String[] {
                "--token=MASTER0001",
                "--heartbeat-interval=120000",
                "--sensor-interval=240000"
        });
        assertEquals(120_000, config.getHeartbeatIntervalMs());
        assertEquals(240_000, config.getSensorIntervalMs());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void legacyIntervalSetsBothPeriods() {
        GatewayConfig config = GatewayConfig.parse(new String[] {
                "--token=MASTER0001",
                "--interval=90000"
        });
        assertEquals(90_000, config.getHeartbeatIntervalMs());
        assertEquals(90_000, config.getSensorIntervalMs());
        assertEquals(90_000, config.getReportIntervalMs());
    }

    @Test
    public void onlyHeartbeatAndSensorDataAreScheduled() {
        assertEquals(Arrays.asList(0x01, 0x18), PeriodicUplinkReporter.scheduledServiceTypes());
    }
}
