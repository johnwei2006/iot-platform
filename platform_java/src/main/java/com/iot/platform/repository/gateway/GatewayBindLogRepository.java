package com.iot.platform.repository.gateway;

import com.iot.platform.model.GatewayBindLog;

/** 网关绑定事件数据访问接口（MyBatis-Plus 适配器实现）。 */
public interface GatewayBindLogRepository {

    GatewayBindLog save(GatewayBindLog log);
}
