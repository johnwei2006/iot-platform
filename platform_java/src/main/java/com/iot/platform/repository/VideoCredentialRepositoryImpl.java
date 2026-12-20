package com.iot.platform.repository;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.VideoCredentialMapper;
import com.iot.platform.model.VideoCredential;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class VideoCredentialRepositoryImpl implements VideoCredentialRepository {

    private final VideoCredentialMapper mapper;

    public VideoCredentialRepositoryImpl(VideoCredentialMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<VideoCredential> findByOrgCodePrefix(String orgCode) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            return mapper.selectList(Wrappers.<VideoCredential>lambdaQuery()
                    .eq(VideoCredential::getIsDeleted, 0)
                    .orderByAsc(VideoCredential::getOrgCode)
                    .orderByAsc(VideoCredential::getFirm));
        }
        return mapper.selectList(Wrappers.<VideoCredential>lambdaQuery()
                .likeRight(VideoCredential::getOrgCode, orgCode.trim())
                .eq(VideoCredential::getIsDeleted, 0)
                .orderByAsc(VideoCredential::getFirm));
    }

    @Override
    public VideoCredential findByOrgCodeAndFirm(String orgCode, Integer firm) {
        if (orgCode == null || orgCode.trim().isEmpty() || firm == null) {
            return null;
        }
        return mapper.selectOne(Wrappers.<VideoCredential>lambdaQuery()
                .eq(VideoCredential::getOrgCode, orgCode.trim())
                .eq(VideoCredential::getFirm, firm)
                .eq(VideoCredential::getIsDeleted, 0)
                .orderByDesc(VideoCredential::getUpdateTime)
                .last("LIMIT 1"));
    }

    @Override
    public Optional<VideoCredential> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public VideoCredential save(VideoCredential credential) {
        Date now = new Date();
        if (credential.getId() == null || credential.getId().isEmpty()) {
            credential.setId(UUID.randomUUID().toString());
            credential.setCreateTime(now);
        }
        if (credential.getIsDeleted() == null) {
            credential.setIsDeleted(0);
        }
        credential.setUpdateTime(now);
        if (mapper.selectById(credential.getId()) == null) {
            mapper.insert(credential);
        } else {
            mapper.updateById(credential);
        }
        return credential;
    }

    @Override
    public void delete(String id, String subject) {
        VideoCredential current = mapper.selectById(id);
        if (current == null || Integer.valueOf(1).equals(current.getIsDeleted())) {
            return;
        }
        current.setIsDeleted(1);
        current.setUpdateBy(subject);
        current.setUpdateTime(new Date());
        mapper.updateById(current);
    }
}
