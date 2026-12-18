package com.iot.platform.repository.node;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.NodeMapper;
import com.iot.platform.model.Node;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public class NodeRepositoryImpl implements NodeRepository {

    private final NodeMapper mapper;

    public NodeRepositoryImpl(NodeMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Node> findByNodeCode(String nodeCode) {
        return Optional.ofNullable(mapper.selectOne(
                Wrappers.<Node>lambdaQuery().eq(Node::getNodeCode, nodeCode)));
    }

    @Override
    public List<Node> findAll() {
        return mapper.selectList(Wrappers.<Node>lambdaQuery().eq(Node::getIsDeleted, 0));
    }

    @Override
    public List<Node> findAll(Wrapper<Node> wrapper) {
        return mapper.selectList(wrapper);
    }

    @Override
    public List<Node> findByOrgCodePrefix(String orgCode) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            return List.of();
        }
        return mapper.selectList(Wrappers.<Node>lambdaQuery()
                .likeRight(Node::getOrgCode, orgCode.trim())
                .eq(Node::getIsDeleted, 0));
    }

    @Override
    public boolean existsByCode(String code, String excludeId) {
        boolean excluded = excludeId != null && !excludeId.isBlank();
        return mapper.selectCount(Wrappers.<Node>lambdaQuery()
                .eq(Node::getNodeCode, code)
                .ne(excluded, Node::getId, excludeId)) > 0;
    }

    @Override
    public String maxCodeByPrefix(String prefix) {
        List<Node> rows = mapper.selectList(Wrappers.<Node>lambdaQuery()
                .likeRight(Node::getNodeCode, prefix)
                .orderByDesc(Node::getNodeCode)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0).getNodeCode();
    }

    @Override
    public Optional<Node> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public Node save(Node node) {
        if (node.getId() == null || node.getId().isEmpty()) {
            node.setId(UUID.randomUUID().toString());
        }
        if (mapper.selectById(node.getId()) == null) {
            mapper.insert(node);
        } else {
            mapper.updateById(node);
        }
        return node;
    }

    @Override
    public int markOfflineByGatewayCodes(Collection<String> gatewayCodes) {
        if (gatewayCodes == null || gatewayCodes.isEmpty()) {
            return 0;
        }
        return mapper.update(null, Wrappers.<Node>lambdaUpdate()
                .set(Node::getOnline, 0)
                .eq(Node::getOnline, 1)
                .in(Node::getGatewayCode, gatewayCodes));
    }

    @Override
    public int markOfflineStale(Date cutoff) {
        return mapper.update(null, Wrappers.<Node>lambdaUpdate()
                .set(Node::getOnline, 0)
                .eq(Node::getOnline, 1)
                .and(w -> w.lt(Node::getLastReportTime, cutoff).or().isNull(Node::getLastReportTime)));
    }

    @Override
    public List<String> findOfflineNodeCodes() {
        return mapper.selectList(Wrappers.<Node>lambdaQuery()
                        .select(Node::getNodeCode)
                        .eq(Node::getOnline, 0)
                        .eq(Node::getIsDeleted, 0))
                .stream()
                .map(Node::getNodeCode)
                .filter(code -> code != null && !code.isBlank())
                .toList();
    }

    @Override
    public void deleteById(String id) {
        mapper.update(null, new LambdaUpdateWrapper<Node>()
                .eq(Node::getId, id).set(Node::getIsDeleted, 1));
    }
}
