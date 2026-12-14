package com.iot.platform.controller;

import com.iot.platform.model.Area;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.AreaReferenceService;
import com.iot.platform.service.AreaService;
import com.iot.platform.service.device.DeviceCtrlService;
import com.iot.platform.service.gateway.GatewayBindService;
import com.iot.platform.service.gateway.GatewayService;
import com.iot.platform.service.node.NodeService;
import com.iot.platform.service.sensor.SensorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 物联网产品机构维度数据权限：列表按机构过滤，详情/写操作按归属校验（不可见返回 404）。
 *
 * <p>Controller 测试排除了 JwtFilter，身份通过 requestAttr 注入（org / roles）。
 */
@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = {GatewayController.class, NodeController.class, SensorController.class,
                DeviceCtrlController.class, AreaController.class},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class OrgScopedControllerTest {

    private static final String ORG_ADMIN = "ORG_ADMIN_000002";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GatewayService gatewayService;

    @MockBean
    private GatewayBindService gatewayBindService;

    @MockBean
    private NodeService nodeService;

    @MockBean
    private SensorService sensorService;

    @MockBean
    private DeviceCtrlService deviceCtrlService;

    @MockBean
    private AreaService areaService;

    @MockBean
    private AreaReferenceService areaReferenceService;

    /** 机构管理员角色归属校验器（ORG_ADMIN 命中本人机构的管理员角色）。 */
    @MockBean
    private AdminPermChecker adminPermChecker;

    private static Gateway gateway(String id, String orgCode) {
        Gateway g = new Gateway();
        g.setId(id);
        g.setDeviceId("GW-" + id);
        g.setOrgCode(orgCode);
        return g;
    }

    private static Node node(String id, String orgCode) {
        Node n = new Node();
        n.setId(id);
        n.setNodeCode("NODE-" + id);
        n.setOrgCode(orgCode);
        return n;
    }

    private static Sensor sensor(String id, String orgCode) {
        Sensor s = new Sensor();
        s.setId(id);
        s.setSensorCode("SNS-" + id);
        s.setOrgCode(orgCode);
        return s;
    }

    private static DeviceCtrl device(String id, String orgCode) {
        DeviceCtrl d = new DeviceCtrl();
        d.setId(id);
        d.setDeviceCode("DEV-" + id);
        d.setOrgCode(orgCode);
        return d;
    }

    private static Area area(String id, String orgCode) {
        Area a = new Area();
        a.setId(id);
        a.setAreaName("区域-" + id);
        a.setOrgCode(orgCode);
        return a;
    }

    // ---------------------------------------------------------------- 列表过滤

    @Test
    public void gatewayListPassesOrgPrefixToService() throws Exception {
        when(gatewayService.listByAreaAndOrg(null, "000002")).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/gateway").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(gatewayService).listByAreaAndOrg(null, "000002");
    }

    @Test
    public void superAdminListHasNoOrgPrefix() throws Exception {
        when(gatewayService.listByAreaAndOrg(null, null)).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/gateway").requestAttr("org", "000001").requestAttr("roles", List.of(SUPER_ADMIN)))
                .andExpect(status().isOk());

        verify(gatewayService).listByAreaAndOrg(null, null);
    }

    @Test
    public void listWithoutOrgAttributeFailsClosed() throws Exception {
        when(gatewayService.listByAreaAndOrg(null, "")).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/gateway").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk());

        verify(gatewayService).listByAreaAndOrg(null, "");
    }

    @Test
    public void allFiveListsUseOrgPrefix() throws Exception {
        when(nodeService.listByAreaAndOrg(null, "000002")).thenReturn(Collections.emptyList());
        when(sensorService.listByAreaAndOrg(null, "000002")).thenReturn(Collections.emptyList());
        when(deviceCtrlService.listByAreaAndOrg(null, "000002")).thenReturn(Collections.emptyList());
        when(areaService.listByOrg("000002")).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/nodes").requestAttr("org", "000002")).andExpect(status().isOk());
        mvc.perform(get("/api/sensors").requestAttr("org", "000002")).andExpect(status().isOk());
        mvc.perform(get("/api/control-devices").requestAttr("org", "000002")).andExpect(status().isOk());
        mvc.perform(get("/api/areas").requestAttr("org", "000002")).andExpect(status().isOk());

        verify(nodeService).listByAreaAndOrg(null, "000002");
        verify(sensorService).listByAreaAndOrg(null, "000002");
        verify(deviceCtrlService).listByAreaAndOrg(null, "000002");
        verify(areaService).listByOrg("000002");
    }

    // ---------------------------------------------------------------- 详情归属

    @Test
    public void detailOfOwnOrgIsVisible() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "000002")));

        mvc.perform(get("/api/gateway/g1").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value("g1"));
    }

    @Test
    public void detailOfSubOrgIsVisible() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "0000020101")));

        mvc.perform(get("/api/gateway/g1").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    public void detailOfOtherOrgReturnsNotFound() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "000001")));

        mvc.perform(get("/api/gateway/g1").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    public void detailOfUnassignedEntityReturnsNotFound() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", null)));

        mvc.perform(get("/api/gateway/g1").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    public void superAdminSeesOtherOrgDetail() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "000001")));

        mvc.perform(get("/api/gateway/g1").requestAttr("org", "000001").requestAttr("roles", List.of(SUPER_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    public void nodeSensorDeviceAreaDetailsRespectOrgScope() throws Exception {
        when(nodeService.get("n1")).thenReturn(Optional.of(node("n1", "000001")));
        when(sensorService.get("s1")).thenReturn(Optional.of(sensor("s1", "000001")));
        when(deviceCtrlService.get("d1")).thenReturn(Optional.of(device("d1", "000001")));
        when(areaService.get("a1")).thenReturn(Optional.of(area("a1", "000001")));

        mvc.perform(get("/api/nodes/n1").requestAttr("org", "000002")).andExpect(jsonPath("$.code").value(404));
        mvc.perform(get("/api/sensors/s1").requestAttr("org", "000002")).andExpect(jsonPath("$.code").value(404));
        mvc.perform(get("/api/control-devices/d1").requestAttr("org", "000002")).andExpect(jsonPath("$.code").value(404));
        mvc.perform(get("/api/areas/a1").requestAttr("org", "000002")).andExpect(jsonPath("$.code").value(404));
    }

    // ------------------------------------------------------------ 按 id 直取接口

    @Test
    public void sensorHistoryOfOtherOrgReturnsNotFound() throws Exception {
        when(sensorService.get("s1")).thenReturn(Optional.of(sensor("s1", "000001")));

        mvc.perform(get("/api/sensors/s1/history").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(sensorService, never()).history(anyString(), anyLong(), anyLong());
    }

    @Test
    public void deviceGatewayEntryOfOtherOrgReturnsNotFound() throws Exception {
        when(deviceCtrlService.get("d1")).thenReturn(Optional.of(device("d1", "000001")));

        mvc.perform(get("/api/control-devices/d1/gateway-entry").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(deviceCtrlService, never()).toGatewayEntry(any(DeviceCtrl.class));
    }

    @Test
    public void areaRefsOfOtherOrgReturnsNotFound() throws Exception {
        when(areaService.get("a1")).thenReturn(Optional.of(area("a1", "000001")));

        mvc.perform(get("/api/areas/a1/refs").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verifyNoInteractions(areaReferenceService);
    }

    // ---------------------------------------------------------------- 写操作归属

    @Test
    public void updateOfOtherOrgReturnsNotFound() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "000001")));

        mvc.perform(put("/api/gateway/g1")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改名\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(gatewayService, never()).update(anyString(), any(Gateway.class));
    }

    @Test
    public void deleteOfOtherOrgReturnsNotFound() throws Exception {
        when(nodeService.get("n1")).thenReturn(Optional.of(node("n1", "000001")));

        mvc.perform(delete("/api/nodes/n1")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(nodeService, never()).delete(anyString());
    }

    @Test
    public void updateOfOwnOrgProceeds() throws Exception {
        when(gatewayService.get("g1")).thenReturn(Optional.of(gateway("g1", "000002")));
        when(gatewayService.update(anyString(), any(Gateway.class))).thenReturn(gateway("g1", "000002"));

        mvc.perform(put("/api/gateway/g1")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"改名\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(gatewayService).update(anyString(), any(Gateway.class));
    }

    // ---------------------------------------- 区域写操作：机构管理员可用，且只能动本机构区域

    @Test
    public void areaCreateForcesCreatorOrgForOrgAdmin() throws Exception {
        when(adminPermChecker.isOrgAdminOf("ORG_ADMIN_000002", "000002")).thenReturn(true);
        when(areaService.create(any(Area.class), any(), any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(post("/api/areas")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of(ORG_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"areaName\":\"跨机构尝试\",\"orgCode\":\"000001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<Area> captor = ArgumentCaptor.forClass(Area.class);
        verify(areaService).create(captor.capture(), any(), any());
        assertEquals("000002", captor.getValue().getOrgCode());
    }

    @Test
    public void areaCreateIsForbiddenForPlainUser() throws Exception {
        mvc.perform(post("/api/areas")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of("produce_role"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"areaName\":\"普通用户\"}"))
                .andExpect(status().isForbidden());

        verify(areaService, never()).create(any(Area.class), any(), any());
    }

    @Test
    public void areaUpdateOfOwnOrgProceeds() throws Exception {
        when(adminPermChecker.isOrgAdminOf("ORG_ADMIN_000002", "000002")).thenReturn(true);
        when(areaService.get("a1")).thenReturn(Optional.of(area("a1", "000002")));
        when(areaService.update(anyString(), any(Area.class))).thenReturn(area("a1", "000002"));

        mvc.perform(put("/api/areas/a1")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of(ORG_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"areaName\":\"改名\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(areaService).update(anyString(), any(Area.class));
    }

    @Test
    public void areaUpdateOfOtherOrgReturnsNotFound() throws Exception {
        when(adminPermChecker.isOrgAdminOf("ORG_ADMIN_000002", "000002")).thenReturn(true);
        when(areaService.get("a1")).thenReturn(Optional.of(area("a1", "000001")));

        mvc.perform(put("/api/areas/a1")
                        .requestAttr("org", "000002")
                        .requestAttr("roles", List.of(ORG_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"areaName\":\"改名\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(areaService, never()).update(anyString(), any(Area.class));
    }
}
