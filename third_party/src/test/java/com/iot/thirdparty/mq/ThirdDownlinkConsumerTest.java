package com.iot.thirdparty.mq;

import com.iot.thirdparty.control.ControlExecutionService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
public class ThirdDownlinkConsumerTest {

    @Mock
    private ControlExecutionService executionService;
    @Mock
    private Channel channel;

    @Test
    public void acksAfterSuccessfulExecution() throws Exception {
        ThirdDownlinkMessage message = new ThirdDownlinkMessage();

        new ThirdDownlinkConsumer(executionService).onMessage(message, channel, 7L);

        verify(executionService).execute(message);
        verify(channel).basicAck(7L, false);
    }

    @Test
    public void nacksWithoutRequeueAfterFailure() throws Exception {
        ThirdDownlinkMessage message = new ThirdDownlinkMessage();
        doThrow(new RuntimeException("boom")).when(executionService).execute(message);

        new ThirdDownlinkConsumer(executionService).onMessage(message, channel, 9L);

        verify(channel).basicNack(9L, false, false);
    }
}
