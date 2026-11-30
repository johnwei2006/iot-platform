package com.iot.platform.repository.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.model.GatewayInfoHistory;

import java.util.List;

public interface GatewayInfoHistoryRepository {

    List<GatewayInfoHistory> findAll(Wrapper<GatewayInfoHistory> wrapper);

    IPage<GatewayInfoHistory> findPage(Page<GatewayInfoHistory> page, Wrapper<GatewayInfoHistory> wrapper);

    /** 网关最新一条信息上报（含最新信息值，iot_gateway 不再冗余保存这些字段）。 */
    GatewayInfoHistory findLatestByGatewayCode(String gatewayCode);

    GatewayInfoHistory save(GatewayInfoHistory record);
}
