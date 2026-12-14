package com.iot.platform.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 菜单权限点查询：按角色集合取其授权菜单的权限标识。
 *
 * <p>platform_java 与 admin-service 连同一个 MySQL 库（iot-platform），因此直接读
 * sys_role.menu_ids → sys_menu.perm，无需跨服务调用即可得到与 admin-service /me 相同的权限点口径。</p>
 *
 * <p>sys_role.menu_ids 是 longtext 列，存 JSON 数组字符串（形如 ["id1","id2"]）。
 * 这里刻意<b>不使用 JSON_CONTAINS</b>：生产库是 MySQL 5.6.51，没有 JSON 函数，
 * 一旦用到 JSON_CONTAINS 整条查询会直接报语法错误，权限点判定随之 fail-closed
 * （所有 @RequirePerm 接口一律 403）。改为各版本都支持的 FIND_IN_SET 文本匹配：
 * 先剥掉 JSON 的方括号、双引号与可选空格，再用 FIND_IN_SET 做「数组包含」判断。
 * 元素是 UUID（不含逗号），FIND_IN_SET 的逗号分隔语义安全。</p>
 */
public interface AdminPermMapper {

    @Select("<script>"
            + "SELECT DISTINCT m.perm FROM sys_role r "
            + "JOIN sys_menu m ON FIND_IN_SET(m.id, "
            + "REPLACE(REPLACE(REPLACE(REPLACE(r.menu_ids, '[', ''), ']', ''), '\"', ''), ' ', '')) > 0 "
            + "WHERE r.code IN "
            + "<foreach collection='roles' item='rc' open='(' separator=',' close=')'>#{rc}</foreach> "
            + "AND m.perm IN "
            + "<foreach collection='perms' item='pm' open='(' separator=',' close=')'>#{pm}</foreach> "
            + "</script>")
    List<String> findPermsByRoles(@Param("roles") List<String> roles, @Param("perms") List<String> perms);

    /**
     * 查询角色归属机构码；角色不存在时返回 null。
     *
     * <p>用于校验「机构管理员角色必须归属调用者本人机构」，
     * 避免持有他机构管理员角色时越权命中（与 admin-service 同口径）。</p>
     */
    @Select("SELECT org_code FROM sys_role WHERE code = #{code}")
    String findOrgCodeByCode(@Param("code") String code);
}
