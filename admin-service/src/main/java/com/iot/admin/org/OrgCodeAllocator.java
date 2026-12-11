package com.iot.admin.org;

import com.iot.admin.common.AppException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 机构编码自动分配（微信扫码开通链路）：
 * 一级编码 6 位数字，取现有最大编码 +1；唯一约束冲突时顺延重试。
 */
@Service
public class OrgCodeAllocator {

    private static final int MAX_ATTEMPTS = 50;

    private final OrgRepository orgRepository;

    @Autowired
    public OrgCodeAllocator(OrgRepository orgRepository) {
        this.orgRepository = orgRepository;
    }

    /** 分配下一个可用的一级机构编码。 */
    public String allocate() {
        String max = null;
        for (Org org : orgRepository.findAll()) {
            String code = org.getCode();
            if (code == null || code.length() != OrgCode.ROOT_CODE_LENGTH) {
                continue;
            }
            if (max == null || code.compareTo(max) > 0) {
                max = code;
            }
        }
        long next = max == null ? 1L : Long.parseLong(max) + 1;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            if (next > 999999L) {
                throw AppException.conflict("org code space exhausted");
            }
            String candidate = String.format("%06d", next);
            if (orgRepository.findByCode(candidate).isPresent()) {
                next++;
                continue;
            }
            return candidate;
        }
        throw AppException.conflict("org code allocation failed after retries");
    }
}
