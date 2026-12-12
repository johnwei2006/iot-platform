package com.iot.platform.service.gateway;

import com.iot.platform.model.Gateway;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 网关二维码生成单测：内容拼接与 PNG 输出。 */
public class GatewayQrCodeTest {

    private GatewayService service;

    @BeforeEach
    public void setUp() {
        service = new GatewayService();
        ReflectionTestUtils.setField(service, "h5BaseUrl", "https://iot.example.com/");
    }

    @Test
    public void qrContentBuildsH5UrlWithGatewayCode() {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");

        assertEquals("https://iot.example.com/m/gw.html?g=GW0001", service.qrContent(gateway));
    }

    @Test
    public void qrContentRejectsMissingBaseUrl() {
        ReflectionTestUtils.setField(service, "h5BaseUrl", "");
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");

        assertThrows(RuntimeException.class, () -> service.qrContent(gateway));
    }

    @Test
    public void generateQrCodeReturnsPngBytes() throws Exception {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        GatewayRepository repository = org.mockito.Mockito.mock(GatewayRepository.class);
        org.mockito.Mockito.when(repository.findById("gw-id-1")).thenReturn(java.util.Optional.of(gateway));
        ReflectionTestUtils.setField(service, "deviceRepository", repository);

        byte[] png = service.generateQrCode("gw-id-1");

        assertTrue(png.length > 0);
        // PNG 魔数校验
        byte[] magic = new byte[8];
        assertEquals(8, new ByteArrayInputStream(png).read(magic));
        assertEquals((byte) 0x89, magic[0]);
        assertEquals('P', magic[1]);
        assertEquals('N', magic[2]);
        assertEquals('G', magic[3]);
    }

    @Test
    public void generateQrCodePrefersWxaQrCode() {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        GatewayRepository repository = org.mockito.Mockito.mock(GatewayRepository.class);
        org.mockito.Mockito.when(repository.findById("gw-id-1")).thenReturn(java.util.Optional.of(gateway));
        ReflectionTestUtils.setField(service, "deviceRepository", repository);
        byte[] wxaPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
        com.iot.platform.security.WxaQrCodeClient wxaClient =
                org.mockito.Mockito.mock(com.iot.platform.security.WxaQrCodeClient.class);
        org.mockito.Mockito.when(wxaClient.generateGatewayQrCode("GW0001")).thenReturn(wxaPng);
        ReflectionTestUtils.setField(service, "wxaQrCodeClient", wxaClient);

        byte[] png = service.generateQrCode("gw-id-1");

        assertEquals(wxaPng, png);
    }

    @Test
    public void generateQrCodeFallsBackToH5UrlWhenWxaUnavailable() throws Exception {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        GatewayRepository repository = org.mockito.Mockito.mock(GatewayRepository.class);
        org.mockito.Mockito.when(repository.findById("gw-id-1")).thenReturn(java.util.Optional.of(gateway));
        ReflectionTestUtils.setField(service, "deviceRepository", repository);
        com.iot.platform.security.WxaQrCodeClient wxaClient =
                org.mockito.Mockito.mock(com.iot.platform.security.WxaQrCodeClient.class);
        org.mockito.Mockito.when(wxaClient.generateGatewayQrCode("GW0001"))
                .thenThrow(new RuntimeException("auth service unavailable"));
        ReflectionTestUtils.setField(service, "wxaQrCodeClient", wxaClient);

        byte[] png = service.generateQrCode("gw-id-1");

        // 回退 H5 URL 二维码：仍为合法 PNG
        byte[] magic = new byte[8];
        assertEquals(8, new ByteArrayInputStream(png).read(magic));
        assertEquals((byte) 0x89, magic[0]);
        assertEquals('P', magic[1]);
        assertEquals('N', magic[2]);
        assertEquals('G', magic[3]);
    }

    @Test
    public void generateQrCodeUsesBindTokenAsWxaScene() {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        GatewayRepository repository = org.mockito.Mockito.mock(GatewayRepository.class);
        org.mockito.Mockito.when(repository.findById("gw-id-1")).thenReturn(java.util.Optional.of(gateway));
        ReflectionTestUtils.setField(service, "deviceRepository", repository);
        byte[] wxaPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3};
        com.iot.platform.security.WxaQrCodeClient wxaClient =
                org.mockito.Mockito.mock(com.iot.platform.security.WxaQrCodeClient.class);
        org.mockito.Mockito.when(wxaClient.generateGatewayQrCode("a1b2c3d4")).thenReturn(wxaPng);
        ReflectionTestUtils.setField(service, "wxaQrCodeClient", wxaClient);
        com.iot.platform.security.GatewayBindTokenService tokenService =
                org.mockito.Mockito.mock(com.iot.platform.security.GatewayBindTokenService.class);
        org.mockito.Mockito.when(tokenService.issue("GW0001")).thenReturn("a1b2c3d4");
        ReflectionTestUtils.setField(service, "bindTokenService", tokenService);

        byte[] png = service.generateQrCode("gw-id-1");

        assertEquals(wxaPng, png);
        org.mockito.Mockito.verify(wxaClient).generateGatewayQrCode("a1b2c3d4");
        org.mockito.Mockito.verify(wxaClient, org.mockito.Mockito.never())
                .generateGatewayQrCode("GW0001");
    }

    @Test
    public void generateQrCodeFallsBackToH5WhenTokenServiceUnavailable() throws Exception {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        GatewayRepository repository = org.mockito.Mockito.mock(GatewayRepository.class);
        org.mockito.Mockito.when(repository.findById("gw-id-1")).thenReturn(java.util.Optional.of(gateway));
        ReflectionTestUtils.setField(service, "deviceRepository", repository);
        com.iot.platform.security.WxaQrCodeClient wxaClient =
                org.mockito.Mockito.mock(com.iot.platform.security.WxaQrCodeClient.class);
        ReflectionTestUtils.setField(service, "wxaQrCodeClient", wxaClient);
        com.iot.platform.security.GatewayBindTokenService tokenService =
                org.mockito.Mockito.mock(com.iot.platform.security.GatewayBindTokenService.class);
        org.mockito.Mockito.when(tokenService.issue("GW0001"))
                .thenThrow(new RuntimeException("redis down"));
        ReflectionTestUtils.setField(service, "bindTokenService", tokenService);

        byte[] png = service.generateQrCode("gw-id-1");

        byte[] magic = new byte[8];
        assertEquals(8, new ByteArrayInputStream(png).read(magic));
        assertEquals((byte) 0x89, magic[0]);
        assertEquals('P', magic[1]);
        assertEquals('N', magic[2]);
        assertEquals('G', magic[3]);
        org.mockito.Mockito.verify(wxaClient, org.mockito.Mockito.never())
                .generateGatewayQrCode(org.mockito.ArgumentMatchers.anyString());
    }
}
