package com.iot.thirdparty.mqtt;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.convert.PayloadConverter;
import com.iot.thirdparty.crypto.CryptoService;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import com.iot.thirdparty.mq.ThirdUplinkPublisher;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 厂商 MQTT 连接管理器（§6.1 PULL 主推模式）：每启用的 MQTT 接入点一条 Paho 连接。
 *
 * <p>CleanSession=false + QoS1 保留断网补传能力；automaticReconnect=true 由 Paho 自动重连，
 * connectComplete（含重连成功）时重新订阅并发布 ONLINE 事件，connectionLost 发布 OFFLINE。
 * clientId = {prefix}{gatewayCode}；topic 第二段用于事件上报的网关回退值，
 * 数据报文中的厂商设备编码经指标映射转换为 third.uplink READING。</p>
 */
@Component
public class VendorMqttClientManager {

    private static final Logger log = LoggerFactory.getLogger(VendorMqttClientManager.class);

    private final ThirdEndpointMapper endpointMapper;
    private final CryptoService cryptoService;
    private final PayloadConverter converter;
    private final ThirdUplinkPublisher publisher;

    /** endpointId -> 已建立的客户端（endpointId 取 iot_third_endpoint.id） */
    private final Map<String, MqttClient> clients = new ConcurrentHashMap<>();

    public VendorMqttClientManager(ThirdEndpointMapper endpointMapper,
                                   CryptoService cryptoService,
                                   PayloadConverter converter,
                                   ThirdUplinkPublisher publisher) {
        this.endpointMapper = endpointMapper;
        this.cryptoService = cryptoService;
        this.converter = converter;
        this.publisher = publisher;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        reconnectAll();
    }

    /** 周期兜底：对启用接入点补建连接（Paho 自动重连失效或服务重启后）；已连接则跳过。 */
    @Scheduled(fixedDelayString = "#{@thirdPartyProperties.heartbeatIntervalSeconds * 1000}",
            initialDelay = 15000)
    public void reconcile() {
        reconnectAll();
    }

    private void reconnectAll() {
        for (ThirdEndpoint endpoint : enabledMqttEndpoints()) {
            MqttClient existing = clients.get(endpoint.getId());
            if (existing != null && existing.isConnected()) {
                continue;
            }
            try {
                connect(endpoint);
            } catch (Exception e) {
                log.warn("vendor mqtt connect failed: vendor={} gateway={} broker={} reason={}",
                        endpoint.getVendorCode(), endpoint.getGatewayCode(),
                        endpoint.getMqttBrokerUrl(), e.getMessage());
            }
        }
    }

    private List<ThirdEndpoint> enabledMqttEndpoints() {
        try {
            return endpointMapper.selectList(Wrappers.<ThirdEndpoint>lambdaQuery()
                    .eq(ThirdEndpoint::getChannelType, ThirdEndpoint.CHANNEL_MQTT)
                    .eq(ThirdEndpoint::getStatus, ThirdEndpoint.STATUS_ENABLED)
                    .eq(ThirdEndpoint::getIsDeleted, 0));
        } catch (Exception e) {
            log.error("failed to load mqtt endpoints: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 建立单条厂商连接并订阅（重复调用会先关闭旧客户端）。 */
    public synchronized void connect(ThirdEndpoint endpoint) throws MqttException {
        disconnect(endpoint.getId());
        String gatewayCode = endpoint.getGatewayCode() == null ? "" : endpoint.getGatewayCode();
        String clientId = (endpoint.getMqttClientIdPrefix() == null ? "third-" : endpoint.getMqttClientIdPrefix())
                + gatewayCode + "-" + endpoint.getId().substring(0, Math.min(8, endpoint.getId().length()));
        MqttClient client = new MqttClient(endpoint.getMqttBrokerUrl(), clientId, new MemoryPersistence());
        client.setCallback(new VendorCallback(endpoint, gatewayCode, client));
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(false);
        options.setAutomaticReconnect(true);
        options.setKeepAliveInterval(endpoint.getKeepaliveSeconds() == null || endpoint.getKeepaliveSeconds() <= 0
                ? 60 : endpoint.getKeepaliveSeconds());
        if (endpoint.getMqttUsername() != null && !endpoint.getMqttUsername().isEmpty()) {
            options.setUserName(endpoint.getMqttUsername());
        }
        if (endpoint.getMqttPasswordEnc() != null && !endpoint.getMqttPasswordEnc().isEmpty()) {
            options.setPassword(cryptoService.decrypt(endpoint.getMqttPasswordEnc()).toCharArray());
        }
        client.connect();
        clients.put(endpoint.getId(), client);
        log.info("vendor mqtt connected: vendor={} gateway={} broker={} clientId={}",
                endpoint.getVendorCode(), gatewayCode, endpoint.getMqttBrokerUrl(), clientId);
    }

    public synchronized void disconnect(String endpointId) {
        MqttClient existing = clients.remove(endpointId);
        if (existing != null) {
            try {
                if (existing.isConnected()) {
                    existing.disconnect();
                }
                existing.close();
            } catch (MqttException e) {
                log.warn("vendor mqtt disconnect failed: endpoint={} reason={}", endpointId, e.getMessage());
            }
        }
    }

    /** 从 topic third/{gatewayCode}/... 提取网关编码；不合规返回空（由调用方回退配置值）。 */
    static String gatewayCodeFromTopic(String topic) {
        if (topic == null) {
            return "";
        }
        String[] parts = topic.split("/");
        return parts.length >= 2 && !parts[1].isEmpty() ? parts[1] : "";
    }

    private class VendorCallback implements MqttCallbackExtended {

        private final ThirdEndpoint endpoint;
        private final String fallbackGatewayCode;
        private final MqttClient client;

        VendorCallback(ThirdEndpoint endpoint, String fallbackGatewayCode, MqttClient client) {
            this.endpoint = endpoint;
            this.fallbackGatewayCode = fallbackGatewayCode;
            this.client = client;
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            try {
                for (String topic : topics(endpoint)) {
                    client.subscribe(topic, qos(endpoint));
                    log.info("vendor mqtt subscribed: vendor={} topic={} qos={} reconnect={}",
                            endpoint.getVendorCode(), topic, qos(endpoint), reconnect);
                }
                publishEvent(ThirdUplinkMessage.EVENT_ONLINE);
            } catch (Exception e) {
                log.error("vendor mqtt subscribe failed: vendor={} reason={}",
                        endpoint.getVendorCode(), e.getMessage());
            }
        }

        @Override
        public void connectionLost(Throwable cause) {
            log.warn("vendor mqtt connection lost: vendor={} gateway={} reason={}",
                    endpoint.getVendorCode(), fallbackGatewayCode,
                    cause == null ? "-" : cause.getMessage());
            publishEvent(ThirdUplinkMessage.EVENT_OFFLINE);
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            byte[] body = message.getPayload();
            try {
                List<ThirdUplinkMessage> messages =
                        converter.convertMqttPayload(endpoint.getVendorCode(), body);
                for (ThirdUplinkMessage up : messages) {
                    publisher.publish(up);
                }
                if (log.isInfoEnabled()) {
                    log.info("vendor payload converted: vendor={} topic={} bytes={} events={}",
                            endpoint.getVendorCode(), topic, body.length, messages.size());
                }
            } catch (Exception e) {
                log.error("vendor payload handling failed: vendor={} topic={} reason={}",
                        endpoint.getVendorCode(), topic, e.getMessage(), e);
            }
        }

        @Override
        public void deliveryComplete(org.eclipse.paho.client.mqttv3.IMqttDeliveryToken token) {
            // 本端只订阅不发布
        }

        private void publishEvent(String eventType) {
            ThirdUplinkMessage event = new ThirdUplinkMessage();
            event.setGatewayCode(fallbackGatewayCode);
            event.setVendorCode(endpoint.getVendorCode());
            event.setEventType(eventType);
            event.setTs(System.currentTimeMillis());
            publisher.publish(event);
        }
    }

    private static String[] topics(ThirdEndpoint endpoint) {
        String raw = endpoint.getMqttTopics() == null ? "" : endpoint.getMqttTopics();
        List<String> topics = new ArrayList<>();
        for (String line : raw.split("\\r?\\n")) {
            String topic = line.trim();
            if (!topic.isEmpty()) {
                topics.add(topic);
            }
        }
        if (topics.isEmpty()) {
            topics.add("third/+/data");
        }
        return topics.toArray(new String[0]);
    }

    private static int qos(ThirdEndpoint endpoint) {
        Integer qos = endpoint.getMqttQos();
        return qos == null || qos < 0 || qos > 1 ? 1 : qos;
    }
}
