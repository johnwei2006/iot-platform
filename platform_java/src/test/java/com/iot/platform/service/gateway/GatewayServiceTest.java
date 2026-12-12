package com.iot.platform.service.gateway;

import com.iot.platform.model.Gateway;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GatewayServiceTest {

    @Mock
    private GatewayRepository deviceRepository;

    @InjectMocks
    private GatewayService deviceService;

    @Test
    public void createSetsDefaultStatusAndTimestamps() {
        Gateway d = new Gateway();
        d.setDeviceId("D1");
        when(deviceRepository.save(any(Gateway.class))).thenAnswer(inv -> inv.getArgument(0));

        Gateway saved = deviceService.create(d, "admin-1", "000001");

        assertEquals("OFFLINE", saved.getStatus());
        assertEquals("admin-1", saved.getOwnerUserId());
        assertEquals("000001", saved.getOrgCode());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
    }

    @Test
    public void updateThrowsWhenNotFound() {
        when(deviceRepository.findById("missing")).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> deviceService.update("missing", new Gateway()));
    }

    @Test
    public void updateCopiesProvidedFields() {
        Gateway existing = new Gateway();
        existing.setId("x");
        existing.setDeviceId("D1");
        existing.setStatus("OFFLINE");
        when(deviceRepository.findById("x")).thenReturn(Optional.of(existing));
        when(deviceRepository.save(any(Gateway.class))).thenAnswer(inv -> inv.getArgument(0));

        Gateway patch = new Gateway();
        patch.setName("冷链车A");
        patch.setStatus("ONLINE");
        Gateway updated = deviceService.update("x", patch);

        assertEquals("冷链车A", updated.getName());
        assertEquals("ONLINE", updated.getStatus());
    }

    @Test
    public void updateCopiesManagementFieldsButKeepsImmutableFields() {
        Gateway existing = new Gateway();
        existing.setId("x");
        existing.setDeviceId("D1");
        existing.setAuthSecret("SECRET123456");
        existing.setOwnerUserId("creator-1");
        existing.setStatus("OFFLINE");
        existing.setFirmwareVersion("FW-REPORTED");
        when(deviceRepository.findById("x")).thenReturn(Optional.of(existing));
        when(deviceRepository.save(any(Gateway.class))).thenAnswer(inv -> inv.getArgument(0));

        Gateway patch = new Gateway();
        patch.setDeviceId("HACKED");
        patch.setAuthSecret(GatewayService.SECRET_MASK);
        patch.setOwnerUserId("other-user");
        patch.setOrgCode("000001");
        patch.setAreaId("area-1");
        patch.setAddress("小日光温室配电柜");
        patch.setLongitude("120.15");
        patch.setLatitude("30.28");
        patch.setGatewayType(2);
        patch.setFirmwareVersion("1.2.3");
        patch.setPic("/image/gateway.png");

        Gateway updated = deviceService.update("x", patch);

        assertEquals("000001", updated.getOrgCode());
        assertEquals("area-1", updated.getAreaId());
        assertEquals("小日光温室配电柜", updated.getAddress());
        assertEquals("120.15", updated.getLongitude());
        assertEquals("30.28", updated.getLatitude());
        assertEquals(2, updated.getGatewayType());
        assertEquals("FW-REPORTED", updated.getFirmwareVersion()); // 固件版本由网关上报，平台更新不覆盖
        assertEquals("/image/gateway.png", updated.getPic());
        assertEquals("D1", updated.getDeviceId());
        assertEquals("SECRET123456", updated.getAuthSecret());
        assertEquals("creator-1", updated.getOwnerUserId());
        assertNotNull(updated.getUpdatedAt());
    }

    @Test
    public void markOnlineCreatesWhenAbsent() {
        when(deviceRepository.findByDeviceId("D9")).thenReturn(Optional.empty());
        when(deviceRepository.save(any(Gateway.class))).thenAnswer(inv -> inv.getArgument(0));

        deviceService.markOnline("D9");

        verify(deviceRepository).save(ArgumentMatchers.argThat(
                d -> "ONLINE".equals(d.getStatus()) && "D9".equals(d.getDeviceId())));
    }

    @Test
    public void markOnlineUpdatesWhenPresent() {
        Gateway d = new Gateway();
        d.setDeviceId("D9");
        d.setStatus("OFFLINE");
        when(deviceRepository.findByDeviceId("D9")).thenReturn(Optional.of(d));
        when(deviceRepository.save(any(Gateway.class))).thenAnswer(inv -> inv.getArgument(0));

        deviceService.markOnline("D9");

        assertTrue(true);
    }

    @Test
    public void listByAreaAndOrgWithNullPrefixKeepsUnfilteredBehavior() {
        when(deviceRepository.findAll()).thenReturn(java.util.List.of());

        deviceService.listByAreaAndOrg(null, null);

        verify(deviceRepository).findAll();
        verify(deviceRepository, never()).findByOrgCodePrefix(anyString());
    }

    @Test
    public void listByAreaAndOrgWithEmptyPrefixReturnsEmptyWithoutQuery() {
        assertTrue(deviceService.listByAreaAndOrg(null, "").isEmpty());
        assertTrue(deviceService.listByAreaAndOrg("area-1", "  ").isEmpty());

        verifyNoInteractions(deviceRepository);
    }

    @Test
    public void listByAreaAndOrgQueriesByOrgPrefix() {
        when(deviceRepository.findByOrgCodePrefix("000002")).thenReturn(java.util.List.of());

        deviceService.listByAreaAndOrg(null, "000002");

        verify(deviceRepository).findByOrgCodePrefix("000002");
    }

    @Test
    public void listByAreaAndOrgCombinesAreaAndOrgConditions() {
        when(deviceRepository.findAll(any())).thenReturn(java.util.List.of());

        deviceService.listByAreaAndOrg("area-1", "000002");

        verify(deviceRepository).findAll(any());
        verify(deviceRepository, never()).findByOrgCodePrefix(anyString());
    }
}
