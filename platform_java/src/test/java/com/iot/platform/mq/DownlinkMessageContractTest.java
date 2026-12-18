package com.iot.platform.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 下行契约：结构化字段与旧 base64 通道都对齐 codec 模块 DownlinkEncodeService 的输入。 */
public class DownlinkMessageContractTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void structuredPayloadIsSerializedForDtmEncoding() throws Exception {
        DownlinkMessage dm = new DownlinkMessage();
        dm.setGatewayId("30261203001");
        dm.setServiceType(99);
        dm.setServiceDataEncoding(2);
        dm.setServiceDataProtocolVersion(1);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("appType", 1);
        decoded.put("action", 9);
        dm.setServiceDataDecoded(decoded);

        JsonNode json = mapper.readTree(mapper.writeValueAsBytes(dm));
        assertEquals("30261203001", json.path("gatewayId").asText(), "wire key 已统一为 gatewayId");
        assertFalse(json.has("deviceId"), "旧 deviceId key 不应再出现");
        assertEquals(99, json.path("serviceType").asInt());
        assertEquals(9, json.path("serviceDataDecoded").path("action").asInt());
        assertFalse(json.has("serviceData"), "null serviceData 不应序列化");
    }

    @Test
    public void legacyBase64PayloadStillSupported() throws Exception {
        DownlinkMessage dm = new DownlinkMessage();
        dm.setGatewayId("g1");
        dm.setServiceType(99);
        dm.setServiceData("AQI=");

        JsonNode json = mapper.readTree(mapper.writeValueAsBytes(dm));
        assertEquals("AQI=", json.path("serviceData").asText());
        assertFalse(json.has("serviceDataDecoded"));
        assertTrue(json.has("serviceDataEncoding"));
    }
}
