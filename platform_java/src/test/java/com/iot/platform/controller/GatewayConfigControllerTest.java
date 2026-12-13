package com.iot.platform.controller;

import com.iot.platform.model.GatewayTask;
import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.gateway.GatewayConfigDownlinkService;
import com.iot.platform.service.gateway.GatewayConfigService;
import com.iot.platform.service.gateway.GatewayTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = GatewayConfigController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class GatewayConfigControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GatewayConfigService configService;

    @MockBean
    private GatewayConfigDownlinkService downlinkService;

    @MockBean
    private GatewayTaskService taskService;

    /**
     * 网关配置接口按菜单权限点鉴权（类级 @RequirePerm），切片测试没有真实权限点判定器，
     * 这里桩成「持有权限点」以聚焦路由与协议行为；鉴权本身由 RoleInterceptorTest / 权限点映射测试覆盖。
     */
    @MockBean
    private AdminPermChecker permChecker;

    @BeforeEach
    public void grantConsolePerms() {
        when(permChecker.hasAnyPerm(any(), any())).thenReturn(true);
    }

    static Stream<Arguments> protocolEndpoints() {
        return Stream.of(
                Arguments.of("/query", "{\"gatewayCode\":\"GW1\"}", 7, "CONFIG_QUERY"),
                Arguments.of("/info/query", "{\"gatewayCode\":\"GW1\"}", 5, "INFO_QUERY"),
                Arguments.of("/radio", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"loraFreqGroup\":2}}",
                        9, "RADIO"),
                Arguments.of("/node/query", "{\"gatewayCode\":\"GW1\"}", 11, "NODE_QUERY"),
                Arguments.of("/node", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeSize\":0}}",
                        13, "NODE"),
                Arguments.of("/sensor/query", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\"}}",
                        15, "SENSOR_QUERY"),
                Arguments.of("/sensor", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\"}}",
                        17, "SENSOR"),
                Arguments.of("/device/query", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\"}}",
                        19, "DEVICE_QUERY"),
                Arguments.of("/device", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\"}}",
                        21, "DEVICE"),
                Arguments.of("/sensor-data-upload-notice",
                        "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\"}}",
                        23, "SENSOR_UPLOAD_NOTICE"),
                Arguments.of("/device-control",
                        "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeId\":\"NODE1\",\"deviceSize\":0}}",
                        25, "DEVICE_CONTROL"),
                Arguments.of("/device-control/batch",
                        "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"nodeSize\":0}}",
                        27, "DEVICE_CONTROL_BATCH"),
                Arguments.of("/task/query", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"result\":0}}",
                        33, "TASK_QUERY"),
                Arguments.of("/task", "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"taskId\":1}}",
                        35, "TASK"),
                Arguments.of("/upgrade",
                        "{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":{\"id\":\"FW1\",\"appType\":1}}",
                        91, "UPGRADE"),
                Arguments.of("/tasks/deploy", "{\"gatewayCode\":\"GW1\"}", 37, "TASK"));
    }

    @ParameterizedTest(name = "{0} -> serviceType {2}")
    @MethodSource("protocolEndpoints")
    public void routesProtocolEndpoints(String path, String body, int expectedType, String expectedCommand)
            throws Exception {
        mvc.perform(post("/api/gateway-config" + path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(downlinkService).send(eq("GW1"), isNull(), eq(expectedType), eq(expectedCommand),
                any(), isNull(), isNull());
    }

    @Test
    public void emptyQueryProtocolSendsEmptyDecodedPayload() throws Exception {
        mvc.perform(post("/api/gateway-config/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\"}"))
                .andExpect(status().isOk());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass(Map.class);
        verify(downlinkService).send(eq("GW1"), isNull(), eq(7), eq("CONFIG_QUERY"),
                payload.capture(), isNull(), isNull());
        assertTrue(payload.getValue().isEmpty());
    }

    @Test
    public void passesCorrelationFieldsAndLeavesSnapshotToDownlinkService() throws Exception {
        mvc.perform(post("/api/gateway-config/radio")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\",\"requestId\":\"req-9\",\"createdBy\":\"tester\","
                                + "\"serviceDataDecoded\":{\"loraFreqGroup\":2}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(downlinkService).send(eq("GW1"), isNull(), eq(9), eq("RADIO"),
                any(), eq("req-9"), eq("tester"));
        verifyNoInteractions(configService);
    }

    @Test
    public void rejectsNonObjectServiceDataDecoded() throws Exception {
        mvc.perform(post("/api/gateway-config/radio")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\",\"serviceDataDecoded\":\"bad\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));

        verifyNoInteractions(downlinkService, configService);
    }

    @Test
    public void routesConfigRecordEndpoints() throws Exception {
        when(configService.list("GW1", 100)).thenReturn(List.of());

        mvc.perform(get("/api/gateway-config/configs")
                        .param("gatewayCode", "GW1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(configService).list("GW1", 100);

        mvc.perform(post("/api/gateway-config/configs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\",\"configVersion\":2}"))
                .andExpect(status().isOk());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> decoded = ArgumentCaptor.forClass(Map.class);
        verify(configService).savePending(eq("GW1"), decoded.capture());
        assertFalse(decoded.getValue().containsKey("gatewayCode"));
        assertEquals(2, decoded.getValue().get("configVersion"));
    }

    @Test
    public void routesTaskCrudEndpoints() throws Exception {
        when(taskService.save(any(GatewayTask.class))).thenReturn(new GatewayTask());

        mvc.perform(post("/api/gateway-config/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\",\"taskNo\":1,\"taskName\":\"T\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(taskService).save(any(GatewayTask.class));

        mvc.perform(delete("/api/gateway-config/tasks/t1"))
                .andExpect(status().isOk());
        verify(taskService).delete("t1");
    }

    @Test
    public void deployTasksUsesBuiltPayload() throws Exception {
        Map<String, Object> payload = Map.of("taskCount", 0);
        when(taskService.list("GW1")).thenReturn(List.of());
        when(taskService.buildTaskListPayload(anyList())).thenReturn(payload);

        mvc.perform(post("/api/gateway-config/tasks/deploy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"GW1\"}"))
                .andExpect(status().isOk());

        verify(downlinkService).send(eq("GW1"), isNull(), eq(37), eq("TASK"), eq(payload),
                isNull(), isNull());
    }
}
