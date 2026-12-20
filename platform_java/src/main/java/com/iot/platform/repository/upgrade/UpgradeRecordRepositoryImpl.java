package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.mapper.UpgradeRecordMapper;
import com.iot.platform.model.UpgradeRecord;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class UpgradeRecordRepositoryImpl implements UpgradeRecordRepository {

    private final UpgradeRecordMapper mapper;

    public UpgradeRecordRepositoryImpl(UpgradeRecordMapper mapper) { this.mapper = mapper; }

    @Override
    public List<UpgradeRecord> findAll(Wrapper<UpgradeRecord> wrapper) { return mapper.selectList(wrapper); }

    @Override
    public Page<UpgradeRecord> findPage(Page<UpgradeRecord> page, Wrapper<UpgradeRecord> wrapper) {
        return mapper.selectPage(page, wrapper);
    }

    @Override
    public UpgradeRecord findById(String id) { return mapper.selectById(id); }

    @Override
    public UpgradeRecord findByUpgradeId(String upgradeId) {
        if (upgradeId == null || upgradeId.isEmpty()) return null;
        return mapper.selectOne(Wrappers.<UpgradeRecord>lambdaQuery()
                .eq(UpgradeRecord::getUpgradeId, upgradeId)
                .orderByDesc(UpgradeRecord::getCreateTime)
                .last("LIMIT 1"));
    }

    @Override
    public UpgradeRecord findByRequestId(String requestId) {
        if (requestId == null || requestId.isEmpty()) return null;
        return mapper.selectOne(Wrappers.<UpgradeRecord>lambdaQuery()
                .eq(UpgradeRecord::getRequestId, requestId)
                .orderByDesc(UpgradeRecord::getCreateTime)
                .last("LIMIT 1"));
    }

    @Override
    public long count(Wrapper<UpgradeRecord> wrapper) { return mapper.selectCount(wrapper); }

    @Override
    public UpgradeRecord save(UpgradeRecord entity) {
        Date now = new Date();
        if (entity.getId() == null || entity.getId().isEmpty()) entity.setId(UUID.randomUUID().toString());
        if (entity.getCreateTime() == null) entity.setCreateTime(now);
        if (entity.getIsDeleted() == null) entity.setIsDeleted(0);
        if (entity.getPercent() == null) entity.setPercent(0);
        entity.setUpdateTime(now);
        if (mapper.selectById(entity.getId()) == null) mapper.insert(entity); else mapper.updateById(entity);
        return entity;
    }
}
