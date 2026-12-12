package com.iot.platform.repository;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.Area;

import java.util.List;
import java.util.Optional;

public interface AreaRepository {
    List<Area> findAll();

    List<Area> findAll(Wrapper<Area> wrapper);

    /**
     * 按机构编码前缀查询（含下级机构，机构码 6-2-2 层级）。
     *
     * @param orgCode 机构码前缀；为空（null/空串）时返回空列表，避免 LIKE ''%' 退化为全量
     */
    List<Area> findByOrgCodePrefix(String orgCode);

    Optional<Area> findById(String id);

    Area save(Area area);

    void deleteById(String id);
}
