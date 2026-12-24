package com.iot.platform.model.dto;

import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentPart;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.EquipmentPartDevice;
import com.iot.platform.model.EquipmentPartSensor;
import com.iot.platform.model.Sensor;

import java.util.List;

/** 装备管理请求/响应 DTO，避免直接把持久化模型暴露给组合写入接口。 */
public final class EquipmentDtos {

    private EquipmentDtos() {
    }

    /** 部件类型下的传感器/控制设备规格行。 */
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

    /** 装备类型保存请求：类型只维护基础字段，规格全部挂在部件类型下。 */
    public static class EquipmentTypeSaveRequest {
        private String code;
        private String defaultName;
        private String uiPageName;
        /** 地图图标 key，可空；空值表示按类型编码自动分配 */
        private String icon;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getDefaultName() { return defaultName; }
        public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
        public String getUiPageName() { return uiPageName; }
        public void setUiPageName(String uiPageName) { this.uiPageName = uiPageName; }
        public String getIcon() { return icon; }
        public void setIcon(String icon) { this.icon = icon; }
    }

    /** 部件类型保存请求：编码 2-8 位唯一，规格整体覆盖写。 */
    public static class PartClassSaveRequest {
        private String code;
        private Integer seq;
        private String defaultName;
        private List<TypeMemberRequest> sensors;
        private List<TypeMemberRequest> devices;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public Integer getSeq() { return seq; }
        public void setSeq(Integer seq) { this.seq = seq; }
        public String getDefaultName() { return defaultName; }
        public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
        public List<TypeMemberRequest> getSensors() { return sensors; }
        public void setSensors(List<TypeMemberRequest> sensors) { this.sensors = sensors; }
        public List<TypeMemberRequest> getDevices() { return devices; }
        public void setDevices(List<TypeMemberRequest> devices) { this.devices = devices; }
    }

    /** 装备成员（传感器/控制设备）请求行。 */
    public static class PartMemberRequest {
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

    /** 装备部件请求：partClassCode 必须属于装备类型，成员整体覆盖写。 */
    public static class EquipmentPartRequest {
        private String id;
        private String partClassCode;
        private Integer seq;
        private String partName;
        private List<PartMemberRequest> sensors;
        private List<PartMemberRequest> devices;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPartClassCode() { return partClassCode; }
        public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
        public Integer getSeq() { return seq; }
        public void setSeq(Integer seq) { this.seq = seq; }
        public String getPartName() { return partName; }
        public void setPartName(String partName) { this.partName = partName; }
        public List<PartMemberRequest> getSensors() { return sensors; }
        public void setSensors(List<PartMemberRequest> sensors) { this.sensors = sensors; }
        public List<PartMemberRequest> getDevices() { return devices; }
        public void setDevices(List<PartMemberRequest> devices) { this.devices = devices; }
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
        private List<EquipmentPartRequest> parts;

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
        public List<EquipmentPartRequest> getParts() { return parts; }
        public void setParts(List<EquipmentPartRequest> parts) { this.parts = parts; }
    }

    public static class PartClassDetail {
        private EquipmentPartClass partClass;
        private List<EquipmentPartClassSensor> sensors;
        private List<EquipmentPartClassDevice> devices;

        public EquipmentPartClass getPartClass() { return partClass; }
        public void setPartClass(EquipmentPartClass partClass) { this.partClass = partClass; }
        public List<EquipmentPartClassSensor> getSensors() { return sensors; }
        public void setSensors(List<EquipmentPartClassSensor> sensors) { this.sensors = sensors; }
        public List<EquipmentPartClassDevice> getDevices() { return devices; }
        public void setDevices(List<EquipmentPartClassDevice> devices) { this.devices = devices; }
    }

    public static class EquipmentTypeDetail {
        private EquipmentClass type;
        /** 部件类型列表（含规格计数） */
        private List<EquipmentPartClass> parts;

        public EquipmentClass getType() { return type; }
        public void setType(EquipmentClass type) { this.type = type; }
        public List<EquipmentPartClass> getParts() { return parts; }
        public void setParts(List<EquipmentPartClass> parts) { this.parts = parts; }
    }

    public static class EquipmentPartDetail {
        private EquipmentPart part;
        private List<EquipmentPartSensor> sensors;
        private List<EquipmentPartDevice> devices;

        public EquipmentPart getPart() { return part; }
        public void setPart(EquipmentPart part) { this.part = part; }
        public List<EquipmentPartSensor> getSensors() { return sensors; }
        public void setSensors(List<EquipmentPartSensor> sensors) { this.sensors = sensors; }
        public List<EquipmentPartDevice> getDevices() { return devices; }
        public void setDevices(List<EquipmentPartDevice> devices) { this.devices = devices; }
    }

    public static class EquipmentDetail {
        private Equipment equipment;
        /** 部件实例列表（每个部件内嵌成员） */
        private List<EquipmentPartDetail> parts;
        /** 兼容展平视图：全部部件的传感器/设备成员按部件序拼接，供详情容器页/个性化页使用 */
        private List<EquipmentPartSensor> sensors;
        private List<EquipmentPartDevice> devices;

        public Equipment getEquipment() { return equipment; }
        public void setEquipment(Equipment equipment) { this.equipment = equipment; }
        public List<EquipmentPartDetail> getParts() { return parts; }
        public void setParts(List<EquipmentPartDetail> parts) { this.parts = parts; }
        public List<EquipmentPartSensor> getSensors() { return sensors; }
        public void setSensors(List<EquipmentPartSensor> sensors) { this.sensors = sensors; }
        public List<EquipmentPartDevice> getDevices() { return devices; }
        public void setDevices(List<EquipmentPartDevice> devices) { this.devices = devices; }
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
