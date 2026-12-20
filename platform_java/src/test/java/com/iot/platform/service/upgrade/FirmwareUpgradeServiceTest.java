package com.iot.platform.service.upgrade;

import com.iot.platform.mapper.GatewayMapper;
import com.iot.platform.model.UpgradeHardware;
import com.iot.platform.service.gateway.GatewayConfigDownlinkService;
import com.iot.platform.service.gateway.GatewayService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FirmwareUpgradeServiceTest {

    @TempDir
    Path firmwareDir;

    @Test
    void uploadComputesMd5PathAndSize() throws Exception {
        UpgradeHardwareService hardwareService = mock(UpgradeHardwareService.class);
        when(hardwareService.save(any(UpgradeHardware.class), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        FirmwareUpgradeService service = new FirmwareUpgradeService(
                hardwareService,
                mock(UpgradeRecordService.class),
                mock(GatewayService.class),
                mock(GatewayConfigDownlinkService.class),
                mock(GatewayMapper.class));
        ReflectionTestUtils.setField(service, "firmwareDir", firmwareDir.toString());
        ReflectionTestUtils.setField(service, "firmwareBaseUrl", "http://127.0.0.1:9002/");

        byte[] content = "firmware-v1".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile(
                "file", "device.bin", "application/octet-stream", content);

        UpgradeHardware result = service.upload(
                file, 1, "v1", null, null, null, "desc", "tester", "000001");

        assertEquals("6095a4d64a686039557bdfb887ec4fef", result.getMd5());
        assertEquals(content.length, result.getFileSize().longValue());
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        String prefix = String.format("/firmware/%04d/%02d/", today.getYear(), today.getMonthValue());
        assertTrue(result.getFilePath().startsWith(prefix));
        assertTrue(result.getFilePath().endsWith(".bin"));
        assertEquals("http://127.0.0.1:9002" + result.getFilePath(), result.getFileUrl());

        Path saved = firmwareDir.resolve(result.getFilePath().substring("/firmware/".length()));
        assertArrayEquals(content, Files.readAllBytes(saved));
    }
}
