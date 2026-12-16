package com.iot.platform.controller;

import com.iot.platform.model.Equipment;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.equipment.EquipmentService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 装备实例机构隔离：列表下推机构前缀，跨机构详情按不可见处理，新建强制归属本机构。 */
@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = {EquipmentController.class},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class EquipmentControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private EquipmentService service;

    @MockBean
    private AdminPermChecker adminPermChecker;

    @BeforeEach
    public void permitAllMenuPerms() {
        when(adminPermChecker.hasAnyPerm(any(), any())).thenReturn(true);
    }

    private static Equipment equipment(String id, String orgCode) {
        Equipment equipment = new Equipment();
        equipment.setId(id);
        equipment.setCode("EQ260101001");
        equipment.setClassCode("ABC123");
        equipment.setOrgCode(orgCode);
        return equipment;
    }

    @Test
    public void listPassesOrgPrefixToService() throws Exception {
        when(service.list("000002")).thenReturn(List.of(equipment("eq-1", "000002")));

        mvc.perform(get("/api/equipments").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(1));

        verify(service).list("000002");
    }

    @Test
    public void superAdminListIsUnfiltered() throws Exception {
        when(service.list(null)).thenReturn(List.of());

        mvc.perform(get("/api/equipments")
                        .requestAttr("org", "000001")
                        .requestAttr("roles", List.of("SUPER_ADMIN")))
                .andExpect(status().isOk());

        verify(service).list(null);
    }

    @Test
    public void crossOrgDetailReturnsNotFound() throws Exception {
        when(service.getRaw("eq-1")).thenReturn(equipment("eq-1", "000001"));

        mvc.perform(get("/api/equipments/eq-1").requestAttr("org", "000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(service, never()).detail(anyString());
    }

    @Test
    public void createForcesCreatorOrgForNonSuperAdmin() throws Exception {
        when(service.create(any(), any(), any(), any(), anyBoolean())).thenReturn(new EquipmentDtos.EquipmentDetail());
        String body = "{\"orgCode\":\"999999\",\"classCode\":\"ABC123\",\"name\":\"测试装备\",\"sensors\":[],\"devices\":[]}";

        mvc.perform(post("/api/equipments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .requestAttr("org", "000002")
                        .requestAttr("subject", "user-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(service).create(any(), eq("user-1"), eq("000002"), eq("000002"), eq(false));
    }
}
