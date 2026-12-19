package com.iot.platform.service.thirdparty;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.ThirdControlMappingMapper;
import com.iot.platform.mapper.ThirdDeviceMappingMapper;
import com.iot.platform.mapper.ThirdEndpointMapper;
import com.iot.platform.mapper.ThirdMetricMappingMapper;
import com.iot.platform.mapper.ThirdVendorMapper;
import com.iot.platform.model.ThirdControlMapping;
import com.iot.platform.model.ThirdDeviceMapping;
import com.iot.platform.model.ThirdEndpoint;
import com.iot.platform.model.ThirdMetricMapping;
import com.iot.platform.model.ThirdVendor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.UUID;

/**
 * 第三方对接配置维护（厂商 / 接入点 / 设备映射 / 指标映射 / 控制映射）。
 * 平台级配置（超管专属），逻辑删除；唯一性应用层预检 + DB 唯一键兜底。
 */
@Service
public class ThirdPartyConfigService {

    private static final Logger log = LoggerFactory.getLogger(ThirdPartyConfigService.class);

    private final ThirdVendorMapper vendorMapper;
    private final ThirdEndpointMapper endpointMapper;
    private final ThirdDeviceMappingMapper deviceMappingMapper;
    private final ThirdMetricMappingMapper metricMappingMapper;
    private final ThirdControlMappingMapper controlMappingMapper;

    public ThirdPartyConfigService(ThirdVendorMapper vendorMapper,
                                   ThirdEndpointMapper endpointMapper,
                                   ThirdDeviceMappingMapper deviceMappingMapper,
                                   ThirdMetricMappingMapper metricMappingMapper,
                                   ThirdControlMappingMapper controlMappingMapper) {
        this.vendorMapper = vendorMapper;
        this.endpointMapper = endpointMapper;
        this.deviceMappingMapper = deviceMappingMapper;
        this.metricMappingMapper = metricMappingMapper;
        this.controlMappingMapper = controlMappingMapper;
    }

    // ---------------- vendor ----------------

    public java.util.List<ThirdVendor> listVendors(String vendorCode, Integer status) {
        return vendorMapper.selectList(Wrappers.<ThirdVendor>lambdaQuery()
                .eq(ThirdVendor::getIsDeleted, 0)
                .eq(vendorCode != null && !vendorCode.isEmpty(), ThirdVendor::getVendorCode, vendorCode)
                .eq(status != null, ThirdVendor::getStatus, status)
                .orderByAsc(ThirdVendor::getVendorCode));
    }

    public ThirdVendor saveVendor(ThirdVendor vendor) {
        requireText(vendor == null ? null : vendor.getVendorCode(), "vendorCode");
        if (vendorMapper.selectCount(Wrappers.<ThirdVendor>lambdaQuery()
                .eq(ThirdVendor::getVendorCode, vendor.getVendorCode())
                .eq(ThirdVendor::getIsDeleted, 0)) > 0) {
            throw new IllegalArgumentException("vendor_code already exists: " + vendor.getVendorCode());
        }
        stamp(vendor);
        vendorMapper.insert(vendor);
        return vendor;
    }

    public ThirdVendor updateVendor(ThirdVendor vendor) {
        requireText(vendor == null ? null : vendor.getVendorCode(), "vendorCode");
        ThirdVendor existing = requireActive(vendorMapper.selectById(vendor.getId()), "vendor");
        existing.setVendorName(vendor.getVendorName());
        existing.setStatus(vendor.getStatus() == null ? existing.getStatus() : vendor.getStatus());
        existing.setContact(vendor.getContact());
        existing.setRemark(vendor.getRemark());
        existing.setUpdateTime(new Date());
        vendorMapper.updateById(existing);
        return existing;
    }

    public void deleteVendor(String id) {
        ThirdVendor existing = requireActive(vendorMapper.selectById(id), "vendor");
        existing.setIsDeleted(1);
        existing.setUpdateTime(new Date());
        vendorMapper.updateById(existing);
        log.info("third vendor deleted: {}", existing.getVendorCode());
    }

    // ---------------- endpoint ----------------

    public java.util.List<ThirdEndpoint> listEndpoints(String vendorCode, String channelType) {
        return endpointMapper.selectList(Wrappers.<ThirdEndpoint>lambdaQuery()
                .eq(ThirdEndpoint::getIsDeleted, 0)
                .eq(vendorCode != null && !vendorCode.isEmpty(), ThirdEndpoint::getVendorCode, vendorCode)
                .eq(channelType != null && !channelType.isEmpty(), ThirdEndpoint::getChannelType, channelType)
                .orderByAsc(ThirdEndpoint::getVendorCode));
    }

    public ThirdEndpoint saveEndpoint(ThirdEndpoint endpoint) {
        validateEndpoint(endpoint);
        requireVendorCode(endpoint.getVendorCode());
        stamp(endpoint);
        endpointMapper.insert(endpoint);
        return endpoint;
    }

    public ThirdEndpoint updateEndpoint(ThirdEndpoint endpoint) {
        validateEndpoint(endpoint);
        ThirdEndpoint existing = requireActive(endpointMapper.selectById(endpoint.getId()), "endpoint");
        existing.setDirection(endpoint.getDirection());
        existing.setStatus(endpoint.getStatus() == null ? existing.getStatus() : endpoint.getStatus());
        existing.setGatewayCode(endpoint.getGatewayCode());
        existing.setAuthType(endpoint.getAuthType());
        existing.setLoginPath(endpoint.getLoginPath());
        existing.setTenantId(endpoint.getTenantId());
        existing.setUsernameEnc(endpoint.getUsernameEnc());
        existing.setPasswordEnc(endpoint.getPasswordEnc());
        existing.setExtraParams(endpoint.getExtraParams());
        existing.setMqttBrokerUrl(endpoint.getMqttBrokerUrl());
        existing.setMqttUsername(endpoint.getMqttUsername());
        existing.setMqttPasswordEnc(endpoint.getMqttPasswordEnc());
        existing.setMqttTopics(endpoint.getMqttTopics());
        existing.setMqttQos(endpoint.getMqttQos());
        existing.setMqttClientIdPrefix(endpoint.getMqttClientIdPrefix());
        existing.setKeepaliveSeconds(endpoint.getKeepaliveSeconds());
        existing.setRestBaseUrl(endpoint.getRestBaseUrl());
        existing.setApiKeyEnc(endpoint.getApiKeyEnc());
        existing.setSecretEnc(endpoint.getSecretEnc());
        existing.setRestTimeoutMs(endpoint.getRestTimeoutMs());
        existing.setPollIntervalSeconds(endpoint.getPollIntervalSeconds());
        existing.setWebhookTokenEnc(endpoint.getWebhookTokenEnc());
        existing.setWebhookCallbackPath(endpoint.getWebhookCallbackPath());
        existing.setUpdateTime(new Date());
        endpointMapper.updateById(existing);
        return existing;
    }

    public void deleteEndpoint(String id) {
        ThirdEndpoint existing = requireActive(endpointMapper.selectById(id), "endpoint");
        existing.setIsDeleted(1);
        existing.setUpdateTime(new Date());
        endpointMapper.updateById(existing);
    }

    private void validateEndpoint(ThirdEndpoint endpoint) {
        requireText(endpoint == null ? null : endpoint.getVendorCode(), "vendorCode");
        String channelType = endpoint.getChannelType() == null ? "" : endpoint.getChannelType().trim();
        if (!ThirdEndpoint.CHANNEL_MQTT.equals(channelType)
                && !ThirdEndpoint.CHANNEL_REST.equals(channelType)) {
            throw new IllegalArgumentException("channelType must be MQTT or REST");
        }
        endpoint.setChannelType(channelType);
    }

    // ---------------- device mapping（设备级：采集节点 + 控制节点） ----------------

    public java.util.List<ThirdDeviceMapping> listDeviceMappings(String vendorCode, String gatewayCode,
                                                                 String deviceCategory) {
        return deviceMappingMapper.selectList(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                .eq(ThirdDeviceMapping::getIsDeleted, 0)
                .eq(vendorCode != null && !vendorCode.isEmpty(), ThirdDeviceMapping::getVendorCode, vendorCode)
                .eq(gatewayCode != null && !gatewayCode.isEmpty(), ThirdDeviceMapping::getGatewayCode, gatewayCode)
                .eq(deviceCategory != null && !deviceCategory.isEmpty(), ThirdDeviceMapping::getDeviceCategory, deviceCategory)
                .orderByAsc(ThirdDeviceMapping::getExternalDeviceId));
    }

    public ThirdDeviceMapping saveDeviceMapping(ThirdDeviceMapping mapping) {
        validateDeviceMapping(mapping);
        requireVendorCode(mapping.getVendorCode());
        checkUnique(deviceMappingMapper.selectCount(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                .eq(ThirdDeviceMapping::getVendorCode, mapping.getVendorCode())
                .eq(ThirdDeviceMapping::getExternalDeviceId, mapping.getExternalDeviceId())
                .eq(ThirdDeviceMapping::getIsDeleted, 0)), "device mapping");
        stamp(mapping);
        deviceMappingMapper.insert(mapping);
        return mapping;
    }

    public ThirdDeviceMapping updateDeviceMapping(ThirdDeviceMapping mapping) {
        validateDeviceMapping(mapping);
        ThirdDeviceMapping existing = requireActive(deviceMappingMapper.selectById(mapping.getId()), "device mapping");
        existing.setGatewayCode(mapping.getGatewayCode());
        existing.setDeviceCategory(mapping.getDeviceCategory());
        existing.setCollectNodeCode(mapping.getCollectNodeCode());
        existing.setControlNodeCode(mapping.getControlNodeCode());
        existing.setExtraParams(mapping.getExtraParams());
        existing.setStatus(mapping.getStatus() == null ? existing.getStatus() : mapping.getStatus());
        existing.setRemark(mapping.getRemark());
        existing.setUpdateTime(new Date());
        deviceMappingMapper.updateById(existing);
        return existing;
    }

    public void deleteDeviceMapping(String id) {
        ThirdDeviceMapping existing = requireActive(deviceMappingMapper.selectById(id), "device mapping");
        existing.setIsDeleted(1);
        existing.setUpdateTime(new Date());
        deviceMappingMapper.updateById(existing);
    }

    private void validateDeviceMapping(ThirdDeviceMapping mapping) {
        requireText(mapping == null ? null : mapping.getVendorCode(), "vendorCode");
        requireText(mapping.getGatewayCode(), "gatewayCode");
        requireText(mapping.getExternalDeviceId(), "externalDeviceId");
        requireText(mapping.getDeviceCategory(), "deviceCategory");
        requireText(mapping.getCollectNodeCode(), "collectNodeCode");
        requireText(mapping.getControlNodeCode(), "controlNodeCode");
    }

    // ---------------- metric mapping（指标级） ----------------

    public java.util.List<ThirdMetricMapping> listMetricMappings(String vendorCode, String externalDeviceId) {
        return metricMappingMapper.selectList(Wrappers.<ThirdMetricMapping>lambdaQuery()
                .eq(ThirdMetricMapping::getIsDeleted, 0)
                .eq(vendorCode != null && !vendorCode.isEmpty(), ThirdMetricMapping::getVendorCode, vendorCode)
                .eq(externalDeviceId != null && !externalDeviceId.isEmpty(),
                        ThirdMetricMapping::getExternalDeviceId, externalDeviceId)
                .orderByAsc(ThirdMetricMapping::getChannel));
    }

    public ThirdMetricMapping saveMetricMapping(ThirdMetricMapping mapping) {
        validateMetricMapping(mapping);
        requireVendorCode(mapping.getVendorCode());
        checkUnique(metricMappingMapper.selectCount(Wrappers.<ThirdMetricMapping>lambdaQuery()
                .eq(ThirdMetricMapping::getVendorCode, mapping.getVendorCode())
                .eq(ThirdMetricMapping::getExternalDeviceId, mapping.getExternalDeviceId())
                .eq(ThirdMetricMapping::getExternalMetric, mapping.getExternalMetric())
                .eq(ThirdMetricMapping::getIsDeleted, 0)), "metric mapping");
        stamp(mapping);
        metricMappingMapper.insert(mapping);
        return mapping;
    }

    public ThirdMetricMapping updateMetricMapping(ThirdMetricMapping mapping) {
        validateMetricMapping(mapping);
        ThirdMetricMapping existing = requireActive(metricMappingMapper.selectById(mapping.getId()), "metric mapping");
        existing.setSensorCode(mapping.getSensorCode());
        existing.setChannel(mapping.getChannel());
        existing.setSensorClassType(mapping.getSensorClassType());
        existing.setUnit(mapping.getUnit());
        existing.setScale(mapping.getScale());
        existing.setOffsetValue(mapping.getOffsetValue());
        existing.setStatus(mapping.getStatus() == null ? existing.getStatus() : mapping.getStatus());
        existing.setRemark(mapping.getRemark());
        existing.setUpdateTime(new Date());
        metricMappingMapper.updateById(existing);
        return existing;
    }

    public void deleteMetricMapping(String id) {
        ThirdMetricMapping existing = requireActive(metricMappingMapper.selectById(id), "metric mapping");
        existing.setIsDeleted(1);
        existing.setUpdateTime(new Date());
        metricMappingMapper.updateById(existing);
    }

    private void validateMetricMapping(ThirdMetricMapping mapping) {
        requireText(mapping == null ? null : mapping.getVendorCode(), "vendorCode");
        requireText(mapping.getExternalDeviceId(), "externalDeviceId");
        requireText(mapping.getExternalMetric(), "externalMetric");
        String kind = mapping.getDataKind() == null || mapping.getDataKind().trim().isEmpty()
                ? ThirdMetricMapping.KIND_SENSOR : mapping.getDataKind().trim();
        if (!ThirdMetricMapping.KIND_SENSOR.equals(kind)
                && !ThirdMetricMapping.KIND_STATUS.equals(kind)) {
            throw new IllegalArgumentException("dataKind must be SENSOR or STATUS");
        }
        mapping.setDataKind(kind);
        if (mapping.getChannel() == null) {
            mapping.setChannel(0);
        }
        if (mapping.getScale() == null) {
            mapping.setScale(BigDecimal.ONE);
        }
        if (mapping.getOffsetValue() == null) {
            mapping.setOffsetValue(BigDecimal.ZERO);
        }
    }

    // ---------------- control mapping（动作模板） ----------------

    public java.util.List<ThirdControlMapping> listControlMappings(String vendorCode, String deviceCategory) {
        return controlMappingMapper.selectList(Wrappers.<ThirdControlMapping>lambdaQuery()
                .eq(ThirdControlMapping::getIsDeleted, 0)
                .eq(vendorCode != null && !vendorCode.isEmpty(), ThirdControlMapping::getVendorCode, vendorCode)
                .eq(deviceCategory != null && !deviceCategory.isEmpty(),
                        ThirdControlMapping::getDeviceCategory, deviceCategory)
                .orderByAsc(ThirdControlMapping::getDeviceCategory, ThirdControlMapping::getAction));
    }

    public ThirdControlMapping saveControlMapping(ThirdControlMapping mapping) {
        validateControlMapping(mapping);
        requireVendorCode(mapping.getVendorCode());
        checkUnique(controlMappingMapper.selectCount(Wrappers.<ThirdControlMapping>lambdaQuery()
                .eq(ThirdControlMapping::getVendorCode, mapping.getVendorCode())
                .eq(ThirdControlMapping::getDeviceCategory, mapping.getDeviceCategory())
                .eq(ThirdControlMapping::getAction, mapping.getAction())
                .eq(ThirdControlMapping::getIsDeleted, 0)), "control mapping");
        stamp(mapping);
        controlMappingMapper.insert(mapping);
        return mapping;
    }

    public ThirdControlMapping updateControlMapping(ThirdControlMapping mapping) {
        validateControlMapping(mapping);
        ThirdControlMapping existing = requireActive(controlMappingMapper.selectById(mapping.getId()), "control mapping");
        existing.setHttpPath(mapping.getHttpPath());
        existing.setBodyTemplate(mapping.getBodyTemplate());
        existing.setSuccessCondition(mapping.getSuccessCondition());
        existing.setFeedbackMode(mapping.getFeedbackMode());
        existing.setExtraParams(mapping.getExtraParams());
        existing.setStatus(mapping.getStatus() == null ? existing.getStatus() : mapping.getStatus());
        existing.setRemark(mapping.getRemark());
        existing.setUpdateTime(new Date());
        controlMappingMapper.updateById(existing);
        return existing;
    }

    public void deleteControlMapping(String id) {
        ThirdControlMapping existing = requireActive(controlMappingMapper.selectById(id), "control mapping");
        existing.setIsDeleted(1);
        existing.setUpdateTime(new Date());
        controlMappingMapper.updateById(existing);
    }

    private void validateControlMapping(ThirdControlMapping mapping) {
        requireText(mapping == null ? null : mapping.getVendorCode(), "vendorCode");
        requireText(mapping.getDeviceCategory(), "deviceCategory");
        requireText(mapping.getAction(), "action");
        requireText(mapping.getHttpPath(), "httpPath");
        String mode = mapping.getFeedbackMode() == null ? ThirdControlMapping.MODE_SYNC
                : mapping.getFeedbackMode().trim();
        if (!ThirdControlMapping.MODE_SYNC.equals(mode)
                && !ThirdControlMapping.MODE_CALLBACK.equals(mode)
                && !ThirdControlMapping.MODE_POLL.equals(mode)) {
            throw new IllegalArgumentException("feedbackMode must be SYNC_RESULT/VENDOR_CALLBACK/POLL_STATUS");
        }
        mapping.setFeedbackMode(mode);
    }

    // ---------------- helpers ----------------

    private void requireVendorCode(String vendorCode) {
        ThirdVendor vendor = vendorMapper.selectOne(Wrappers.<ThirdVendor>lambdaQuery()
                .eq(ThirdVendor::getVendorCode, vendorCode)
                .eq(ThirdVendor::getIsDeleted, 0)
                .last("LIMIT 1"));
        if (vendor == null) {
            throw new IllegalArgumentException("vendor not found: " + vendorCode);
        }
    }

    private static <T> T requireActive(T entity, String label) {
        if (entity == null) {
            throw new IllegalArgumentException(label + " not found");
        }
        Integer deleted = null;
        try {
            deleted = (Integer) entity.getClass().getMethod("getIsDeleted").invoke(entity);
        } catch (Exception ignored) {
            // 未实现该 getter 的模型按有效处理
        }
        if (deleted != null && deleted != 0) {
            throw new IllegalArgumentException(label + " not found");
        }
        return entity;
    }

    private static void checkUnique(Long count, String label) {
        if (count != null && count > 0) {
            throw new IllegalArgumentException(label + " already exists");
        }
    }

    private static void stamp(Object entity) {
        Date now = new Date();
        try {
            entity.getClass().getMethod("setId", String.class).invoke(entity, UUID.randomUUID().toString());
            entity.getClass().getMethod("setCreateTime", Date.class).invoke(entity, now);
            entity.getClass().getMethod("setUpdateTime", Date.class).invoke(entity, now);
            entity.getClass().getMethod("setIsDeleted", Integer.class).invoke(entity, 0);
        } catch (Exception e) {
            throw new IllegalStateException("failed to stamp entity " + entity.getClass(), e);
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
    }
}
