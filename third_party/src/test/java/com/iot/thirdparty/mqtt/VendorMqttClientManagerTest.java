package com.iot.thirdparty.mqtt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 纯静态逻辑单测（不建立真实 MQTT 连接）。 */
public class VendorMqttClientManagerTest {

    @Test
    public void gatewayCodeExtractedFromTopic() {
        assertEquals("TPMQTT001", VendorMqttClientManager.gatewayCodeFromTopic("third/TPMQTT001/data"));
        assertEquals("TPMQTT001", VendorMqttClientManager.gatewayCodeFromTopic("third/TPMQTT001"));
        assertEquals("", VendorMqttClientManager.gatewayCodeFromTopic("third"));
        assertEquals("", VendorMqttClientManager.gatewayCodeFromTopic(null));
    }
}
