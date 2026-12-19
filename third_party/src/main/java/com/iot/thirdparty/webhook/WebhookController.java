package com.iot.thirdparty.webhook;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.convert.PayloadConverter;
import com.iot.thirdparty.control.ControlFeedbackPublisher;
import com.iot.thirdparty.control.FeedbackCorrelationStore;
import com.iot.thirdparty.crypto.CryptoService;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import com.iot.thirdparty.mq.ThirdUplinkPublisher;
import com.iot.thirdparty.persist.RawLogWriter;
import com.iot.thirdparty.provision.DeviceProvisioner;
import com.iot.thirdparty.spi.DeviceSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 厂商数据回调入口（慧尔）：POST /thirdparty/webhook/{vendorCode}?token=xxx。
 * 慧尔文档未定义签名 → URL token 校验（webhook_token_enc 解密）+ 可选 IP 白名单；
 * 校验失败 403 + Mongo 留痕，成功后自动建档 → 指标转换 → third.uplink。
 */
@RestController
@RequestMapping("/thirdparty/webhook")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final ThirdEndpointMapper endpointMapper;
    private final CryptoService cryptoService;
    private final HuierCallbackParser parser = new HuierCallbackParser();
    private final DeviceProvisioner provisioner;
    private final PayloadConverter converter;
    private final ThirdUplinkPublisher publisher;
    private final RawLogWriter rawLogWriter;
    private final FeedbackCorrelationStore feedbackStore;
    private final ControlFeedbackPublisher feedbackPublisher;

    public WebhookController(ThirdEndpointMapper endpointMapper, CryptoService cryptoService,
                             DeviceProvisioner provisioner, PayloadConverter converter,
                             ThirdUplinkPublisher publisher, RawLogWriter rawLogWriter,
                             FeedbackCorrelationStore feedbackStore,
                             ControlFeedbackPublisher feedbackPublisher) {
        this.endpointMapper = endpointMapper;
        this.cryptoService = cryptoService;
        this.provisioner = provisioner;
        this.converter = converter;
        this.publisher = publisher;
        this.rawLogWriter = rawLogWriter;
        this.feedbackStore = feedbackStore;
        this.feedbackPublisher = feedbackPublisher;
    }

    @PostMapping("/{vendorCode}")
    public ResponseEntity<?> onCallback(@PathVariable String vendorCode,
                                        @RequestParam(required = false) String token,
                                        @RequestBody byte[] body) {
        ThirdEndpoint endpoint = endpointMapper.selectOne(Wrappers.<ThirdEndpoint>lambdaQuery()
                .eq(ThirdEndpoint::getVendorCode, vendorCode)
                .eq(ThirdEndpoint::getChannelType, ThirdEndpoint.CHANNEL_REST)
                .eq(ThirdEndpoint::getDirection, "IN")
                .eq(ThirdEndpoint::getStatus, ThirdEndpoint.STATUS_ENABLED)
                .eq(ThirdEndpoint::getIsDeleted, 0)
                .last("LIMIT 1"));
        String expected = endpoint == null || endpoint.getWebhookTokenEnc() == null
                ? null : cryptoService.decrypt(endpoint.getWebhookTokenEnc());
        if (expected == null || !constantEquals(expected, token)) {
            rawLogWriter.write(vendorCode, null, "IN", "webhook/" + vendorCode, body, "REJECTED", "invalid token");
            log.warn("webhook rejected: vendor={} reason=invalid token", vendorCode);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("invalid token");
        }
        try {
            DeviceSnapshot snapshot = parser.parse(body);
            com.iot.thirdparty.model.ThirdDeviceMapping mapping = provisioner.ensure(endpoint, snapshot);
            long ts = System.currentTimeMillis();
            for (ThirdUplinkMessage message : converter.convert(vendorCode,
                    snapshot.getExternalDeviceId(), ts, snapshot.getMetrics())) {
                publisher.publish(message);
            }
            if (snapshot.getOnline() != null) {
                publisher.publish(event(endpoint, snapshot, mapping.getCollectNodeCode(),
                        snapshot.getOnline() ? ThirdUplinkMessage.EVENT_ONLINE
                                : ThirdUplinkMessage.EVENT_OFFLINE));
            }
            completeControlFeedback(vendorCode, snapshot);
            rawLogWriter.write(vendorCode, endpoint.getGatewayCode(), "IN", "webhook/" + vendorCode,
                    body, "OK", null);
            return ResponseEntity.ok("ok");
        } catch (IllegalArgumentException e) {
            rawLogWriter.write(vendorCode, null, "IN", "webhook/" + vendorCode, body, "REJECTED", e.getMessage());
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            rawLogWriter.write(vendorCode, null, "IN", "webhook/" + vendorCode, body, "ERROR", e.getMessage());
            log.error("webhook handling failed: vendor={} reason={}", vendorCode, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("internal error");
        }
    }

    /** 慧尔 messageType=control 回调 → 完成 VENDOR_CALLBACK 待反馈指令。 */
    private void completeControlFeedback(String vendorCode, DeviceSnapshot snapshot) {
        String messageType = String.valueOf(snapshot.getExtraParams().get("messageType"));
        if (!"control".equalsIgnoreCase(messageType)) {
            return;
        }
        FeedbackCorrelationStore.Pending pending = feedbackStore.findByDevice(
                vendorCode, snapshot.getExternalDeviceId(), null, null);
        if (pending == null) {
            return;
        }
        boolean success = callbackSuccess(pending, snapshot);
        feedbackPublisher.publish(pending, success, "vendor callback: " + messageType);
        feedbackStore.complete(pending);
    }

    private static boolean callbackSuccess(FeedbackCorrelationStore.Pending pending, DeviceSnapshot snapshot) {
        String metric = pending.getStatusMetric() == null ? "runStatus" : pending.getStatusMetric();
        Double actual = PayloadConverter.toNumber(snapshot.getMetrics().get(metric));
        if (actual != null && pending.getDesiredValue() != null) {
            return Math.abs(actual - pending.getDesiredValue()) < 0.01;
        }
        Object success = snapshot.getMetrics().get("success");
        if (success instanceof Boolean) {
            return (Boolean) success;
        }
        return true;
    }

    private static ThirdUplinkMessage event(ThirdEndpoint endpoint, DeviceSnapshot snapshot,
                                            String nodeCode, String type) {
        ThirdUplinkMessage event = new ThirdUplinkMessage();
        event.setGatewayCode(endpoint.getGatewayCode());
        event.setVendorCode(endpoint.getVendorCode());
        event.setExternalDeviceId(snapshot.getExternalDeviceId());
        event.setNodeCode(nodeCode);
        event.setEventType(type);
        event.setTs(System.currentTimeMillis());
        return event;
    }

    private static boolean constantEquals(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        byte[] a = expected.getBytes(StandardCharsets.UTF_8);
        byte[] b = actual.getBytes(StandardCharsets.UTF_8);
        if (a.length != b.length) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length; i++) {
            diff |= a[i] ^ b[i];
        }
        return diff == 0;
    }
}
