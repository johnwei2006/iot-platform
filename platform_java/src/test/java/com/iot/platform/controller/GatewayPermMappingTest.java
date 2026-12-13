package com.iot.platform.controller;

import com.iot.platform.security.RequirePerm;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网关类接口的权限点映射防回归。
 *
 * <p>这些接口原先完全没有鉴权，任何登录用户都能读取任意网关的上报/命令日志并向网关下发配置。
 * 现按菜单权限点收敛：类级 {@link RequirePerm} 是「进入网关控制台」的门槛，
 * 方法级注解把写操作收窄到对应的动作权限点（查看/下发配置/远程重启）。</p>
 *
 * <p>生产管理账号持有生产侧权限点（production:*）时同样可用 —— 这正是「整个生产模块可用」的落点。</p>
 */
public class GatewayPermMappingTest {

    /** 网关控制台读端点的可用来源：四个网关页面任一即可。 */
    private static final List<String> CONSOLE_PAGE_PERMS = List.of(
            "gateway:info:page", "gateway:info:view",
            "gateway:config:page", "gateway:config:view",
            "gateway:node:page", "gateway:node:view",
            "gateway:task:page", "gateway:task:view",
            "production:gateway:page", "production:gateway:view",
            "production:node:page",
            "production:device_control:page",
            "iot:control:page");

    private static Method method(Class<?> type, String name, Class<?>... params) throws Exception {
        return type.getMethod(name, params);
    }

    private static void assertClassLevelContains(Class<?> type, List<String> expected) {
        RequirePerm annotation = type.getAnnotation(RequirePerm.class);
        assertNotNull(annotation, type.getSimpleName() + " 必须有类级 @RequirePerm");
        List<String> actual = Arrays.asList(annotation.value());
        for (String perm : expected) {
            assertTrue(actual.contains(perm),
                    type.getSimpleName() + " 类级权限点缺少 " + perm + "，实际为 " + actual);
        }
    }

    private static void assertMethodContains(Class<?> type, String name, Class<?>[] params, String... expected)
            throws Exception {
        Method m = method(type, name, params);
        RequirePerm annotation = m.getAnnotation(RequirePerm.class);
        assertNotNull(annotation, type.getSimpleName() + "#" + name + " 必须标注 @RequirePerm");
        List<String> actual = Arrays.asList(annotation.value());
        for (String perm : expected) {
            assertTrue(actual.contains(perm),
                    type.getSimpleName() + "#" + name + " 权限点缺少 " + perm + "，实际为 " + actual);
        }
    }

    @Test
    public void gatewayManageControllerIsGuardedByConsolePerms() {
        assertClassLevelContains(GatewayManageController.class, CONSOLE_PAGE_PERMS);
    }

    @Test
    public void gatewayConfigControllerIsGuardedByConsolePerms() {
        assertClassLevelContains(GatewayConfigController.class, CONSOLE_PAGE_PERMS);
    }

    @Test
    public void rebootRequiresRebootActionPerms() throws Exception {
        assertMethodContains(GatewayManageController.class, "reboot", new Class<?>[]{Map.class},
                "gateway:info:reboot", "production:gateway:reboot");
    }

    @Test
    public void configDownlinkRequiresConfigActionPerms() throws Exception {
        Class<?>[] body = new Class<?>[]{Map.class};
        assertMethodContains(GatewayConfigController.class, "configRadio", body,
                "gateway:config:config", "production:gateway:config");
        assertMethodContains(GatewayConfigController.class, "configNode", body,
                "gateway:config:config", "gateway:node:config");
        assertMethodContains(GatewayConfigController.class, "configSensor", body,
                "gateway:config:config", "production:node:page");
        assertMethodContains(GatewayConfigController.class, "configDevice", body,
                "gateway:config:config", "production:node:page");
        assertMethodContains(GatewayConfigController.class, "queryInfo", body,
                "gateway:info:config", "production:gateway:config");
    }

    @Test
    public void taskEndpointsRequireTaskActionPerms() throws Exception {
        Class<?>[] body = new Class<?>[]{Map.class};
        assertMethodContains(GatewayConfigController.class, "saveTask", body,
                "gateway:task:config", "gateway:task:page");
        assertMethodContains(GatewayConfigController.class, "deleteTask", new Class<?>[]{String.class},
                "gateway:task:config", "gateway:task:page");
        assertMethodContains(GatewayConfigController.class, "deployTasks", body,
                "gateway:task:config", "gateway:task:page");
    }

    @Test
    public void deviceControlDownlinkAcceptsProductionIssuePerm() throws Exception {
        assertMethodContains(GatewayConfigController.class, "deviceControl", new Class<?>[]{Map.class},
                "production:device_control:issue", "iot:control:issue");
        assertMethodContains(GatewayConfigController.class, "deviceControlBatch", new Class<?>[]{Map.class},
                "production:device_control:issue", "iot:control:issue");
        assertMethodContains(GatewayConfigController.class, "queryDeviceStatus", new Class<?>[]{Map.class},
                "production:device_control:page", "iot:control:page");
    }

    @Test
    public void manualCommandAcceptsProductionIssuePerm() throws Exception {
        assertMethodContains(ControlCommandController.class, "manual",
                new Class<?>[]{Map.class, jakarta.servlet.http.HttpServletRequest.class},
                "production:device_control:issue", "iot:control:issue");
    }
}
