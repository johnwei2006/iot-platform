package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.model.UpgradeRecord;

import java.util.List;

public interface UpgradeRecordRepository {

    List<UpgradeRecord> findAll(Wrapper<UpgradeRecord> wrapper);

    Page<UpgradeRecord> findPage(Page<UpgradeRecord> page, Wrapper<UpgradeRecord> wrapper);

    UpgradeRecord findById(String id);

    UpgradeRecord findByUpgradeId(String upgradeId);

    UpgradeRecord findByRequestId(String requestId);

    long count(Wrapper<UpgradeRecord> wrapper);

    UpgradeRecord save(UpgradeRecord entity);
}
