package com.iot.platform.repository;

import com.iot.platform.model.VideoPreset;

import java.util.List;
import java.util.Optional;

/** 视频预置点仓储。 */
public interface VideoPresetRepository {

    List<VideoPreset> findByVideoId(String videoId);

    Optional<VideoPreset> findById(String id);

    VideoPreset findByVideoIdAndIndex(String videoId, int index);

    VideoPreset save(VideoPreset preset);

    void delete(String id, String subject);
}
