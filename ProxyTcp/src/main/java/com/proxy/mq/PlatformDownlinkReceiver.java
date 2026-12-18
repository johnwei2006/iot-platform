package com.proxy.mq;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Argument;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.proxy.model.DownlinkTransportMessage;
import com.proxy.model.ServiceRequest;
import com.proxy.transport.TransportDownlinkProcessor;
import com.proxy.utils.ShowFlakeIdGanerator;

/**
 * 平台来源下行 MQ 消费者（ProxyTcp 唯一 TCP 接入层的下行入口之一）。
 *
 * <p>消费 {@code iot.exchange / proxy.downlink}（由 platform_java 进程内编码后直接下发，
 * body 为与 {@link ServiceRequest} 字段对齐的 DownlinkMessage JSON）。解析后映射为
 * {@link DownlinkTransportMessage}，交给已验证可用的内部下行链路
 * （{@code TransportDownlinkProcessor -> sendQueue -> NettyDownlinkSender -> 设备}）。
 *
 * <p>使用声明式 {@link QueueBinding} 幂等创建队列/交换器/绑定，与 platform_java
 * 连接同一 broker 即生效，且与启动顺序无关。
 */
@Component
public class PlatformDownlinkReceiver {

    private final Logger logger = LoggerFactory.getLogger(this.getClass());

    @Autowired
    private TransportDownlinkProcessor transportDownlinkProcessor;

    private final Gson gson = com.proxy.utils.JsonUtils.gson();

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(value = "proxy.downlink", durable = "true", arguments = {
                    @Argument(name = "x-dead-letter-exchange", value = "iot.dlx"),
                    @Argument(name = "x-dead-letter-routing-key", value = "iot.dlq")}),
            exchange = @Exchange(value = "iot.exchange", type = ExchangeTypes.TOPIC),
            key = "proxy.downlink"))
    public void onDownlink(Message message) {
        handleDownlink(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    /**
     * 解析 + 映射 + 派发，无 MQ 依赖，便于单元测试。
     */
    public void handleDownlink(String json) {
        if (json == null || json.trim().isEmpty()) {
            logger.warn("Empty downlink payload, ignore");
            return;
        }

        // eventId / messageId are 4-byte signed ints on the TCP wire. Validate the
        // platform-supplied eventId as a long BEFORE Gson maps it into the int field,
        // otherwise a 64-bit value only produces an opaque "JSON parse error".
        JsonObject rootObject;
        try {
            JsonElement root = new JsonParser().parse(json);
            if (root == null || !root.isJsonObject()) {
                logger.error("Downlink JSON parse error: payload is not a JSON object");
                return;
            }
            rootObject = root.getAsJsonObject();
        } catch (Exception e) {
            logger.error("Downlink JSON parse error: " + e.getMessage());
            return;
        }

        // 兼容部署窗口：gatewayId 为新契约 key；旧 platform_java 仍可能发 deviceId，回退读取
        JsonElement gatewayIdElement = rootObject.get("gatewayId");
        if (gatewayIdElement == null || gatewayIdElement.isJsonNull()
                || !gatewayIdElement.isJsonPrimitive()) {
            gatewayIdElement = rootObject.get("deviceId");
        }
        String gatewayIdForLog = null;
        if (gatewayIdElement != null && !gatewayIdElement.isJsonNull() && gatewayIdElement.isJsonPrimitive()) {
            gatewayIdForLog = gatewayIdElement.getAsString();
        }

        JsonElement eventIdElement = rootObject.get("eventId");
        if (eventIdElement == null || eventIdElement.isJsonNull()) {
            logger.error("Downlink invalid eventId (missing or null), gatewayId=" + gatewayIdForLog + ", ignore");
            return;
        }
        long eventId;
        try {
            eventId = eventIdElement.getAsLong();
        } catch (Exception e) {
            logger.error("Downlink invalid eventId (not a number): actual=" + eventIdElement
                    + ", gatewayId=" + gatewayIdForLog + ", ignore");
            return;
        }
        if (eventId < 1 || eventId > Integer.MAX_VALUE) {
            logger.error("Downlink eventId out of 4-byte int range [1, " + Integer.MAX_VALUE
                    + "]: actual=" + eventId + ", gatewayId=" + gatewayIdForLog + ", ignore");
            return;
        }

        ServiceRequest req;
        try {
            req = gson.fromJson(json, ServiceRequest.class);
        } catch (Exception e) {
            logger.error("Downlink JSON parse error: " + e.getMessage());
            return;
        }
        if (req == null || req.getGatewayId() == null) {
            logger.error("Downlink missing gatewayId, ignore");
            return;
        }
        try {
            DownlinkTransportMessage transportMessage = new DownlinkTransportMessage();
            transportMessage.setEventId(req.getEventId());

            ShowFlakeIdGanerator snowFlake = new ShowFlakeIdGanerator(2, 3);
            transportMessage.setMessageId(snowFlake.nextMessageId());
            transportMessage.setMessageCreationTime(new Date());
            transportMessage.setServiceData(req.getServiceData());
            transportMessage.setServiceDataEncoding(req.getServiceDataEncoding());
            transportMessage.setServiceDataProtocolVersion(req.getServiceDataProtocolVersion());
            transportMessage.setServiceDataEncryption(req.getServiceEncryption());
            transportMessage.setServiceType(req.getServiceType());
            transportMessage.setServiceVersion(req.getServiceVersion());
            transportMessage.setGatewayId(req.getGatewayId());
            transportMessage.setNodeId(req.getNodeId());

            transportDownlinkProcessor.process(transportMessage);
        } catch (Exception e) {
            logger.error("Downlink process error for gateway " + req.getGatewayId() + ": " + e.getMessage());
        }
    }
}
