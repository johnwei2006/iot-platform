package com.iot.platform.mapper;

import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 机构查询：生产管理的「分配机构」下拉与归属机构展示需要平台级机构清单。
 *
 * <p>platform_java 与 admin-service 连同一个 MySQL 库（iot-platform），因此直接读 sys_org，
 * 不必跨服务调用 admin-service 的 /api/admin/orgs —— 后者按角色名（SUPER_ADMIN/ORG_ADMIN）鉴权，
 * 生产管理账号不在其中，取不到机构清单，分配机构功能无法使用。</p>
 *
 * <p>返回字段与 admin-service 的机构视图保持一致（code/name/parentCode/...）。</p>
 */
public interface AdminOrgMapper {

    /** 全部机构，按机构编码排序（与 admin-service OrgService.listAll 一致）。 */
    @Select("SELECT id, code, name, parent_code AS parentCode, leader, phone, sort, status "
            + "FROM sys_org ORDER BY code")
    List<Map<String, Object>> findAllOrgs();
}
