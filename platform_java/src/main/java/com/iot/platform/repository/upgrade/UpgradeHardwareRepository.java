package com.iot.platform.repository.upgrade;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.model.UpgradeHardware;

import java.util.List;

public interface UpgradeHardwareRepository {

    List<UpgradeHardware> findAll(Wrapper<UpgradeHardware> wrapper);

    Page<UpgradeHardware> findPage(Page<UpgradeHardware> page, Wrapper<UpgradeHardware> wrapper);

    UpgradeHardware findById(String id);

    long count(Wrapper<UpgradeHardware> wrapper);

    UpgradeHardware save(UpgradeHardware entity);
}
