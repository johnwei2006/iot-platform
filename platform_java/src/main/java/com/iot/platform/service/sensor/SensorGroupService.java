package com.iot.platform.service.sensor;

import com.iot.platform.model.SensorGroup;
import com.iot.platform.repository.sensor.SensorGroupRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Optional;

/** 传感器组合服务：写操作保留归属信息。 */
@Service
public class SensorGroupService {

    @Autowired
    private SensorGroupRepository repository;

    /** 全量列表。 */
    public List<SensorGroup> list() {
        return repository.findAll();
    }

    public Optional<SensorGroup> get(String id) {
        return repository.findById(id);
    }

    public SensorGroup create(SensorGroup group, String subject, String creatorOrgCode) {
        Date now = new Date();
        group.setCreateTime(now);
        group.setUpdateTime(now);
        group.setCreateBy(subject);
        group.setUpdateBy(subject);
        group.setOwnerUserId(subject);
        if (group.getOrgCode() == null || group.getOrgCode().trim().isEmpty()) {
            group.setOrgCode(creatorOrgCode);
        }
        if (group.getIsDeleted() == null) {
            group.setIsDeleted(0);
        }
        return repository.save(group);
    }

    public SensorGroup update(String id, SensorGroup patch) {
        SensorGroup existing = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("组合不存在"));
        if (patch.getGroupName() != null && !patch.getGroupName().trim().isEmpty()) {
            existing.setGroupName(patch.getGroupName());
        }
        if (patch.getSensorCodes() != null) {
            existing.setSensorCodes(patch.getSensorCodes());
        }
        if (patch.getDescription() != null) {
            existing.setDescription(patch.getDescription());
        }
        if (patch.getUpdateBy() != null && !patch.getUpdateBy().trim().isEmpty()) {
            existing.setUpdateBy(patch.getUpdateBy());
        }
        existing.setUpdateTime(new Date());
        return repository.save(existing);
    }

    public void delete(String id) {
        repository.deleteById(id);
    }
}
