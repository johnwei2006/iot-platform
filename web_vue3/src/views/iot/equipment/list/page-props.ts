import type { EquipmentDetail, EquipmentMemberEntity } from '@/api/iot/equipment';
import type { SensorEntity } from '@/api/iot/sensor';
import type { DeviceCtrlEntity } from '@/api/iot/device';

/**
 * 个性化装备详情页统一 props：
 * 容器页（equipment-detail.vue）按装备类型 uiPageName 解析 ./list/<uiPageName>.vue
 * 并把以下数据传入个性化页面。成员行 = 装备成员 + availableEquipmentMembers
 * 反查到的完整实体（unit/channel/nodeCode/status/online/类型 code）。
 */
export interface EquipmentSensorRow extends EquipmentMemberEntity {
  entity?: SensorEntity;
  /** 传感器小类 code（如 9002 施肥阀门开度），来自反查实体 */
  classType?: string;
  /** 小类名称（经 /api/dicts/sensor-class-type 解析） */
  typeName?: string;
}

export interface EquipmentDeviceRow extends EquipmentMemberEntity {
  entity?: DeviceCtrlEntity;
  /** 控制设备小类 code（如 6201/9002），来自反查实体 */
  classType?: string;
  /** 小类名称（经 /api/dicts/device-class-type 解析） */
  typeName?: string;
}

export interface EquipmentPersonalPageProps {
  detail: EquipmentDetail;
  sensors: EquipmentSensorRow[];
  devices: EquipmentDeviceRow[];
}
