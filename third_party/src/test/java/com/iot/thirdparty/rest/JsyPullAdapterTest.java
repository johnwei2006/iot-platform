package com.iot.thirdparty.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.spi.DeviceSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class JsyPullAdapterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Mock
    private VendorRestClient client;

    @Test
    public void parseExtraKeepsNestedPathsAsMap() {
        Map<String, Object> extra = JsyPullAdapter.parseExtra(
                "{\"companyId\":\"C1\",\"landId\":12,\"paths\":{\"valve\":\"/valve/status\"}}");

        assertEquals("C1", extra.get("companyId"));
        assertEquals(12, extra.get("landId"));
        assertTrue(extra.get("paths") instanceof Map);
        assertEquals("/valve/status", ((Map<?, ?>) extra.get("paths")).get("valve"));
    }

    @Test
    public void toSnapshotMapsScalarsAndOnlineStatus() throws Exception {
        var item = mapper.readTree("{\"deviceCode\":\"DEV-1\",\"press1\":1.25,\"status\":\"1\"," +
                "\"onlineStatus\":\"online\",\"landId\":\"L1\",\"nested\":{\"x\":1}}");

        DeviceSnapshot snapshot = new JsyPullAdapter().toSnapshot("VALVE", item);

        assertEquals("DEV-1", snapshot.getExternalDeviceId());
        assertEquals("VALVE", snapshot.getDeviceCategory());
        assertEquals(Boolean.TRUE, snapshot.getOnline());
        assertEquals(1.25, (Double) snapshot.getMetrics().get("press1"), 1e-9);
        assertEquals("1", snapshot.getMetrics().get("status"));
        assertFalse(snapshot.getMetrics().containsKey("deviceCode"));
        assertFalse(snapshot.getMetrics().containsKey("landId"));
        assertFalse(snapshot.getMetrics().containsKey("nested"));
    }

    @Test
    public void pullUsesConfiguredPathAndReturnsSnapshots() throws Exception {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setVendorCode("JSY");
        endpoint.setExtraParams("{\"companyId\":\"C1\",\"paths\":{\"valve\":\"/valve/status\"}}");
        when(client.post(eq(endpoint), eq("/valve/status"), anyMap())).thenReturn(mapper.readTree(
                "{\"code\":200,\"data\":[{\"deviceCode\":\"DEV-1\",\"press1\":0.4,\"onlineStatus\":\"online\"}]}"));

        List<DeviceSnapshot> snapshots = new JsyPullAdapter().pull(endpoint, client);

        assertEquals(1, snapshots.size());
        assertEquals("DEV-1", snapshots.get(0).getExternalDeviceId());
        assertEquals(0.4, (Double) snapshots.get(0).getMetrics().get("press1"), 1e-9);
        verify(client).post(eq(endpoint), eq("/valve/status"), anyMap());
    }
}
