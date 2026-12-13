package com.iot.platform.controller;

import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.security.RequirePerm;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 生产管理端点的权限点映射防回归：接口必须按菜单权限点（而非角色名）授权，
 * 且读接口绑定页面权限点、写接口同时接受动作权限点与页面权限点。
 */
public class ProductionControllerPermTest {

    private static Arguments endpoint(String methodName, Class<?>[] paramTypes, String... expected) {
        return Arguments.of(methodName, paramTypes, expected);
    }

    static Stream<Arguments> permMapping() {
        return Stream.of(
                endpoint("listGateways", new Class<?>[]{},
                        "production:gateway:page"),
                endpoint("listNodes", new Class<?>[]{String.class},
                        "production:node:page"),
                endpoint("listSensors", new Class<?>[]{String.class},
                        "production:sensor:page"),
                endpoint("listControlDevices", new Class<?>[]{String.class},
                        "production:ctrldev:page"),
                endpoint("getNode", new Class<?>[]{String.class},
                        "production:node:page"),
                endpoint("getSensor", new Class<?>[]{String.class},
                        "production:sensor:page"),
                endpoint("sensorHistory", new Class<?>[]{String.class, Long.class, Long.class},
                        "production:sensor:page", "production:sensor_data:page"),
                endpoint("getControlDevice", new Class<?>[]{String.class},
                        "production:ctrldev:page"),
                endpoint("controlDeviceGatewayEntry", new Class<?>[]{String.class},
                        "production:ctrldev:page", "production:device_control:page"),
                endpoint("listAreas", new Class<?>[]{},
                        "production:node:page", "production:sensor:page",
                        "production:ctrldev:page", "production:device_control:page"),
                endpoint("listOrgs", new Class<?>[]{},
                        "production:gateway:assign", "production:gateway:page",
                        "production:node:page", "production:sensor:page", "production:ctrldev:page"),
                endpoint("listUnassignedGateways", new Class<?>[]{},
                        "production:gateway:page"),
                endpoint("listUnassignedNodes", new Class<?>[]{},
                        "production:node:page"),
                endpoint("nextCode", new Class<?>[]{String.class, Integer.class, String.class, String.class},
                        "production:gateway:page", "production:node:page",
                        "production:sensor:page", "production:ctrldev:page"),
                endpoint("checkCode", new Class<?>[]{String.class, String.class, String.class},
                        "production:gateway:page", "production:node:page",
                        "production:sensor:page", "production:ctrldev:page"),
                endpoint("createGateway", new Class<?>[]{Gateway.class, HttpServletRequest.class},
                        "production:gateway:create", "production:gateway:page"),
                endpoint("createNode", new Class<?>[]{Node.class, HttpServletRequest.class},
                        "production:node:create", "production:node:page"),
                endpoint("createSensor", new Class<?>[]{Sensor.class, HttpServletRequest.class},
                        "production:sensor:create", "production:sensor:page"),
                endpoint("createControlDevice", new Class<?>[]{DeviceCtrl.class, HttpServletRequest.class},
                        "production:ctrldev:create", "production:ctrldev:page"),
                endpoint("updateGateway", new Class<?>[]{String.class, Gateway.class},
                        "production:gateway:edit", "production:gateway:page"),
                endpoint("updateNode", new Class<?>[]{String.class, Node.class},
                        "production:node:edit", "production:node:page"),
                endpoint("updateSensor", new Class<?>[]{String.class, Sensor.class},
                        "production:sensor:edit", "production:sensor:page"),
                endpoint("updateControlDevice", new Class<?>[]{String.class, DeviceCtrl.class},
                        "production:ctrldev:edit", "production:ctrldev:page"),
                endpoint("deleteGateway", new Class<?>[]{String.class},
                        "production:gateway:delete", "production:gateway:page"),
                endpoint("deleteNode", new Class<?>[]{String.class},
                        "production:node:delete", "production:node:page"),
                endpoint("deleteSensor", new Class<?>[]{String.class},
                        "production:sensor:delete", "production:sensor:page"),
                endpoint("deleteControlDevice", new Class<?>[]{String.class},
                        "production:ctrldev:delete", "production:ctrldev:page"),
                endpoint("assignGateway", new Class<?>[]{String.class, Map.class, HttpServletRequest.class},
                        "production:gateway:assign", "production:gateway:page"),
                endpoint("bindNode", new Class<?>[]{String.class, Map.class},
                        "production:node:edit", "gateway:config:config", "gateway:node:config")
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("permMapping")
    public void endpointRequiresExpectedPerms(String methodName, Class<?>[] paramTypes, String[] expected)
            throws Exception {
        Method method = ProductionController.class.getMethod(methodName, paramTypes);
        RequirePerm annotation = method.getAnnotation(RequirePerm.class);
        assertNotNull(annotation, methodName + " 必须标注 @RequirePerm");
        assertEquals(Arrays.asList(expected), Arrays.asList(annotation.value()), methodName + " 权限点不匹配");
    }

    @Test
    public void noEndpointFallsBackToRoleNameCheck() {
        long legacy = Arrays.stream(ProductionController.class.getDeclaredMethods())
                .filter(m -> m.getAnnotation(
                        com.iot.platform.security.RequireRoles.class) != null)
                .count();
        assertEquals(0L, legacy, "生产管理接口不应再使用角色名鉴权注解");
    }
}
