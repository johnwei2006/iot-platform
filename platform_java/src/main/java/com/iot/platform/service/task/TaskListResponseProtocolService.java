package com.iot.platform.service.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.model.GatewayTask;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.gateway.GatewayTaskRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

/** 0x26 任务列表配置反馈：快照 + 回写网关本地任务部署状态。 */
@Component
public class TaskListResponseProtocolService extends AbstractUplinkProtocolService {

    private final GatewayTaskRepository taskRepository;
    private final GatewayUplinkFeedbackService feedbackService;

    public TaskListResponseProtocolService(GatewayTaskRepository taskRepository,
                                           GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_CONFIG_TASK_LIST_RESPONSE);
        this.taskRepository = taskRepository;
        this.feedbackService = feedbackService;
    }

    @Override
    protected ProcessResult doProcess(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        long ts = message == null ? 0L : message.getTimestamp();
        Date reportedAt = ts > 0 ? new Date(ts) : new Date();
        String gatewayCode = message == null ? null : message.getGatewayId();
        feedbackService.recordSnapshot(gatewayCode, serviceType().getCode(), "TASK", decoded, reportedAt);
        ProcessResult result = applyTaskFeedback(gatewayCode, decoded);
        feedbackService.markCommandFeedback(gatewayCode, serviceType().getCode(), decoded,
                message == null ? 0 : message.getEventId());
        return result;
    }

    private ProcessResult applyTaskFeedback(String gatewayCode, JsonNode decoded) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode tasks = decoded.path("tasks");
        if (!tasks.isArray()) {
            return ProcessResult.success(0, 1);
        }
        int processed = 0;
        int skipped = 0;
        for (JsonNode task : tasks) {
            int taskNo = task.path("taskId").asInt();
            List<GatewayTask> rows = taskRepository.findAll(Wrappers.<GatewayTask>lambdaQuery()
                    .eq(GatewayTask::getGatewayCode, gatewayCode)
                    .eq(GatewayTask::getTaskNo, taskNo));
            if (rows.isEmpty()) {
                skipped++;
                continue;
            }
            GatewayTask entity = rows.get(0);
            String feedbackMsg = decoded.path("message").asText("");
            if (feedbackMsg.isEmpty()) {
                feedbackMsg = task.path("message").asText("");
            }
            entity.setFeedbackMsg(feedbackMsg);
            entity.setDeployStatus(task.path("result").asInt(0) == 0 ? "SUCCESS" : "FAILED");
            taskRepository.save(entity);
            processed++;
        }
        return ProcessResult.success(processed, skipped);
    }
}
