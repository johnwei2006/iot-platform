package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.UpgradeRecordStep;

import java.util.List;

public interface UpgradeRecordStepRepository {

    List<UpgradeRecordStep> findAll(Wrapper<UpgradeRecordStep> wrapper);

    int nextSeq(String recordId);

    UpgradeRecordStep save(UpgradeRecordStep step);
}
