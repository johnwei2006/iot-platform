package com.iot.platform.repository;

import com.iot.platform.model.VideoCredential;

import java.util.List;
import java.util.Optional;

/** 视频云平台机构凭证仓储。 */
public interface VideoCredentialRepository {

    List<VideoCredential> findByOrgCodePrefix(String orgCode);

    VideoCredential findByOrgCodeAndFirm(String orgCode, Integer firm);

    Optional<VideoCredential> findById(String id);

    VideoCredential save(VideoCredential credential);

    void delete(String id, String subject);
}
