package com.iot.platform.service.protocol;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AbstractUplinkProtocolServiceTest {

    @Test
    public void processDelegatesToDoProcessOnceAndKeepsResult() {
        ProcessResult expected = ProcessResult.success(2, 1);
        TestService service = new TestService(expected, null);
        UplinkMessage message = new UplinkMessage();

        ProcessResult actual = service.process(message);

        assertSame(expected, actual);
        assertEquals(1, service.calls);
    }

    @Test
    public void processRethrowsBusinessException() {
        RuntimeException failure = new RuntimeException("boom");
        TestService service = new TestService(null, failure);

        RuntimeException actual = assertThrows(RuntimeException.class,
                () -> service.process(new UplinkMessage()));

        assertSame(failure, actual);
        assertEquals(1, service.calls);
    }

    private static class TestService extends AbstractUplinkProtocolService {
        private final ProcessResult result;
        private final RuntimeException failure;
        private int calls;

        private TestService(ProcessResult result, RuntimeException failure) {
            super(ServiceType.GATEWAY_CONFIG_REPORT);
            this.result = result;
            this.failure = failure;
        }

        @Override
        protected ProcessResult doProcess(UplinkMessage message) {
            calls++;
            if (failure != null) {
                throw failure;
            }
            return result;
        }
    }
}
