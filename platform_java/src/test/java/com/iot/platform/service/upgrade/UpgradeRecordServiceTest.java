package com.iot.platform.service.upgrade;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.UpgradeRecord;
import com.iot.platform.model.UpgradeRecordStep;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.upgrade.UpgradeRecordRepository;
import com.iot.platform.repository.upgrade.UpgradeRecordStepRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UpgradeRecordServiceTest {

    @Test
    void terminalStatusWritesStepAndFinishTime() throws Exception {
        UpgradeRecordRepository repository = mock(UpgradeRecordRepository.class);
        UpgradeRecordStepRepository stepRepository = mock(UpgradeRecordStepRepository.class);
        UpgradeRecord record = new UpgradeRecord();
        record.setId("R1");
        record.setUpgradeId("U1");
        when(repository.findByUpgradeId("U1")).thenReturn(record);
        when(stepRepository.findAll(any())).thenReturn(List.of());
        when(stepRepository.nextSeq("R1")).thenReturn(1);
        UpgradeRecordService service = new UpgradeRecordService(repository, stepRepository);

        service.recordStatus(message(5, 100));

        ArgumentCaptor<UpgradeRecordStep> captor = ArgumentCaptor.forClass(UpgradeRecordStep.class);
        verify(stepRepository).save(captor.capture());
        UpgradeRecordStep step = captor.getValue();
        assertEquals("升级成功", step.getStatusText());
        assertEquals(1, step.getSeq());
        assertEquals(100, step.getPercent());
        assertEquals("升级成功", record.getStatusText());
        assertNotNull(record.getFinishedAt());
        verify(repository).save(record);
    }

    @Test
    void intermediateStatusDoesNotFinishRecord() throws Exception {
        UpgradeRecordRepository repository = mock(UpgradeRecordRepository.class);
        UpgradeRecordStepRepository stepRepository = mock(UpgradeRecordStepRepository.class);
        UpgradeRecord record = new UpgradeRecord();
        record.setId("R2");
        record.setUpgradeId("U2");
        when(repository.findByUpgradeId("U2")).thenReturn(record);
        when(stepRepository.findAll(any())).thenReturn(List.of());
        when(stepRepository.nextSeq("R2")).thenReturn(1);
        UpgradeRecordService service = new UpgradeRecordService(repository, stepRepository);

        service.recordStatus(message(2, 40));

        assertEquals("下载成功", record.getStatusText());
        assertEquals(40, record.getPercent());
        assertNull(record.getFinishedAt());
    }

    private static UplinkMessage message(int status, int percent) throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(92);
        message.setEventId(9001);
        JsonNode decoded = new ObjectMapper().readTree("{\"id\":\"U" + (status == 5 ? "1" : "2")
                + "\",\"appType\":1,\"status\":" + status + ",\"percent\":" + percent
                + ",\"nodeId\":\"NODE1\"}");
        message.setServiceDataDecoded(decoded);
        return message;
    }
}
