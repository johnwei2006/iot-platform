package com.iot.platform.service;

import com.iot.platform.model.Area;
import com.iot.platform.repository.AreaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/** 区域服务：写操作保留归属信息，更新仅允许名称与标注面积。 */
@Service
public class AreaService {

    @Autowired
    private AreaRepository repository;

    /** 全量列表。 */
    public List<Area> list() {
        return repository.findAll();
    }

    /**
     * 按机构过滤区域列表（机构维度数据权限）。
     *
     * @param orgPrefix 机构码前缀；null 表示不限机构（超级管理员），空串表示账号未绑定机构
     * @return 可见区域列表；未绑定机构时返回空列表（fail-closed）
     */
    public List<Area> listByOrg(String orgPrefix) {
        if (orgPrefix == null) {
            return list();
        }
        String prefix = orgPrefix.trim();
        if (prefix.isEmpty()) {
            return List.of();
        }
        return repository.findByOrgCodePrefix(prefix);
    }

    public Optional<Area> get(String id) {
        return repository.findById(id);
    }

    public Area create(Area area, String subject, String creatorOrgCode) {
        Date now = new Date();
        area.setCreateTime(now);
        area.setUpdateTime(now);
        area.setCreateBy(subject);
        area.setUpdateBy(subject);
        area.setOwnerUserId(subject);
        if (area.getOrgCode() == null || area.getOrgCode().trim().isEmpty()) {
            area.setOrgCode(creatorOrgCode);
        }
        if (area.getIsDeleted() == null) {
            area.setIsDeleted(0);
        }
        return repository.save(area);
    }

    /** 编辑场景只允许修改区域名称与标注面积；边界与绘制面积只读。 */
    public Area update(String id, Area patch) {
        Area existing = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("区域不存在"));
        if (patch.getAreaName() != null && !patch.getAreaName().trim().isEmpty()) {
            existing.setAreaName(patch.getAreaName());
        }
        BigDecimal label = patch.getLabelAreaMu();
        if (label != null) {
            existing.setLabelAreaMu(label);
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
