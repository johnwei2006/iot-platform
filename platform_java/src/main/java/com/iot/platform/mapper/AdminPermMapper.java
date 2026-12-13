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
 * <p>注意：sys_menu 与 sys_role 的字符序不同，关联时显式 COLLATE 避免 mix 报错；
 * menu_ids 存的是 JSON 数组文本，去掉引号后用 FIND_IN_SET 做集合匹配。</p>
 */
public interface AdminPermMapper {

    @Select("<script>"
            + "SELECT DISTINCT m.perm FROM sys_role r "
            + "JOIN sys_menu m ON FIND_IN_SET(m.id COLLATE utf8mb4_general_ci, "
            + "REPLACE(r.menu_ids, '\"', '')) &gt; 0 "
            + "WHERE r.code COLLATE utf8mb4_general_ci IN "
            + "<foreach collection='roles' item='rc' open='(' separator=',' close=')'>#{rc}</foreach> "
            + "AND m.perm COLLATE utf8mb4_general_ci IN "
            + "<foreach collection='perms' item='pm' open='(' separator=',' close=')'>#{pm}</foreach> "
            + "</script>")
    List<String> findPermsByRoles(@Param("roles") List<String> roles, @Param("perms") List<String> perms);
}
