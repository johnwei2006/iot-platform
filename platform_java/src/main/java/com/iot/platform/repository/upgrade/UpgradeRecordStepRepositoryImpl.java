package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.UpgradeRecordStepMapper;
import com.iot.platform.model.UpgradeRecordStep;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class UpgradeRecordStepRepositoryImpl implements UpgradeRecordStepRepository {

    private final UpgradeRecordStepMapper mapper;

    public UpgradeRecordStepRepositoryImpl(UpgradeRecordStepMapper mapper) { this.mapper = mapper; }

    @Override
    public List<UpgradeRecordStep> findAll(Wrapper<UpgradeRecordStep> wrapper) { return mapper.selectList(wrapper); }

    @Override
    public int nextSeq(String recordId) {
        Long count = mapper.selectCount(Wrappers.<UpgradeRecordStep>lambdaQuery()
                .eq(UpgradeRecordStep::getRecordId, recordId));
        return count == null ? 1 : count.intValue() + 1;
    }

    @Override
    public UpgradeRecordStep save(UpgradeRecordStep step) {
        Date now = new Date();
        if (step.getId() == null || step.getId().isEmpty()) step.setId(UUID.randomUUID().toString());
        if (step.getCreateTime() == null) step.setCreateTime(now);
        if (mapper.selectById(step.getId()) == null) mapper.insert(step); else mapper.updateById(step);
        return step;
    }
}
