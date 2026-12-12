package com.iot.platform.controller;

import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.gateway.GatewayBindService;
import com.iot.platform.service.gateway.GatewayService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = GatewayController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class GatewayControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GatewayService deviceService;

    @MockBean
    private GatewayBindService gatewayBindService;

    @Test
    public void listReturnsOk() throws Exception {
        // 无机构上下文时前缀为空串（fail-closed），控制器应按机构维度查询
        when(deviceService.listByAreaAndOrg(null, "")).thenReturn(Collections.emptyList());
        mvc.perform(get("/api/gateway")).andExpect(status().isOk());
    }

    @Test
    public void getMissingReturnsNotFoundBody() throws Exception {
        when(deviceService.get("missing")).thenReturn(java.util.Optional.empty());
        mvc.perform(get("/api/gateway/missing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }
}
