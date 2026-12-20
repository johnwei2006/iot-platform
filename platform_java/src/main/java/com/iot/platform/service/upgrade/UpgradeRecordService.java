package com.iot.platform.service.upgrade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.constant.UpgradeStatus;
import com.iot.platform.model.UpgradeRecord;
import com.iot.platform.model.UpgradeRecordStep;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.upgrade.UpgradeRecordRepository;
import com.iot.platform.repository.upgrade.UpgradeRecordStepRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 升级记录、升级步骤与 92 状态上报落库。 */
@Service
public class UpgradeRecordService {

    private final UpgradeRecordRepository repository;
    private final UpgradeRecordStepRepository stepRepository;

    public UpgradeRecordService(UpgradeRecordRepository repository,
                                UpgradeRecordStepRepository stepRepository) {
        this.repository = repository;
        this.stepRepository = stepRepository;
    }

    public Map<String, Object> page(int pageNo, int pageSize, String gatewayCode, String version,
                                    Integer firmwareType, Integer status, String startDate,
                                    String endDate, String orgPrefix) {
        int safePage = Math.max(1, pageNo);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        if (orgPrefix != null && orgPrefix.isEmpty()) return emptyPage(safePage, safeSize);

        LambdaQueryWrapper<UpgradeRecord> q = Wrappers.<UpgradeRecord>lambdaQuery()
                .eq(UpgradeRecord::getIsDeleted, 0);
        if (orgPrefix != null && !orgPrefix.isEmpty()) q.likeRight(UpgradeRecord::getOrgCode, orgPrefix);
        if (gatewayCode != null && !gatewayCode.isEmpty()) {
            q.like(UpgradeRecord::getGatewayCode, gatewayCode.trim());
        }
        if (version != null && !version.isEmpty()) {
            String like = "%" + version.trim() + "%";
            q.and(w -> w.like(UpgradeRecord::getSourceVersion, like)
                    .or().like(UpgradeRecord::getTargetVersion, like));
        }
        if (firmwareType != null) q.eq(UpgradeRecord::getFirmwareType, firmwareType);
        if (status != null) q.eq(UpgradeRecord::getStatus, status);
        if (startDate != null && !startDate.isBlank()) {
            Date start = Date.from(LocalDate.parse(startDate).atStartOfDay(ZoneId.systemDefault()).toInstant());
            q.ge(UpgradeRecord::getCreateTime, start);
        }
        if (endDate != null && !endDate.isBlank()) {
            Date end = Date.from(LocalDate.parse(endDate).plusDays(1)
                    .atStartOfDay(ZoneId.systemDefault()).toInstant());
            q.lt(UpgradeRecord::getCreateTime, end);
        }
        q.orderByDesc(UpgradeRecord::getCreateTime);

        Page<UpgradeRecord> result = repository.findPage(new Page<>(safePage, safeSize), q);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("records", result.getRecords());
        response.put("total", result.getTotal());
        response.put("page", result.getCurrent());
        response.put("size", result.getSize());
        response.put("pages", result.getPages());
        return response;
    }

    public UpgradeRecord findById(String id) { return repository.findById(id); }

    public UpgradeRecord findByRequestId(String requestId) { return repository.findByRequestId(requestId); }

    public UpgradeRecord findByUpgradeId(String upgradeId) { return repository.findByUpgradeId(upgradeId); }

    public UpgradeRecord save(UpgradeRecord record, String subject) {
        if (record.getId() == null || record.getId().isEmpty()) record.setCreateBy(subject);
        record.setUpdateBy(subject);
        return repository.save(record);
    }

    public List<UpgradeRecordStep> steps(String recordId) {
        return stepRepository.findAll(Wrappers.<UpgradeRecordStep>lambdaQuery()
                .eq(UpgradeRecordStep::getRecordId, recordId)
                .orderByAsc(UpgradeRecordStep::getSeq));
    }

    public long countByFirmwareId(String firmwareId) {
        return repository.count(Wrappers.<UpgradeRecord>lambdaQuery()
                .eq(UpgradeRecord::getFirmwareId, firmwareId)
                .eq(UpgradeRecord::getIsDeleted, 0));
    }

    /** 记录一次 92 状态上报；重复 eventId+status 不重复落步骤。 */
    public void recordStatus(UplinkMessage message) {
        JsonNode decoded = message == null ? null : message.getServiceDataDecoded();
        if (decoded == null || decoded.isNull()) return;
        String upgradeId = decoded.path("id").asText("");
        if (upgradeId.isEmpty()) return;
        UpgradeRecord record = repository.findByUpgradeId(upgradeId);
        if (record == null) return;

        int status = decoded.path("status").asInt();
        int eventId = message.getEventId();
        LambdaQueryWrapper<UpgradeRecordStep> dup = Wrappers.<UpgradeRecordStep>lambdaQuery()
                .eq(UpgradeRecordStep::getRecordId, record.getId())
                .eq(UpgradeRecordStep::getStatus, status);
        if (eventId > 0) dup.eq(UpgradeRecordStep::getEventId, eventId);
        if (!stepRepository.findAll(dup).isEmpty()) return;

        Date now = new Date();
        UpgradeRecordStep step = new UpgradeRecordStep();
        step.setRecordId(record.getId());
        step.setUpgradeId(upgradeId);
        step.setGatewayCode(message.getGatewayId());
        step.setSeq(stepRepository.nextSeq(record.getId()));
        step.setStatus(status);
        step.setStatusText(UpgradeStatus.text(status));
        step.setPercent(decoded.path("percent").asInt());
        step.setNodeId(decoded.path("nodeId").asText(""));
        step.setEventId(eventId > 0 ? eventId : null);
        step.setReportedAt(now);
        stepRepository.save(step);

        record.setStatus(status);
        record.setStatusText(UpgradeStatus.text(status));
        record.setPercent(step.getPercent());
        if (record.getStartedAt() == null) record.setStartedAt(now);
        if (UpgradeStatus.isTerminal(status)) record.setFinishedAt(now);
        repository.save(record);
    }

    private static Map<String, Object> emptyPage(int page, int size) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("records", List.of());
        response.put("total", 0L);
        response.put("page", page);
        response.put("size", size);
        response.put("pages", 0L);
        return response;
    }
}
