package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.ControlLog;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.service.control.ControlExecutionService;
import com.iot.platform.service.control.ControlLogStateMachine;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DeviceControlResponseProtocolServiceTest {

    @Test
    public void appliesFeedbackToPendingControlLog() throws Exception {
        ControlLogRepository repository = mock(ControlLogRepository.class);
        ControlLog log = new ControlLog();
        log.setId("L1");
        log.setDeviceId("GW1");
        log.setNodeId("NODE1");
        log.setChannel(2);
        log.setResult(ControlExecutionService.RESULT_PENDING);
        when(repository.findAll(any())).thenReturn(Collections.singletonList(log));
        DeviceControlResponseProtocolService service =
                new DeviceControlResponseProtocolService(repository, new ControlLogStateMachine(
                        repository, mock(ControlExecutionService.class)));

        UplinkMessage message = new UplinkMessage();
        message.setDeviceId("GW1");
        message.setServiceType(26);
        message.setServiceDataDecoded(new ObjectMapper().readTree(
                "{\"nodeId\":\"NODE1\",\"devices\":[{\"channel\":2,\"channelResult\":"
                        + ControlExecutionService.FEEDBACK_OK + "}]}"));

        service.process(message);

        ArgumentCaptor<ControlLog> captor = ArgumentCaptor.forClass(ControlLog.class);
        verify(repository).save(captor.capture());
        assertEquals(ControlExecutionService.RESULT_SUCCESS, captor.getValue().getResult());
    }
}
