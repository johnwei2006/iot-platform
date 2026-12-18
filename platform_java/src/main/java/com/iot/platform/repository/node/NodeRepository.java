package com.iot.platform.repository.node;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.Node;

import java.util.List;
import java.util.Optional;

/** 节点数据访问接口。 */
public interface NodeRepository {

    Optional<Node> findByNodeCode(String nodeCode);

    List<Node> findAll();

    List<Node> findAll(Wrapper<Node> wrapper);

    /**
     * 按机构编码前缀查询（含下级机构，机构码 6-2-2 层级）。
     *
     * @param orgCode 机构码前缀；为空（null/空串）时返回空列表，避免 LIKE ''%' 退化为全量
     */
    List<Node> findByOrgCodePrefix(String orgCode);

    boolean existsByCode(String code, String excludeId);

    String maxCodeByPrefix(String prefix);

    Optional<Node> findById(String id);

    Node save(Node node);

    /** 节点上报状态维护用：把挂靠在指定网关（deviceId/gateway_code 集合）下且仍在线的节点批量置离线。 */
    int markOfflineByGatewayCodes(java.util.Collection<String> gatewayCodes);

    /** 离线兜底：把 online=1 但 last_report_time 为空或早于 cutoff 的节点批量置离线。 */
    int markOfflineStale(java.util.Date cutoff);

    /** 当前 offline 节点编码集合（is_deleted=0），用于向控制设备传导离线状态。 */
    java.util.List<String> findOfflineNodeCodes();

    void deleteById(String id);
}
