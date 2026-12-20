package com.iot.platform.service.upgrade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.model.UpgradeHardware;
import com.iot.platform.repository.upgrade.UpgradeHardwareRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 固件定义 CRUD 与分页查询。 */
@Service
public class UpgradeHardwareService {

    private final UpgradeHardwareRepository repository;

    public UpgradeHardwareService(UpgradeHardwareRepository repository) { this.repository = repository; }

    public Map<String, Object> page(int pageNo, int pageSize, String transferProtocol, String keyword,
                                    Integer firmwareType, Integer differential, String startDate,
                                    String endDate, String orgPrefix) {
        int safePage = Math.max(1, pageNo);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        if (orgPrefix != null && orgPrefix.isEmpty()) return emptyPage(safePage, safeSize);

        var q = Wrappers.<UpgradeHardware>lambdaQuery()
                .eq(UpgradeHardware::getIsDeleted, 0);
        if (orgPrefix != null && !orgPrefix.isEmpty()) q.likeRight(UpgradeHardware::getOrgCode, orgPrefix);
        if (transferProtocol != null && !transferProtocol.isEmpty()) {
            q.eq(UpgradeHardware::getTransferProtocol, transferProtocol);
        }
        if (firmwareType != null) q.eq(UpgradeHardware::getFirmwareType, firmwareType);
        if (differential != null) q.eq(UpgradeHardware::getDifferential, differential);
        if (keyword != null && !keyword.isEmpty()) {
            String like = "%" + keyword.trim() + "%";
            q.and(w -> w.like(UpgradeHardware::getVersion, like)
                    .or().like(UpgradeHardware::getDescription, like));
        }
        applyDateRange(q, startDate, endDate);
        q.orderByDesc(UpgradeHardware::getCreateTime);

        Page<UpgradeHardware> result = repository.findPage(new Page<>(safePage, safeSize), q);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("records", result.getRecords());
        response.put("total", result.getTotal());
        response.put("page", result.getCurrent());
        response.put("size", result.getSize());
        response.put("pages", result.getPages());
        return response;
    }

    public UpgradeHardware get(String id) {
        UpgradeHardware hardware = repository.findById(id);
        return hardware != null && !Integer.valueOf(1).equals(hardware.getIsDeleted()) ? hardware : null;
    }

    public List<UpgradeHardware> listByType(Integer firmwareType) {
        var q = Wrappers.<UpgradeHardware>lambdaQuery()
                .eq(UpgradeHardware::getIsDeleted, 0)
                .eq(UpgradeHardware::getStatus, UpgradeHardware.ENABLED);
        if (firmwareType != null) q.eq(UpgradeHardware::getFirmwareType, firmwareType);
        q.orderByDesc(UpgradeHardware::getCreateTime);
        return repository.findAll(q);
    }

    public UpgradeHardware save(UpgradeHardware hardware, String subject) {
        if (hardware.getFirmwareType() == null || hardware.getFirmwareType() < 1 || hardware.getFirmwareType() > 4) {
            throw new IllegalArgumentException("固件类型必须为 1-4");
        }
        if (hardware.getVersion() == null || hardware.getVersion().isBlank()) {
            throw new IllegalArgumentException("版本号不能为空");
        }
        if (hardware.getAppType() == null) hardware.setAppType(hardware.getFirmwareType());
        if (hardware.getTransferProtocol() == null || hardware.getTransferProtocol().isBlank()) {
            hardware.setTransferProtocol("http");
        }
        if (hardware.getDifferential() == null) hardware.setDifferential(0);
        if (hardware.getStatus() == null || hardware.getStatus().isBlank()) {
            hardware.setStatus(UpgradeHardware.ENABLED);
        }
        if (hardware.getIsDeleted() == null) hardware.setIsDeleted(0);
        if (hardware.getId() == null || hardware.getId().isEmpty()) hardware.setCreateBy(subject);
        hardware.setUpdateBy(subject);
        return repository.save(hardware);
    }

    public void delete(String id, String subject) {
        UpgradeHardware hardware = get(id);
        if (hardware == null) throw new IllegalArgumentException("固件不存在");
        hardware.setIsDeleted(1);
        hardware.setStatus(UpgradeHardware.DISABLED);
        hardware.setUpdateBy(subject);
        repository.save(hardware);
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

    private static void applyDateRange(LambdaQueryWrapper<UpgradeHardware> q, String startDate, String endDate) {
        if (startDate != null && !startDate.isBlank()) {
            Date start = Date.from(LocalDate.parse(startDate).atStartOfDay(ZoneId.systemDefault()).toInstant());
            q.ge(UpgradeHardware::getCreateTime, start);
        }
        if (endDate != null && !endDate.isBlank()) {
            Date end = Date.from(LocalDate.parse(endDate).plusDays(1)
                    .atStartOfDay(ZoneId.systemDefault()).toInstant());
            q.lt(UpgradeHardware::getCreateTime, end);
        }
    }
}
