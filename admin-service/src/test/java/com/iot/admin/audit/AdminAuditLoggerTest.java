package com.iot.admin.audit;

import com.iot.admin.mapper.AdminAuditLogMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 审计双写：slf4j + sink（落库由 AdminAuditLogStore 注册），失败摘要不含敏感信息。 */
public class AdminAuditLoggerTest {

    @AfterEach
    public void clearSink() {
        AdminAuditLogger.setSink(null);
    }

    @Test
    public void successWritesToRegisteredSink() {
        List<String> recorded = new ArrayList<>();
        AdminAuditLogger.setSink((actor, action, target, detail, method, path, result) ->
                recorded.add(String.join("|", actor, action, target, detail, method, path, result)));

        AdminAuditLogger.success("sysadmin", "gateway.scanBind", "GW0001", "result=BOUND");

        assertEquals(1, recorded.size());
        assertEquals("sysadmin|gateway.scanBind|GW0001|result=BOUND|POST|gateway-bind|SUCCESS",
                recorded.get(0));
    }

    @Test
    public void storePersistsSafeSummary() {
        AdminAuditLogMapper mapper = mock(AdminAuditLogMapper.class);
        AdminAuditLogStore store = new AdminAuditLogStore(mapper);

        store.record("wechat:ab***ef", "gateway.scanBind", "GW0001", "orgCode=000002", "POST", "gateway-bind", "SUCCESS");

        verify(mapper).insert(org.mockito.ArgumentMatchers.<AdminAuditLog>argThat(entry ->
                "wechat:ab***ef".equals(entry.getActor())
                        && "gateway.scanBind".equals(entry.getAction())
                        && "GW0001".equals(entry.getTarget())
                        && "SUCCESS".equals(entry.getResult())
                        && entry.getId() != null));
    }
}
