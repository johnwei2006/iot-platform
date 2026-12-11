package com.iot.admin.parameter;

import com.iot.admin.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParameterControllerTest {

    @Mock
    private ParameterService parameterService;

    private ParameterController controller;

    @BeforeEach
    void setUp() {
        controller = new ParameterController(parameterService);
    }

    @Test
    void orgAdminReadsEffectiveValuesInOwnScope() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(parameterService.resolveEffective("000002", Collections.singletonList("010006")))
                .thenReturn(Collections.singletonMap("010006", "custom"));

        ApiResponse<Map<String, String>> response =
                controller.effective("010006", "000001", request);

        assertEquals("custom", response.getData().get("010006"));
        verify(parameterService).resolveEffective("000002", Collections.singletonList("010006"));
    }

    @Test
    void superAdminCanQueryOtherOrgInEffectiveApi() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        when(parameterService.resolveEffective("000001", Collections.singletonList("010006")))
                .thenReturn(Collections.singletonMap("010006", "root"));

        ApiResponse<Map<String, String>> response =
                controller.effective("010006", "000001", request);

        assertEquals("root", response.getData().get("010006"));
    }

    @Test
    void orgAdminListIsScopedWhenNoOrgSelected() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(parameterService.listOrgParameters("000002", null, null, 1, 10))
                .thenReturn(new ParameterService.PageResult<OrgParameterView>(Collections.emptyList(), 0));

        controller.listOrg(null, null, null, 1, 10, request);

        verify(parameterService).listOrgParameters("000002", null, null, 1, 10);
    }

    @Test
    void orgAdminCannotWidenScopeWithOrgCodeParam() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(parameterService.listOrgParameters("000002", null, null, 1, 10))
                .thenReturn(new ParameterService.PageResult<OrgParameterView>(Collections.emptyList(), 0));

        controller.listOrg("000001", null, null, 1, 10, request);

        verify(parameterService).listOrgParameters("000002", null, null, 1, 10);
    }

    @Test
    void updateOrgValuePassesScopeAndActor() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(request.getAttribute("subject")).thenReturn("user-1");
        ParameterController.OrgValueRequest body = new ParameterController.OrgValueRequest();
        body.setCode("010006");
        body.setValue("custom");

        ApiResponse<Void> response = controller.updateOrgValue("org-2", body, request);

        assertEquals(200, response.getCode());
        verify(parameterService).updateOrgValue("org-2", "010006", "custom", "user-1", "000002");
    }
}
