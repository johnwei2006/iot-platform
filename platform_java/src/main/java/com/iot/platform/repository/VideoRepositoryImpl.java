package com.iot.platform.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.VideoMapper;
import com.iot.platform.model.Video;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class VideoRepositoryImpl implements VideoRepository {

    private final VideoMapper mapper;

    public VideoRepositoryImpl(VideoMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<Video> findByOrgCodePrefix(String orgCode) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            return mapper.selectList(Wrappers.<Video>lambdaQuery()
                    .eq(Video::getIsDeleted, 0)
                    .orderByAsc(Video::getSort)
                    .orderByAsc(Video::getCreateTime));
        }
        return mapper.selectList(Wrappers.<Video>lambdaQuery()
                .likeRight(Video::getOrgCode, orgCode.trim())
                .eq(Video::getIsDeleted, 0)
                .orderByAsc(Video::getSort)
                .orderByAsc(Video::getCreateTime));
    }

    @Override
    public Optional<Video> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public Video findBySourceCode(String sourceCode) {
        if (sourceCode == null || sourceCode.trim().isEmpty()) {
            return null;
        }
        return mapper.selectOne(Wrappers.<Video>lambdaQuery()
                .eq(Video::getSourceCode, sourceCode.trim())
                .eq(Video::getIsDeleted, 0)
                .last("LIMIT 1"));
    }

    @Override
    public Video save(Video video) {
        if (video.getId() == null || video.getId().isEmpty()) {
            video.setId(UUID.randomUUID().toString());
        }
        if (video.getIsDeleted() == null) {
            video.setIsDeleted(0);
        }
        if (mapper.selectById(video.getId()) == null) {
            mapper.insert(video);
        } else {
            mapper.updateById(video);
        }
        return video;
    }
}
