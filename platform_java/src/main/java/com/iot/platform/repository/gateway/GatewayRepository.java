package com.iot.platform.repository.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.Gateway;

import java.util.List;
import java.util.Optional;

/** 设备数据访问接口（MyBatis-Plus 适配器实现）。 */
public interface GatewayRepository {

    Optional<Gateway> findByDeviceId(String deviceId);

    List<Gateway> findByStatus(String status);

    List<Gateway> findAll();

    /** 按数据权限条件查询（null 或空 wrapper 表示不过滤）。 */
    List<Gateway> findAll(Wrapper<Gateway> wrapper);

    /**
     * 按机构编码前缀查询（含下级机构，机构码 6-2-2 层级）。
     *
     * @param orgCode 机构码前缀；为空（null/空串）时返回空列表，避免 LIKE ''%' 退化为全量
     */
    List<Gateway> findByOrgCodePrefix(String orgCode);

    /** 编码是否存在（COUNT 查询，可选排除自身）。 */
    boolean existsByCode(String code, String excludeId);

    /** 指定前缀的最大编码（一次查询，替代全量拉取）。 */
    String maxCodeByPrefix(String prefix);

    Optional<Gateway> findById(String id);

    Gateway save(Gateway device);

    /**
     * 绑定归属：仅当网关尚未绑定（org_code 为空）时更新成功，返回影响行数。
     * 条件更新保证并发扫码绑定时只有一个请求生效。
     */
    int bindOrg(String gatewayCode, String orgCode, String ownerUserId);

    /**
     * 离线兜底：把状态仍为 ONLINE 但 last_seen 早于 cutoff 的网关批量置 OFFLINE。
     *
     * <p>TCP 断开事件（ProxyTcp -> MQ）是离线的第一来源；该扫描仅兜底事件丢失
     * （ProxyTcp/平台重启、MQ 异常）导致 DB 永远 ONLINE 的场景。
     *
     * @return 影响行数
     */
    int markOfflineStale(java.util.Date cutoff);

    void deleteById(String id);
}
