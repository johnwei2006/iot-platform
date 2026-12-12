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

    void deleteById(String id);
}
