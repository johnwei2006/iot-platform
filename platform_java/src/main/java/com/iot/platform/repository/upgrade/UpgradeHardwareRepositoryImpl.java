package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.mapper.UpgradeHardwareMapper;
import com.iot.platform.model.UpgradeHardware;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class UpgradeHardwareRepositoryImpl implements UpgradeHardwareRepository {

    private final UpgradeHardwareMapper mapper;

    public UpgradeHardwareRepositoryImpl(UpgradeHardwareMapper mapper) { this.mapper = mapper; }

    @Override
    public List<UpgradeHardware> findAll(Wrapper<UpgradeHardware> wrapper) { return mapper.selectList(wrapper); }

    @Override
    public Page<UpgradeHardware> findPage(Page<UpgradeHardware> page, Wrapper<UpgradeHardware> wrapper) {
        return mapper.selectPage(page, wrapper);
    }

    @Override
    public UpgradeHardware findById(String id) { return mapper.selectById(id); }

    @Override
    public long count(Wrapper<UpgradeHardware> wrapper) { return mapper.selectCount(wrapper); }

    @Override
    public UpgradeHardware save(UpgradeHardware entity) {
        Date now = new Date();
        if (entity.getId() == null || entity.getId().isEmpty()) entity.setId(UUID.randomUUID().toString());
        if (entity.getCreateTime() == null) entity.setCreateTime(now);
        if (entity.getIsDeleted() == null) entity.setIsDeleted(0);
        if (entity.getStatus() == null || entity.getStatus().isEmpty()) entity.setStatus(UpgradeHardware.ENABLED);
        entity.setUpdateTime(now);
        if (mapper.selectById(entity.getId()) == null) mapper.insert(entity); else mapper.updateById(entity);
        return entity;
    }
}
