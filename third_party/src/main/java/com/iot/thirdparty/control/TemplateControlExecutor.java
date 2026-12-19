package com.iot.thirdparty.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.rest.VendorRestClient;
import org.springframework.stereotype.Component;

/** 模板执行器：渲染 control_mapping.body_template → 调厂商 REST → 按 success_condition 判定。 */
@Component
public class TemplateControlExecutor {

    private final VendorRestClient client;
    private final TemplateRenderer renderer;

    public TemplateControlExecutor(VendorRestClient client, TemplateRenderer renderer) {
        this.client = client;
        this.renderer = renderer;
    }

    public ControlExecutionResult execute(ThirdEndpoint endpoint, ThirdDeviceMapping device,
                                          ThirdControlMapping mapping, ThirdDownlinkMessage message) {
        if (mapping == null || mapping.getHttpPath() == null || mapping.getHttpPath().isBlank()) {
            throw new IllegalArgumentException("control_mapping.http_path is missing: vendor="
                    + message.getVendorCode() + " action=" + message.getAction());
        }
        String body = renderer.render(mapping.getBodyTemplate(),
                renderer.context(message, device, endpoint, mapping));
        JsonNode response = client.postRaw(endpoint, mapping.getHttpPath(), body);
        boolean success = success(mapping.getSuccessCondition(), response);
        String feedbackMode = mapping.getFeedbackMode() == null || mapping.getFeedbackMode().isBlank()
                ? ThirdControlMapping.MODE_SYNC : mapping.getFeedbackMode();
        return new ControlExecutionResult(success, body,
                response == null || response.isNull() ? "" : response.toString(), feedbackMode);
    }

    /** 简单条件表达式：code=200,success=true（支持 a.b 路径，逗号/&分隔）。 */
    static boolean success(String condition, JsonNode response) {
        if (condition == null || condition.isBlank()) {
            return true;
        }
        for (String clause : condition.split("[,&]")) {
            String[] parts = clause.trim().split("=", 2);
            if (parts.length != 2 || parts[0].isBlank()) {
                continue;
            }
            JsonNode node = response;
            for (String key : parts[0].trim().split("\\.")) {
                node = node == null ? null : node.get(key);
            }
            if (node == null || node.isNull() || !parts[1].trim().equalsIgnoreCase(node.asText())) {
                return false;
            }
        }
        return true;
    }
}
