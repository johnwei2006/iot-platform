package com.iot.platform.mq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 上行契约测试：验证 ProxyTcp 用 Gson 序列化的 ServiceRequest JSON，能被 platform_java 的
 * UplinkMessage（Jackson）正确反序列化；以及 codec 模块追加结构化字段后仍可消费。
 * 模拟生产环境 Spring Boot 的 ObjectMapper 配置（关闭 FAIL_ON_UNKNOWN_PROPERTIES）。
 */
public class UplinkMessageContractTest {

    private static final String SERVICEREQUEST_JSON = "{"
            + "\"gatewayId\":\"30261203001\","
            + "\"nodeId\":null,"
            + "\"eventId\":123,"
            + "\"messageId\":5762,"
            + "\"eventCreationTime\":null,"
            + "\"serviceType\":2,"
            + "\"serviceVersion\":0,"
            + "\"serviceDataEncoding\":0,"
            + "\"serviceDataProtocolVersion\":1,"
            + "\"serviceEncryption\":1,"
            + "\"serviceData\":\"QUJD\""
            + "}";

    /** 部署窗口兼容：ProxyTcp 改名前发出的 deviceId key 仍需可消费。 */
    private static final String LEGACY_SERVICEREQUEST_JSON = SERVICEREQUEST_JSON
            .replace("\"gatewayId\":\"30261203001\"", "\"deviceId\":\"30261203001\"");

    private static final String DTM_ENRICHED_JSON = "{"
            + "\"gatewayId\":\"30261203001\","
            + "\"nodeId\":\"\","
            + "\"eventId\":2774,"
            + "\"messageId\":5762,"
            + "\"serviceType\":99,"
            + "\"serviceVersion\":1,"
            + "\"serviceDataEncoding\":2,"
            + "\"serviceDataProtocolVersion\":1,"
            + "\"serviceEncryption\":0,"
            + "\"serviceData\":\"AQI=\","
            + "\"serviceDataDecoded\":{\"appType\":1,\"action\":2},"
            + "\"protocolName\":\"GATEWAY_REBOOT\","
            + "\"transactionType\":\"downlink\","
            + "\"decodeStatus\":\"OK\","
            + "\"futureField\":\"ignored\""
            + "}";

    private ObjectMapper mapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    @Test
    public void gsonServiceRequestJsonParsesIntoUplinkMessage() throws Exception {
        UplinkMessage up = mapper().readValue(SERVICEREQUEST_JSON, UplinkMessage.class);

        assertEquals("30261203001", up.getGatewayId(), "gatewayId wire key 应映射到 gatewayId 字段");
        assertEquals(2, up.getServiceType(), "serviceType 应正确映射");
        assertEquals(5762, up.getMessageId(), "messageId 应正确映射");
        assertEquals("QUJD", up.getServiceData(), "serviceData(base64) 应原样透传");
        assertEquals(1, up.getServiceEncryption(), "serviceEncryption 应正确映射（对齐 ServiceRequest）");
        assertNull(up.getServiceDataDecoded(), "旧版透传报文没有结构化字段");
    }

    @Test
    public void legacyDeviceIdKeyStillConsumedDuringDeployWindow() throws Exception {
        UplinkMessage up = mapper().readValue(LEGACY_SERVICEREQUEST_JSON, UplinkMessage.class);
        assertEquals("30261203001", up.getGatewayId(), "旧 deviceId key 应通过 JsonAlias 兼容");
    }

    @Test
    public void dtmStructuredFieldsAreConsumed() throws Exception {
        UplinkMessage up = mapper().readValue(DTM_ENRICHED_JSON, UplinkMessage.class);

        assertEquals(99, up.getServiceType());
        assertEquals(5762, up.getMessageId());
        assertEquals("AQI=", up.getServiceData());
        assertEquals("GATEWAY_REBOOT", up.getProtocolName());
        assertEquals("downlink", up.getTransactionType());
        assertEquals("OK", up.getDecodeStatus());
        assertEquals(1, up.getServiceDataDecoded().path("appType").asInt());
        assertEquals(2, up.getServiceDataDecoded().path("action").asInt());
    }

    @Test
    public void unknownEnvelopeFieldsAreIgnoredEvenWithStrictMapper() throws Exception {
        ObjectMapper strict = new ObjectMapper();
        strict.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
        UplinkMessage up = strict.readValue(DTM_ENRICHED_JSON, UplinkMessage.class);
        assertEquals("OK", up.getDecodeStatus());
    }
}
