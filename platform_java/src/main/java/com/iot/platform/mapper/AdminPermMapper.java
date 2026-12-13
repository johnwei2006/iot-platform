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
 * <p>sys_role.menu_ids 是 json 列（形如 ["id1","id2"]），因此用 JSON_CONTAINS 做数组包含判断：
 * 直接用 FIND_IN_SET 会被 MySQL 的 JSON 序列化空格（["a", "b"]）干扰而漏匹配。</p>
 */
public interface AdminPermMapper {

    @Select("<script>"
            + "SELECT DISTINCT m.perm FROM sys_role r "
            + "JOIN sys_menu m ON JSON_CONTAINS(r.menu_ids, JSON_QUOTE(m.id)) = 1 "
            + "WHERE r.code IN "
            + "<foreach collection='roles' item='rc' open='(' separator=',' close=')'>#{rc}</foreach> "
            + "AND m.perm IN "
            + "<foreach collection='perms' item='pm' open='(' separator=',' close=')'>#{pm}</foreach> "
            + "</script>")
    List<String> findPermsByRoles(@Param("roles") List<String> roles, @Param("perms") List<String> perms);
}
