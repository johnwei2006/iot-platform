package com.iot.platform.service.gateway;

import com.iot.platform.model.GatewayBindLog;
import com.iot.platform.repository.gateway.GatewayBindLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** 网关归属绑定事件服务：绑定成功后记录一条事件（操作者、机构、时间）。 */
@Service
public class GatewayBindLogService {

    private static final Logger log = LoggerFactory.getLogger(GatewayBindLogService.class);

    private final GatewayBindLogRepository logRepository;

    public GatewayBindLogService(GatewayBindLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    /** 记录一条绑定事件；action 默认 BIND。 */
    public GatewayBindLog record(GatewayBindLog entry) {
        if (entry.getAction() == null || entry.getAction().isEmpty()) {
            entry.setAction(GatewayBindLog.ACTION_BIND);
        }
        logRepository.save(entry);
        log.info("gateway bind log recorded: gateway={} action={} org={} operatorType={} operatorId={}",
                entry.getGatewayCode(), entry.getAction(), entry.getOrgCode(),
                entry.getOperatorType(), entry.getOperatorId());
        return entry;
    }
}
