package com.iot.platform.repository;

import com.iot.platform.model.Video;

import java.util.List;
import java.util.Optional;

public interface VideoRepository {

    /** 按机构前缀查询可见的视频设备（orgCode 为空表示不限机构）。 */
    List<Video> findByOrgCodePrefix(String orgCode);

    /** 按主键查询。 */
    Optional<Video> findById(String id);

    /** 新增或更新。 */
    Video save(Video video);
}
