package com.iot.platform.controller;

import com.iot.platform.model.Area;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.ProductionService;
import com.iot.platform.service.control.GatewayEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 生产管理平台级端点：节点/传感器/控制设备详情与历史、区域与机构清单、节点挂载。
 *
 * <p>生产管理是平台级「生产设备池」视图：这些端点不做机构过滤 ——
 * 即便请求没有携带机构归属（org 为空），也照样返回平台全量数据；
 * 机构过滤只作用于物联网侧的同类接口。</p>
 *
 * <p>Controller 测试排除了 JwtFilter，身份通过 requestAttr 注入（org / roles）。</p>
 */
@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = ProductionController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class ProductionControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProductionService productionService;

    @MockBean
    private AdminPermChecker permChecker;

    @BeforeEach
    public void grantPerms() {
        when(permChecker.hasAnyPerm(any(), any())).thenReturn(true);
    }

    @Test
    public void nodeDetailIsVisibleWithoutOrgScope() throws Exception {
        Node node = new Node();
        node.setId("n1");
        node.setNodeCode("a0261128001");
        node.setOrgCode("000001");
        when(productionService.findNode("n1")).thenReturn(Optional.of(node));

        mvc.perform(get("/api/production/nodes/n1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.nodeCode").value("a0261128001"));
    }

    @Test
    public void nodeDetailOfUnknownIdReturnsNotFound() throws Exception {
        when(productionService.findNode("nX")).thenReturn(Optional.empty());

        mvc.perform(get("/api/production/nodes/nX"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    public void sensorDetailAndHistoryUsePlatformScope() throws Exception {
        Sensor sensor = new Sensor();
        sensor.setId("s1");
        sensor.setSensorCode("a1261128001");
        sensor.setOrgCode("000001");
        when(productionService.findSensor("s1")).thenReturn(Optional.of(sensor));
        when(productionService.sensorHistory(eq("a1261128001"), anyLong(), anyLong())).thenReturn(List.of());

        mvc.perform(get("/api/production/sensors/s1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sensorCode").value("a1261128001"));

        mvc.perform(get("/api/production/sensors/s1/history").param("from", "100").param("to", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(productionService).sensorHistory(eq("a1261128001"), eq(100L), eq(200L));
    }

    @Test
    public void controlDeviceDetailAndGatewayEntryArePlatformScoped() throws Exception {
        DeviceCtrl device = new DeviceCtrl();
        device.setId("d1");
        device.setDeviceCode("a2261128001");
        device.setNodeCode("a0261128001");
        when(productionService.findCtrl("d1")).thenReturn(Optional.of(device));
        when(productionService.gatewayEntryOf(device))
                .thenReturn(new GatewayEntry("10261128001", "a0261128001", 1, "设备", "风机"));

        mvc.perform(get("/api/production/control-devices/d1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deviceCode").value("a2261128001"));

        mvc.perform(get("/api/production/control-devices/d1/gateway-entry"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deviceId").value("10261128001"))
                .andExpect(jsonPath("$.data.channel").value(1));
    }

    @Test
    public void areasAndOrgsReturnPlatformLevelLists() throws Exception {
        Area area = new Area();
        area.setId("a1");
        area.setAreaName("一号棚");
        when(productionService.listAllAreas()).thenReturn(List.of(area));
        when(productionService.listAllOrgs()).thenReturn(List.of(
                Map.of("id", "o1", "code", "000002", "name", "测试一级机构")));

        mvc.perform(get("/api/production/areas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].areaName").value("一号棚"));

        mvc.perform(get("/api/production/orgs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("000002"));
    }

    @Test
    public void listEndpointsForwardOptionalFilters() throws Exception {
        when(productionService.listAllNodes("10261128001")).thenReturn(List.of());
        when(productionService.listAllSensors("a0261128001")).thenReturn(List.of());
        when(productionService.listAllCtrls("a0261128001")).thenReturn(List.of());

        mvc.perform(get("/api/production/nodes").param("gatewayCode", "10261128001"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/production/sensors").param("nodeCode", "a0261128001"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/production/control-devices").param("nodeCode", "a0261128001"))
                .andExpect(status().isOk());

        verify(productionService).listAllNodes("10261128001");
        verify(productionService).listAllSensors("a0261128001");
        verify(productionService).listAllCtrls("a0261128001");
    }

    @Test
    public void bindNodeWritesGatewayCodeThroughProductionService() throws Exception {
        Node node = new Node();
        node.setId("n1");
        node.setGatewayCode("10261128001");
        when(productionService.bindNodeGateway(eq("n1"), eq("10261128001"))).thenReturn(node);

        mvc.perform(put("/api/production/nodes/n1/binding")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"gatewayCode\":\"10261128001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gatewayCode").value("10261128001"));
    }

    @Test
    public void platformEndpointsAreRejectedWithoutPermissionPoint() throws Exception {
        when(permChecker.hasAnyPerm(any(), any())).thenReturn(false);

        mvc.perform(get("/api/production/nodes")).andExpect(status().isForbidden());
        mvc.perform(get("/api/production/orgs")).andExpect(status().isForbidden());
    }
}
