package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.model.Gateway;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.Date;

/**
 * 0x04 时间同步申请：网关发起的空报文（uplink_callback）。
 *
 * <p>平台在收到 0x04 后立即回 0x03 时间同步反馈（6 个 u8 字段），并回显同一 eventId 作为业务关联；
 * messageId 保持 0，由 ProxyTcp 分配传输层标识。0x03 没有网关业务响应，传输层 ACK 即闭环。
 * 时间字段使用固件约定：year 为两位（如 2026 记 26，网关按 20YY 解读），与 0x06 rtcTime 解码一致。
 * 同时刷新网关的 lastTimeSyncAt，与网关上线/离线状态处理（GatewayOnlineHandler）位于同一上行管道。
 */
@Component
public class GatewayTimeSyncRequestProtocolService extends AbstractUplinkProtocolService {

    private static final Logger log = LoggerFactory.getLogger(GatewayTimeSyncRequestProtocolService.class);

    private final GatewayTimeSyncResponseProtocolService timeSyncResponseService;
    private final GatewayRepository gatewayRepository;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Clock clock;

    @Autowired
    public GatewayTimeSyncRequestProtocolService(GatewayTimeSyncResponseProtocolService timeSyncResponseService,
                                                 GatewayRepository gatewayRepository) {
        this(timeSyncResponseService, gatewayRepository, Clock.systemDefaultZone());
    }

    /** 测试用：可注入固定 Clock。 */
    GatewayTimeSyncRequestProtocolService(GatewayTimeSyncResponseProtocolService timeSyncResponseService,
                                          GatewayRepository gatewayRepository, Clock clock) {
        super(ServiceType.GATEWAY_TIME_SYNC_REQUEST);
        this.timeSyncResponseService = timeSyncResponseService;
        this.gatewayRepository = gatewayRepository;
        this.clock = clock;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        if (message == null || message.getGatewayId() == null || message.getGatewayId().isEmpty()) {
            return ProcessResult.skipped("0x04 without gatewayId");
        }
        ZonedDateTime now = ZonedDateTime.now(clock);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("year", now.getYear() % 100);
        decoded.put("month", now.getMonthValue());
        decoded.put("date", now.getDayOfMonth());
        decoded.put("hour", now.getHour());
        decoded.put("minute", now.getMinute());
        decoded.put("second", now.getSecond());

        DownlinkMessage downlink = new DownlinkMessage();
        downlink.setGatewayId(message.getGatewayId());
        downlink.setEventId(message.getEventId());
        downlink.setMessageId(0);
        downlink.setServiceDataDecoded(decoded);

        // 失败时异常向上抛出，由 BusinessDispatcherHandler 捕获降级，不影响上行 ACK。
        timeSyncResponseService.process(downlink);
        markTimeSync(message.getGatewayId(), now);

        log.info("gateway time sync handled: deviceId={} eventId={} responded 0x03 time={} (uplink pipeline, "
                        + "same log stream as gateway online/offline)",
                message.getGatewayId(), message.getEventId(), decoded);
        return ProcessResult.success(1, 0);
    }

    /** 刷新网关最近校时时间；记录缺失时只告警不新建，避免与 GatewayOnlineHandler 抢写。 */
    private void markTimeSync(String deviceId, ZonedDateTime now) {
        Gateway gateway = gatewayRepository.findByDeviceId(deviceId).orElse(null);
        if (gateway == null) {
            log.warn("gateway time sync skipped persist: gateway record not found deviceId={}", deviceId);
            return;
        }
        gateway.setLastTimeSyncAt(Date.from(now.toInstant()));
        gateway.setUpdatedAt(new Date());
        gatewayRepository.save(gateway);
    }
}
