package com.iot.platform.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.VideoPresetMapper;
import com.iot.platform.model.VideoPreset;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class VideoPresetRepositoryImpl implements VideoPresetRepository {

    private final VideoPresetMapper mapper;

    public VideoPresetRepositoryImpl(VideoPresetMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<VideoPreset> findByVideoId(String videoId) {
        return mapper.selectList(Wrappers.<VideoPreset>lambdaQuery()
                .eq(VideoPreset::getVideoId, videoId)
                .eq(VideoPreset::getIsDeleted, 0)
                .orderByAsc(VideoPreset::getPresetIndex));
    }

    @Override
    public Optional<VideoPreset> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public VideoPreset findByVideoIdAndIndex(String videoId, int index) {
        return mapper.selectOne(Wrappers.<VideoPreset>lambdaQuery()
                .eq(VideoPreset::getVideoId, videoId)
                .eq(VideoPreset::getPresetIndex, index)
                .eq(VideoPreset::getIsDeleted, 0)
                .last("LIMIT 1"));
    }

    @Override
    public VideoPreset save(VideoPreset preset) {
        Date now = new Date();
        if (preset.getId() == null || preset.getId().isEmpty()) {
            preset.setId(UUID.randomUUID().toString());
            preset.setCreateTime(now);
        }
        if (preset.getIsDeleted() == null) {
            preset.setIsDeleted(0);
        }
        preset.setUpdateTime(now);
        if (mapper.selectById(preset.getId()) == null) {
            mapper.insert(preset);
        } else {
            mapper.updateById(preset);
        }
        return preset;
    }

    @Override
    public void delete(String id, String subject) {
        VideoPreset current = mapper.selectById(id);
        if (current == null || Integer.valueOf(1).equals(current.getIsDeleted())) {
            return;
        }
        current.setIsDeleted(1);
        current.setUpdateBy(subject);
        current.setUpdateTime(new Date());
        mapper.updateById(current);
    }
}
