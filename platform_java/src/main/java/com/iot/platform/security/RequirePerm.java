package com.iot.platform.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法/类级权限点校验：要求调用者持有其中任一权限点（如 production:gateway:page），
 * 否则由 {@link RoleInterceptor} 返回 403。
 *
 * <p>与 {@link RequireRoles} 的区别：RequireRoles 按「角色名」判定，而平台现行角色体系是
 * 角色 + 菜单权限点（sys_role.menu_ids → sys_menu.perm），角色名本身不再承载功能授权。
 * 生产管理这类按菜单授权的功能，应使用本注解按权限点判定。
 *
 * <p>判定口径与 admin-service 的 /me 保持一致（同一份 sys_role/sys_menu 数据）：
 * 用户的角色集合（JWT roles 声明）→ 角色 menu_ids → 菜单 perm。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePerm {

    /** 满足其中任一权限点即可通过 */
    String[] value();
}
