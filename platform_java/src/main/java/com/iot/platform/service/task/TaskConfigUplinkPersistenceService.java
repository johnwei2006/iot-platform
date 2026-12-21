package com.iot.platform.service.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.GatewayTask;
import com.iot.platform.repository.gateway.GatewayTaskRepository;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.ProcessResult;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.UUID;

/** 0x22 任务配置上报：把网关当前任务定义落到 iot_gateway_task。 */
@Component
public class TaskConfigUplinkPersistenceService {

    private final GatewayTaskRepository repository;
    private final ObjectMapper mapper = new ObjectMapper();

    public TaskConfigUplinkPersistenceService(GatewayTaskRepository repository) {
        this.repository = repository;
    }

    public ProcessResult apply(String gatewayCode, JsonNode decoded) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode tasks = decoded.path("tasks");
        if (!tasks.isArray()) {
            return ProcessResult.success(0, 1);
        }
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            return ProcessResult.success(0, tasks.size());
        }
        int processed = 0;
        int skipped = 0;
        for (JsonNode item : tasks) {
            Integer taskNo = intOf(item.get("taskId"));
            if (taskNo == null || taskNo < 1 || taskNo > 255) {
                skipped++;
                continue;
            }
            List<GatewayTask> rows = repository.findAll(Wrappers.<GatewayTask>lambdaQuery()
                    .eq(GatewayTask::getGatewayCode, gatewayCode)
                    .eq(GatewayTask::getTaskNo, taskNo));
            boolean isNew = rows.isEmpty();
            GatewayTask task = isNew ? new GatewayTask() : rows.get(0);
            Date now = new Date();
            if (isNew) {
                task.setId(UUID.randomUUID().toString());
                task.setGatewayCode(gatewayCode);
                task.setTaskNo(taskNo);
                task.setTaskName("TASK-" + taskNo);
                task.setDeployStatus("PENDING");
                task.setCreatedAt(now);
            }
            Integer enabled = intOf(item.get("enabled"));
            task.setEnabled(enabled == null || enabled != 0);
            Integer triggerType = intOf(item.get("triggerType"));
            task.setTriggerType(Integer.valueOf(1).equals(triggerType) ? "TIME" : "CONDITION");
            String triggerTime = JsonNodeUtils.time3Text(item.get("triggerTime"));
            task.setTriggerTime(triggerTime == null ? "00:00:00" : triggerTime);
            task.setTriggers(toJsonArray(item.get("triggers")));
            task.setActions(toJsonArray(item.get("actions")));
            task.setUpdatedAt(now);
            repository.save(task);
            processed++;
        }
        return ProcessResult.success(processed, skipped);
    }

    private String toJsonArray(JsonNode node) {
        JsonNode array = node != null && node.isArray() ? node : mapper.createArrayNode();
        try {
            return mapper.writeValueAsString(array);
        } catch (Exception e) {
            return "[]";
        }
    }

    private static Integer intOf(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        String text = JsonNodeUtils.text(node);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
