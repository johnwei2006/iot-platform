package com.iot.platform.service.gateway;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.repository.gateway.GatewayOnlineLogRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/**
 * 网关 TCP 上下线历史服务。
 *
 * <p>事件由 ProxyTcp 通过 MQ（iot.exchange / proxy.connection）转发：
 * ONLINE 在首个上行（recordConnection，按连接去重）触发；OFFLINE 在 TCP 断开（channelInactive）触发。
 * OFFLINE 事件同时把 iot_gateway.status 置为 OFFLINE（此前状态只升不降的缺口）；
 * ONLINE 状态刷新仍由上行管道的 GatewayOnlineHandler 负责，此处不重复写。
 */
@Service
public class GatewayOnlineLogService {

    private static final Logger log = LoggerFactory.getLogger(GatewayOnlineLogService.class);

    private final GatewayOnlineLogRepository logRepository;
    private final GatewayRepository gatewayRepository;

    public GatewayOnlineLogService(GatewayOnlineLogRepository logRepository,
                                   GatewayRepository gatewayRepository) {
        this.logRepository = logRepository;
        this.gatewayRepository = gatewayRepository;
    }

    /** 记录一条上下线事件；OFFLINE 事件联动网关状态。 */
    public GatewayOnlineLog record(GatewayOnlineLog entry) {
        if (entry.getEventTime() == null) {
            entry.setEventTime(new Date());
        }
        logRepository.save(entry);
        if (GatewayOnlineLog.EVENT_OFFLINE.equals(entry.getEventType())) {
            markOffline(entry.getGatewayCode(), entry.getEventTime());
        }
        log.info("gateway online log recorded: gateway={} eventType={} connectType={} ip={} port={} eventTime={}",
                entry.getGatewayCode(), entry.getEventType(), entry.getConnectType(),
                entry.getIp(), entry.getPort(), entry.getEventTime());
        return entry;
    }

    /** OFFLINE 事件联动：仅当网关存在时置 OFFLINE；找不到时告警不新建（避免与上行链路抢写）。 */
    private void markOffline(String gatewayCode, Date eventTime) {
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            return;
        }
        Gateway gateway = gatewayRepository.findByDeviceId(gatewayCode).orElse(null);
        if (gateway == null) {
            log.warn("gateway offline log skipped status update: gateway record not found {}", gatewayCode);
            return;
        }
        gateway.setStatus("OFFLINE");
        gateway.setUpdatedAt(new Date());
        gatewayRepository.save(gateway);
    }

    /** 按 gatewayCode 时间倒序分页查询；gatewayCode 为空时查询全部（调用方需先做数据权限过滤）。 */
    public List<GatewayOnlineLog> list(String gatewayCode, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 500);
        var q = Wrappers.<GatewayOnlineLog>lambdaQuery();
        if (gatewayCode != null && !gatewayCode.isEmpty()) {
            q.eq(GatewayOnlineLog::getGatewayCode, gatewayCode);
        }
        q.orderByDesc(GatewayOnlineLog::getEventTime)
                .last("LIMIT " + safeSize + " OFFSET " + (long) (safePage - 1) * safeSize);
        return logRepository.findAll(q);
    }

    public long count(String gatewayCode) {
        var q = Wrappers.<GatewayOnlineLog>lambdaQuery();
        if (gatewayCode != null && !gatewayCode.isEmpty()) {
            q.eq(GatewayOnlineLog::getGatewayCode, gatewayCode);
        }
        return logRepository.count(q);
    }
}
