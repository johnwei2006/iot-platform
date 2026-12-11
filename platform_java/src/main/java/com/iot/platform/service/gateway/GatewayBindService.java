package com.iot.platform.service.gateway;

import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayBindLog;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.springframework.stereotype.Service;

/**
 * 网关归属绑定服务。
 *
 * <p>绑定采用条件更新（仅当 org_code 为空时生效）保证并发安全：
 * 多个用户同时扫同一二维码时只有一个请求绑定成功，其余得到"已被绑定"。
 * 成功后写一条 iot_gateway_bind_log 事件。
 */
@Service
public class GatewayBindService {

    public static final String ERROR_NOT_FOUND = "gateway not found: ";
    public static final String ERROR_ALREADY_BOUND = "gateway already bound";

    private final GatewayRepository gatewayRepository;
    private final GatewayBindLogService bindLogService;

    public GatewayBindService(GatewayRepository gatewayRepository, GatewayBindLogService bindLogService) {
        this.gatewayRepository = gatewayRepository;
        this.bindLogService = bindLogService;
    }

    /** 网关当前绑定信息（供 internal 查询：存在性与未绑定校验）。 */
    public Gateway getByCode(String gatewayCode) {
        return gatewayRepository.findByDeviceId(gatewayCode)
                .orElseThrow(() -> new IllegalArgumentException(ERROR_NOT_FOUND + gatewayCode));
    }

    /**
     * 绑定网关到机构。
     * @param operatorType USER / WECHAT
     * @param operatorId userId（USER）或 openid（WECHAT）
     * @return 绑定后的网关
     * @throws IllegalArgumentException 网关不存在
     * @throws IllegalStateException 网关已被绑定
     */
    public Gateway bind(String gatewayCode, String orgCode, String operatorType, String operatorId) {
        if (gatewayCode == null || gatewayCode.trim().isEmpty()) {
            throw new IllegalArgumentException("gatewayCode is required");
        }
        if (orgCode == null || orgCode.trim().isEmpty()) {
            throw new IllegalArgumentException("orgCode is required");
        }
        Gateway gateway = getByCode(gatewayCode.trim());
        String ownerUserId = GatewayBindLog.OPERATOR_USER.equals(operatorType) ? operatorId : null;
        int rows = gatewayRepository.bindOrg(gatewayCode.trim(), orgCode.trim(), ownerUserId);
        if (rows == 0) {
            throw new IllegalStateException(ERROR_ALREADY_BOUND);
        }
        GatewayBindLog entry = new GatewayBindLog();
        entry.setGatewayId(gateway.getId());
        entry.setGatewayCode(gatewayCode.trim());
        entry.setOrgCode(orgCode.trim());
        entry.setOperatorType(operatorType);
        entry.setOperatorId(operatorId == null ? "" : operatorId);
        bindLogService.record(entry);
        return gatewayRepository.findByDeviceId(gatewayCode.trim()).orElse(gateway);
    }
}
