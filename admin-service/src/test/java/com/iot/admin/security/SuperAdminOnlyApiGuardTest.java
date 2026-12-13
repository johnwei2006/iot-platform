package com.iot.admin.security;

import com.iot.admin.access.AccessController;
import com.iot.admin.menu.MenuController;
import com.iot.admin.parameter.ParameterController;
import com.iot.admin.product.ProductController;
import com.iot.admin.user.AdminUserController;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 仅平台超管可见的功能（菜单管理/产品列表/参数列表/用户访问管理）在接口层
 * 也必须声明为 SUPER_ADMIN-only，避免机构管理员绕过菜单直接调用接口。
 */
class SuperAdminOnlyApiGuardTest {

    private void assertSuperAdminOnly(Class<?> controller, String methodName, Class<?>... paramTypes) {
        Method method;
        try {
            method = controller.getDeclaredMethod(methodName, paramTypes);
        } catch (NoSuchMethodException e) {
            throw new AssertionError("method not found: " + methodName, e);
        }
        RequireRoles annotation = method.getAnnotation(RequireRoles.class);
        assertNotNull(annotation, methodName + " must declare @RequireRoles");
        assertEquals(List.of("SUPER_ADMIN"), Arrays.asList(annotation.value()), methodName);
    }

    @Test
    void userAccessQueriesAreSuperAdminOnly() {
        assertSuperAdminOnly(AccessController.class, "list", String.class, String.class,
                java.time.LocalDateTime.class, java.time.LocalDateTime.class, int.class, int.class,
                jakarta.servlet.http.HttpServletRequest.class);
        assertSuperAdminOnly(AccessController.class, "sessions", String.class, int.class, int.class,
                jakarta.servlet.http.HttpServletRequest.class);
        assertSuperAdminOnly(AccessController.class, "revoke",
                AccessController.RevokeRequest.class, jakarta.servlet.http.HttpServletRequest.class);
        assertSuperAdminOnly(AccessController.class, "revokeSession", String.class,
                jakarta.servlet.http.HttpServletRequest.class);
    }

    @Test
    void parameterTemplateListIsSuperAdminOnly() {
        assertSuperAdminOnly(ParameterController.class, "list", String.class, String.class,
                int.class, int.class);
    }

    @Test
    void productMenuBindingReadIsSuperAdminOnly() {
        assertSuperAdminOnly(ProductController.class, "menusOf", String.class);
    }

    @Test
    void orgProductAssignmentWritesAreSuperAdminOnly() {
        assertSuperAdminOnly(ProductController.class, "updateOrgProduct", String.class,
                ProductController.OrgProductRequest.class, jakarta.servlet.http.HttpServletRequest.class);
        assertSuperAdminOnly(ProductController.class, "deleteOrgProduct", String.class,
                jakarta.servlet.http.HttpServletRequest.class);
    }

    @Test
    void userAssignIsSuperAdminOnly() {
        assertSuperAdminOnly(AdminUserController.class, "assign", String.class,
                AdminUserController.AssignRequest.class, jakarta.servlet.http.HttpServletRequest.class);
    }

    @Test
    void menuListIsSuperAdminOnly() {
        assertSuperAdminOnly(MenuController.class, "list");
    }

    @Test
    void menuTreeStaysReadableByOrgAdminForRoleConfiguration() throws NoSuchMethodException {
        // 角色配置页需要菜单树；机构管理员保留该读能力。
        Method method = MenuController.class.getDeclaredMethod("tree");
        RequireRoles annotation = method.getAnnotation(RequireRoles.class);
        assertEquals(null, annotation, "tree must inherit class-level roles");
        RequestMapping classMapping = MenuController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping);
        assertEquals("/api/admin/menus", classMapping.value()[0]);
    }
}
