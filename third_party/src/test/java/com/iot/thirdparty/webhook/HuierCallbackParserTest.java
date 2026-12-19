package com.iot.thirdparty.webhook;

import com.iot.thirdparty.spi.DeviceSnapshot;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class HuierCallbackParserTest {

    private final HuierCallbackParser parser = new HuierCallbackParser();

    @Test
    public void parsesValveCallbackWithObjectData() {
        String body = "{\"deviceNo\":\"HUIER-1\",\"deviceType\":\"01\",\"messageType\":\"process\"," +
                "\"data\":{\"runStatus\":\"1\",\"instantFlow\":12.5,\"nested\":{\"x\":1}}}";

        DeviceSnapshot snapshot = parser.parse(body.getBytes(StandardCharsets.UTF_8));

        assertEquals("HUIER-1", snapshot.getExternalDeviceId());
        assertEquals("HUIER_VALVE", snapshot.getDeviceCategory());
        assertEquals(Boolean.TRUE, snapshot.getOnline());
        assertEquals("1", snapshot.getMetrics().get("runStatus"));
        assertEquals(12.5, (Double) snapshot.getMetrics().get("instantFlow"), 1e-9);
        assertFalse(snapshot.getMetrics().containsKey("nested"));
        assertEquals("process", snapshot.getExtraParams().get("messageType"));
    }

    @Test
    public void acceptsTextualDataJson() {
        String body = "{\"deviceNo\":\"HUIER-2\",\"deviceType\":\"02\",\"messageType\":\"control\"," +
                "\"data\":\"{\\\"tankStatus\\\":\\\"1\\\",\\\"pipePressure\\\":0.3}\"}";

        DeviceSnapshot snapshot = parser.parse(body.getBytes(StandardCharsets.UTF_8));

        assertEquals("HUIER_FERT", snapshot.getDeviceCategory());
        assertEquals(Boolean.TRUE, snapshot.getOnline());
        assertEquals(0.3, (Double) snapshot.getMetrics().get("pipePressure"), 1e-9);
    }

    @Test
    public void rejectsInvalidCallback() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("not-json".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"deviceType\":\"01\",\"data\":{}}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse("{\"deviceNo\":\"D\",\"deviceType\":\"99\",\"data\":{}}"
                        .getBytes(StandardCharsets.UTF_8)));
    }
}
