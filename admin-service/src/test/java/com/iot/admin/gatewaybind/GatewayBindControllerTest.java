package com.iot.admin.gatewaybind;

import com.iot.admin.common.AppException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 公开扫码端点：真实 IP 提取、限流前置、业务服务透传。 */
public class GatewayBindControllerTest {

    private final GatewayProvisionService provisionService = mock(GatewayProvisionService.class);
    private final GatewayScanRateLimiter rateLimiter = mock(GatewayScanRateLimiter.class);
    private final GatewayBindController controller =
            new GatewayBindController(provisionService, rateLimiter);

    @Test
    public void confirmUsesFirstForwardedIpAndPassesOriginalCodeToService() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getHeader("X-Forwarded-For")).thenReturn("203.0.113.9, 10.0.0.1");
        Map<String, Object> body = Map.of("result", "BOUND");
        when(provisionService.confirmBind("wx-code", "a1b2c3d4", "state-1")).thenReturn(body);
        GatewayBindController.ConfirmRequest request = new GatewayBindController.ConfirmRequest();
        request.setCode("wx-code");
        request.setGatewayCode("a1b2c3d4");
        request.setState("state-1");

        Map<String, Object> data = controller.confirm(request, http).getData();

        assertEquals(body, data);
        verify(rateLimiter).check("203.0.113.9", "a1b2c3d4");
        verify(provisionService).confirmBind("wx-code", "a1b2c3d4", "state-1");
    }

    @Test
    public void scanFallsBackToRemoteAddrWithoutForwardedHeader() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getRemoteAddr()).thenReturn("10.1.2.3");
        Map<String, Object> body = Map.of("result", "BOUND_SELF");
        when(provisionService.scanBind("wx-code", "GW0001")).thenReturn(body);
        GatewayBindController.ScanRequest request = new GatewayBindController.ScanRequest();
        request.setCode("wx-code");
        request.setGatewayCode("GW0001");

        Map<String, Object> data = controller.scan(request, http).getData();

        assertEquals(body, data);
        verify(rateLimiter).check("10.1.2.3", "GW0001");
        verify(provisionService).scanBind("wx-code", "GW0001");
    }

    @Test
    public void rateLimitedRequestDoesNotReachProvisionService() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getHeader("X-Forwarded-For")).thenReturn("203.0.113.9");
        doThrow(AppException.rateLimited("too many requests"))
                .when(rateLimiter).check("203.0.113.9", "GW0001");
        GatewayBindController.ScanRequest request = new GatewayBindController.ScanRequest();
        request.setCode("wx-code");
        request.setGatewayCode("GW0001");

        assertThrows(AppException.class, () -> controller.scan(request, http));

        verifyNoInteractions(provisionService);
    }
}
