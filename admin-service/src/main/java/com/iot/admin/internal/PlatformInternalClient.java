package com.iot.admin.internal;

import com.iot.admin.common.AppException;
import com.iot.api.auth.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * platform_java 内部 API 封装（/internal/gateways，Feign + HMAC 签名）。
 * 供微信扫码开通编排调用：查询网关绑定状态、执行绑定。
 */
@Service
public class PlatformInternalClient {

    private static final Logger log = LoggerFactory.getLogger(PlatformInternalClient.class);

    private final PlatformInternalFeignClient feignClient;

    @Autowired
    public PlatformInternalClient(PlatformInternalFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    /** 网关摘要（platform_java 返回的 Gateway 子集）。 */
    public static class GatewaySummary {
        private String id;
        private String deviceId;
        private String name;
        private String orgCode;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getDeviceId() { return deviceId; }
        public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    }

    /** 查询网关（按编码）；不存在抛 notFound。 */
    public GatewaySummary getGateway(String gatewayCode) {
        ApiResponse<Map<String, Object>> response = feignClient.getGateway(gatewayCode);
        if (response == null || response.getCode() != 200) {
            String message = response == null ? "empty response" : response.getMessage();
            log.error("Internal call to platform_java failed: getGateway {} - {}", gatewayCode, message);
            if (message != null && message.contains("not found")) {
                throw AppException.notFound("gateway not found: " + gatewayCode);
            }
            throw AppException.badRequest("platform service call failed: getGateway - " + message);
        }
        return toSummary(response.getData());
    }

    /** 绑定网关到机构；已被绑定（409）抛 conflict。 */
    public GatewaySummary bindGateway(String gatewayCode, String orgCode, String operatorType, String operatorId) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("orgCode", orgCode);
        body.put("operatorType", operatorType);
        body.put("operatorId", operatorId);
        ApiResponse<Map<String, Object>> response = feignClient.bindGateway(gatewayCode, body);
        if (response == null || response.getCode() != 200) {
            String message = response == null ? "empty response" : response.getMessage();
            log.error("Internal call to platform_java failed: bindGateway {} - {}", gatewayCode, message);
            if (response != null && response.getCode() == 409) {
                throw AppException.conflict("gateway already bound");
            }
            throw AppException.badRequest("platform service call failed: bindGateway - " + message);
        }
        return toSummary(response.getData());
    }

    private GatewaySummary toSummary(Map<String, Object> data) {
        GatewaySummary summary = new GatewaySummary();
        if (data == null) {
            return summary;
        }
        summary.setId(asString(data.get("id")));
        summary.setDeviceId(asString(data.get("deviceId")));
        summary.setName(asString(data.get("name")));
        Object orgCode = data.get("orgCode");
        summary.setOrgCode(orgCode == null ? null : asString(orgCode));
        return summary;
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
