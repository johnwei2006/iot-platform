package com.iot.platform.security;

import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.AuthInternalFeignClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 网关绑定小程序码客户端单测：正常解码、内部调用失败、响应异常、缺失图片。 */
public class WxaQrCodeClientTest {

    private AuthInternalFeignClient feignClient;
    private WxaQrCodeClient client;

    @BeforeEach
    public void setUp() {
        feignClient = mock(AuthInternalFeignClient.class);
        client = new WxaQrCodeClient(feignClient);
    }

    private Map<String, Object> data(String imageBase64) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("imageBase64", imageBase64);
        return data;
    }

    @Test
    public void decodesBase64Image() {
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
        when(feignClient.generateWxaQrCode(any())).thenReturn(
                ApiResponse.success(data(Base64.getEncoder().encodeToString(png))));

        assertArrayEquals(png, client.generateGatewayQrCode("GW0001"));
    }

    @Test
    public void wrapsFeignFailure() {
        when(feignClient.generateWxaQrCode(any())).thenThrow(new RuntimeException("connection refused"));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> client.generateGatewayQrCode("GW0001"));
        assertTrue(e.getMessage().contains("call failed"));
    }

    @Test
    public void failsOnNonSuccessResponse() {
        when(feignClient.generateWxaQrCode(any())).thenReturn(ApiResponse.fail(400, "scene is required"));

        assertThrows(RuntimeException.class, () -> client.generateGatewayQrCode("GW0001"));
    }

    @Test
    public void failsOnMissingImage() {
        when(feignClient.generateWxaQrCode(any())).thenReturn(ApiResponse.success(data(null)));

        assertThrows(RuntimeException.class, () -> client.generateGatewayQrCode("GW0001"));
    }
}
