package com.iot.admin.org;

import com.iot.admin.common.AppException;
import com.iot.admin.config.AdminProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 创建者所属机构解析：新增用户/新增角色一律归属创建者本机构。
 * 机构管理员取 JWT 机构声明；平台超管取自身机构（JWT 未带机构时回退根机构，即总部 000001）。
 */
@Component
public class CreatorOrgResolver {

    private final AdminProperties properties;

    @Autowired
    public CreatorOrgResolver(AdminProperties properties) {
        this.properties = properties;
    }

    public String resolve(HttpServletRequest http) {
        Object raw = http.getAttribute("org");
        String org = raw == null ? null : raw.toString().trim();
        if (org == null || org.isEmpty()) {
            if (!Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
                throw AppException.forbidden("机构信息缺失");
            }
            return properties.getBootstrap().getRootOrgCode();
        }
        return org;
    }
}
