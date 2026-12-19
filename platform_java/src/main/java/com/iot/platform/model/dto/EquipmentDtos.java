package com.iot.platform.model.dto;

import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;
import com.iot.platform.model.EquipmentDevice;
import com.iot.platform.model.EquipmentSensor;
import com.iot.platform.model.Sensor;

import java.util.List;

/** 装备管理请求/响应 DTO，避免直接把持久化模型暴露给组合写入接口。 */
public final class EquipmentDtos {

    private EquipmentDtos() {
    }

    public static class TypeMemberRequest {
        private Integer seq;
        private String sensorClassType;
        private String deviceClassType;
        private String defaultName;

        public Integer getSeq() { return seq; }
        public void setSeq(Integer seq) { this.seq = seq; }
        public String getSensorClassType() { return sensorClassType; }
        public void setSensorClassType(String sensorClassType) { this.sensorClassType = sensorClassType; }
        public String getDeviceClassType() { return deviceClassType; }
        public void setDeviceClassType(String deviceClassType) { this.deviceClassType = deviceClassType; }
        public String getDefaultName() { return defaultName; }
        public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
    }

    public static class EquipmentTypeSaveRequest {
        private String code;
        private String defaultName;
        private String uiPageName;
        /** 地图图标 key，可空；空值表示按类型编码自动分配 */
        private String icon;
        private List<TypeMemberRequest> sensors;
        private List<TypeMemberRequest> devices;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getDefaultName() { return defaultName; }
        public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
        public String getUiPageName() { return uiPageName; }
        public void setUiPageName(String uiPageName) { this.uiPageName = uiPageName; }
        public String getIcon() { return icon; }
        public void setIcon(String icon) { this.icon = icon; }
        public List<TypeMemberRequest> getSensors() { return sensors; }
        public void setSensors(List<TypeMemberRequest> sensors) { this.sensors = sensors; }
        public List<TypeMemberRequest> getDevices() { return devices; }
        public void setDevices(List<TypeMemberRequest> devices) { this.devices = devices; }
    }

    public static class EquipmentMemberRequest {
        private String id;
        private String sensorId;
        private String deviceId;
        private String sensorCode;
        private String deviceCode;
        private Integer seq;
        private String name;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getSensorId() { return sensorId; }
        public void setSensorId(String sensorId) { this.sensorId = sensorId; }
        public String getDeviceId() { return deviceId; }
        public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
        public String getSensorCode() { return sensorCode; }
        public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
        public String getDeviceCode() { return deviceCode; }
        public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
        public Integer getSeq() { return seq; }
        public void setSeq(Integer seq) { this.seq = seq; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }

    public static class EquipmentSaveRequest {
        private String orgCode;
        private String classCode;
        private String code;
        private String name;
        private String uiPageName;
        /** 地图选点结果，可空；空串表示清空 */
        private String longitude;
        private String latitude;
        /** 安装地址：地图反算后支持手动修改，可空 */
        private String address;
        private List<EquipmentMemberRequest> sensors;
        private List<EquipmentMemberRequest> devices;

        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
        public String getClassCode() { return classCode; }
        public void setClassCode(String classCode) { this.classCode = classCode; }
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getUiPageName() { return uiPageName; }
        public void setUiPageName(String uiPageName) { this.uiPageName = uiPageName; }
        public String getLongitude() { return longitude; }
        public void setLongitude(String longitude) { this.longitude = longitude; }
        public String getLatitude() { return latitude; }
        public void setLatitude(String latitude) { this.latitude = latitude; }
        public String getAddress() { return address; }
        public void setAddress(String address) { this.address = address; }
        public List<EquipmentMemberRequest> getSensors() { return sensors; }
        public void setSensors(List<EquipmentMemberRequest> sensors) { this.sensors = sensors; }
        public List<EquipmentMemberRequest> getDevices() { return devices; }
        public void setDevices(List<EquipmentMemberRequest> devices) { this.devices = devices; }
    }

    public static class EquipmentTypeDetail {
        private EquipmentClass type;
        private List<EquipmentClassSensor> sensors;
        private List<EquipmentClassDevice> devices;

        public EquipmentClass getType() { return type; }
        public void setType(EquipmentClass type) { this.type = type; }
        public List<EquipmentClassSensor> getSensors() { return sensors; }
        public void setSensors(List<EquipmentClassSensor> sensors) { this.sensors = sensors; }
        public List<EquipmentClassDevice> getDevices() { return devices; }
        public void setDevices(List<EquipmentClassDevice> devices) { this.devices = devices; }
    }

    public static class EquipmentDetail {
        private Equipment equipment;
        private List<EquipmentSensor> sensors;
        private List<EquipmentDevice> devices;

        public Equipment getEquipment() { return equipment; }
        public void setEquipment(Equipment equipment) { this.equipment = equipment; }
        public List<EquipmentSensor> getSensors() { return sensors; }
        public void setSensors(List<EquipmentSensor> sensors) { this.sensors = sensors; }
        public List<EquipmentDevice> getDevices() { return devices; }
        public void setDevices(List<EquipmentDevice> devices) { this.devices = devices; }
    }

    public static class AvailableMembers {
        private List<Sensor> sensors;
        private List<DeviceCtrl> devices;

        public List<Sensor> getSensors() { return sensors; }
        public void setSensors(List<Sensor> sensors) { this.sensors = sensors; }
        public List<DeviceCtrl> getDevices() { return devices; }
        public void setDevices(List<DeviceCtrl> devices) { this.devices = devices; }
    }
}
