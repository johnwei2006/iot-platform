package com.iot.platform.repository.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.GatewayOnlineLog;

import java.util.List;

/** 网关上下线历史数据访问接口（MyBatis-Plus 适配器实现）。 */
public interface GatewayOnlineLogRepository {

    List<GatewayOnlineLog> findAll(Wrapper<GatewayOnlineLog> wrapper);

    GatewayOnlineLog save(GatewayOnlineLog log);

    long count(Wrapper<GatewayOnlineLog> wrapper);
}
