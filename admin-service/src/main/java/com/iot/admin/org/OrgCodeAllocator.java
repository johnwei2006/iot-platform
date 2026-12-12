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
        return nextCode(next, OrgCode.ROOT_CODE_LENGTH, "");
    }

    /**
     * 分配父机构下的下一个可用子编码：父编码 + 2 位数字（最大 99），最多 3 级。
     * 管理端新建下级机构时用同一分配器预填，避免手填与编码层级规则脱节。
     */
    public String allocateChild(String parentCode) {
        OrgCode.validate(parentCode);
        if (OrgCode.levelOf(parentCode) >= OrgCode.MAX_LEVEL) {
            throw AppException.badRequest("parent org already at max depth: " + parentCode);
        }
        String parent = parentCode.trim();
        int suffixLength = OrgCode.STEP;
        long next = 1L;
        long max = -1L;
        for (Org org : orgRepository.findByCodeStartingWith(parent)) {
            String code = org.getCode();
            if (code == null || code.length() != parent.length() + suffixLength) {
                continue;
            }
            String suffix = code.substring(parent.length());
            if (!suffix.matches("\\d{" + suffixLength + "}")) {
                continue;
            }
            long value = Long.parseLong(suffix);
            if (value > max) {
                max = value;
            }
        }
        if (max >= 0) {
            next = max + 1;
        }
        return nextCode(next, suffixLength, parent);
    }

    /** 从 next 起在指定后缀长度空间里找未占用编码（最多 100 次顺延）。 */
    private String nextCode(long next, int suffixLength, String prefix) {
        long candidate = next;
        for (int attempt = 0; attempt < 100; attempt++) {
            long limit = suffixLength == OrgCode.ROOT_CODE_LENGTH ? 999999L : 99L;
            if (candidate > limit) {
                throw AppException.conflict("org code space exhausted");
            }
            String code = prefix + String.format("%0" + suffixLength + "d", candidate);
            if (orgRepository.findByCode(code).isPresent()) {
                candidate++;
                continue;
            }
            return code;
        }
        throw AppException.conflict("org code allocation failed after retries");
    }
}
