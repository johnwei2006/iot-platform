package com.iot.platform.controller;

import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.security.RequireRoles;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 装备管理接口权限点防回归：必须绑定菜单权限点，不能退化为角色名判断。 */
public class EquipmentPermMappingTest {

    private static Arguments endpoint(Class<?> controller, String method, Class<?>[] params, String... perms) {
        return Arguments.of(controller, method, params, perms);
    }

    static Stream<Arguments> permMapping() {
        Class<?>[] saveType = {EquipmentDtos.EquipmentTypeSaveRequest.class};
        Class<?>[] savePartClass = {EquipmentDtos.PartClassSaveRequest.class};
        Class<?>[] saveEquipment = {EquipmentDtos.EquipmentSaveRequest.class};
        String[] readPerms = {"production:equipment_type:page", "production:equipment_type:view",
                "iot:equipment:page", "iot:equipment:view", "iot:equipment:edit"};
        return Stream.of(
                endpoint(EquipmentClassController.class, "list", new Class<?>[]{},
                        "production:equipment_type:page", "production:equipment_type:view",
                        "iot:equipment:page", "iot:equipment:view"),
                endpoint(EquipmentClassController.class, "detail", new Class<?>[]{String.class},
                        "production:equipment_type:page", "production:equipment_type:view"),
                endpoint(EquipmentClassController.class, "partClasses", new Class<?>[]{String.class}, readPerms),
                endpoint(EquipmentClassController.class, "partClassDetail",
                        new Class<?>[]{String.class, String.class}, readPerms),
                endpoint(EquipmentClassController.class, "partClassMembers",
                        new Class<?>[]{String.class, String.class}, readPerms),
                endpoint(EquipmentClassController.class, "create",
                        new Class<?>[]{saveType[0], HttpServletRequest.class},
                        "production:equipment_type:create"),
                endpoint(EquipmentClassController.class, "update",
                        new Class<?>[]{String.class, saveType[0]},
                        "production:equipment_type:edit"),
                endpoint(EquipmentClassController.class, "delete", new Class<?>[]{String.class},
                        "production:equipment_type:delete"),
                endpoint(EquipmentClassController.class, "createPartClass",
                        new Class<?>[]{String.class, savePartClass[0], HttpServletRequest.class},
                        "production:equipment_type:create"),
                endpoint(EquipmentClassController.class, "updatePartClass",
                        new Class<?>[]{String.class, String.class, savePartClass[0]},
                        "production:equipment_type:edit"),
                endpoint(EquipmentClassController.class, "deletePartClass",
                        new Class<?>[]{String.class, String.class},
                        "production:equipment_type:delete"),

                endpoint(EquipmentController.class, "list", new Class<?>[]{HttpServletRequest.class},
                        "production:equipment:page", "iot:equipment:page"),
                endpoint(EquipmentController.class, "nextCode", new Class<?>[]{String.class},
                        "production:equipment:create"),
                endpoint(EquipmentController.class, "availableMembers",
                        new Class<?>[]{String.class, String.class, HttpServletRequest.class},
                        "production:equipment:page", "iot:equipment:page", "iot:equipment:edit"),
                endpoint(EquipmentController.class, "detail",
                        new Class<?>[]{String.class, HttpServletRequest.class},
                        "production:equipment:page", "production:equipment:view",
                        "iot:equipment:page", "iot:equipment:view"),
                endpoint(EquipmentController.class, "create",
                        new Class<?>[]{saveEquipment[0], HttpServletRequest.class},
                        "production:equipment:create"),
                endpoint(EquipmentController.class, "update",
                        new Class<?>[]{String.class, saveEquipment[0], HttpServletRequest.class},
                        "production:equipment:edit", "iot:equipment:edit"),
                endpoint(EquipmentController.class, "delete",
                        new Class<?>[]{String.class, HttpServletRequest.class},
                        "production:equipment:delete")
        );
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("permMapping")
    public void endpointRequiresExpectedPerms(Class<?> controller, String methodName,
                                              Class<?>[] paramTypes, String[] expected) throws Exception {
        Method method = controller.getMethod(methodName, paramTypes);
        RequirePerm annotation = method.getAnnotation(RequirePerm.class);
        assertNotNull(annotation, methodName + " 必须标注 @RequirePerm");
        assertEquals(Arrays.asList(expected), Arrays.asList(annotation.value()), methodName + " 权限点不匹配");
    }

    @Test
    public void noEndpointFallsBackToRoleNameCheck() {
        for (Class<?> controller : Arrays.asList(EquipmentClassController.class, EquipmentController.class)) {
            long legacy = Arrays.stream(controller.getDeclaredMethods())
                    .filter(method -> method.getAnnotation(RequireRoles.class) != null)
                    .count();
            assertEquals(0L, legacy, controller.getSimpleName() + " 不应使用角色名鉴权注解");
        }
    }
}
