import request from '../request';
import type { ApiResponse } from '@/types';
import type { SensorEntity } from './sensor';
import type { DeviceCtrlEntity } from './device';

/** 装备类型（全局字典，code 为 6 位）。 */
export interface EquipmentClassEntity {
  id?: string;
  code: string;
  defaultName?: string;
  uiPageName?: string;
  /** 地图图标 key，空则由前端按类型编码自动分配 */
  icon?: string;
  createBy?: string;
  createTime?: string;
  partCount?: number;
}

/** 装备部件类型（全局字典，partClassCode 为 2-8 位，挂在装备类型下）。 */
export interface EquipmentPartClassEntity {
  id?: string;
  equipmentClassCode?: string;
  seq?: number;
  partClassCode: string;
  partDefaultName?: string;
  createBy?: string;
  createTime?: string;
  sensorCount?: number;
  deviceCount?: number;
}

export interface EquipmentPartClassSensorEntity {
  id?: string;
  partClassCode?: string;
  seq?: number;
  sensorClassType?: string;
  sensorDefaultName?: string;
}

export interface EquipmentPartClassDeviceEntity {
  id?: string;
  partClassCode?: string;
  seq?: number;
  deviceClassType?: string;
  deviceDefaultName?: string;
}

export interface EquipmentTypeDetail {
  type: EquipmentClassEntity;
  parts: EquipmentPartClassEntity[];
}

export interface TypeMemberRequest {
  seq?: number;
  sensorClassType?: string;
  deviceClassType?: string;
  defaultName?: string;
}

export interface EquipmentTypeSaveRequest {
  code: string;
  defaultName?: string;
  uiPageName?: string;
  icon?: string;
}

export interface PartClassSaveRequest {
  code: string;
  seq?: number;
  defaultName?: string;
  sensors: TypeMemberRequest[];
  devices: TypeMemberRequest[];
}

export interface PartClassDetail {
  partClass: EquipmentPartClassEntity;
  sensors: EquipmentPartClassSensorEntity[];
  devices: EquipmentPartClassDeviceEntity[];
}

/** 装备实例（归属机构，由装备类型创建）。 */
export interface EquipmentEntity {
  id?: string;
  orgCode?: string;
  classCode: string;
  code?: string;
  name?: string;
  uiPageName?: string;
  /** 地图选点与安装地址 */
  longitude?: string;
  latitude?: string;
  address?: string;
  createTime?: string;
  updateBy?: string;
  updateTime?: string;
  partCount?: number;
}

/** 装备部件实例：成员挂部件，partId 关联 iot_equipment_part.id。 */
export interface EquipmentPartEntity {
  id?: string;
  partClassCode: string;
  equipmentClassCode?: string;
  equipmentId?: string;
  seq?: number;
  partName?: string;
  sensorCount?: number;
  deviceCount?: number;
}

export interface EquipmentPartSensorEntity {
  id?: string;
  partId?: string;
  partClassCode?: string;
  seq?: number;
  sensorId?: string;
  sensorCode?: string;
  sensorName?: string;
}

export interface EquipmentPartDeviceEntity {
  id?: string;
  partId?: string;
  partClassCode?: string;
  seq?: number;
  deviceId?: string;
  deviceCode?: string;
  deviceName?: string;
}

export interface EquipmentPartDetail {
  part: EquipmentPartEntity;
  sensors: EquipmentPartSensorEntity[];
  devices: EquipmentPartDeviceEntity[];
}

export interface EquipmentDetail {
  equipment: EquipmentEntity;
  parts: EquipmentPartDetail[];
  /** 兼容展平视图：全部部件的成员按部件序拼接，供详情容器页/个性化页使用 */
  sensors: EquipmentPartSensorEntity[];
  devices: EquipmentPartDeviceEntity[];
}

export interface EquipmentPartMemberRequest {
  id?: string;
  sensorId?: string;
  deviceId?: string;
  sensorCode?: string;
  deviceCode?: string;
  seq?: number;
  name?: string;
}

export interface EquipmentPartRequest {
  id?: string;
  partClassCode: string;
  seq?: number;
  partName?: string;
  sensors: EquipmentPartMemberRequest[];
  devices: EquipmentPartMemberRequest[];
}

export interface EquipmentSaveRequest {
  orgCode?: string;
  classCode: string;
  /** 编辑时可修改装备编码；不传则保持不变 */
  code?: string;
  name?: string;
  uiPageName?: string;
  /** 地图选点结果，空串表示清空 */
  longitude?: string;
  latitude?: string;
  /** 安装地址：反算后可手动修改，空串表示清空 */
  address?: string;
  parts: EquipmentPartRequest[];
}

export interface AvailableEquipmentMembers {
  sensors: SensorEntity[];
  devices: DeviceCtrlEntity[];
}

/* ---------- 装备类型 ---------- */

export function listEquipmentTypes(): Promise<ApiResponse<EquipmentClassEntity[]>> {
  return request<EquipmentClassEntity[]>({ url: '/api/equipment-types', method: 'GET' });
}

export function getEquipmentType(code: string): Promise<ApiResponse<EquipmentTypeDetail>> {
  return request<EquipmentTypeDetail>({ url: `/api/equipment-types/${encodeURIComponent(code)}`, method: 'GET' });
}

export function createEquipmentType(data: EquipmentTypeSaveRequest): Promise<ApiResponse<EquipmentTypeDetail>> {
  return request<EquipmentTypeDetail>({ url: '/api/equipment-types', method: 'POST', data });
}

export function updateEquipmentType(code: string, data: EquipmentTypeSaveRequest): Promise<ApiResponse<EquipmentTypeDetail>> {
  return request<EquipmentTypeDetail>({ url: `/api/equipment-types/${encodeURIComponent(code)}`, method: 'PUT', data });
}

export function deleteEquipmentType(code: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/equipment-types/${encodeURIComponent(code)}`, method: 'DELETE' });
}

/* ---------- 装备部件类型 ---------- */

export function listEquipmentPartClasses(classCode: string): Promise<ApiResponse<EquipmentPartClassEntity[]>> {
  return request<EquipmentPartClassEntity[]>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes`,
    method: 'GET',
  });
}

export function getEquipmentPartClass(
  classCode: string,
  partClassCode: string,
): Promise<ApiResponse<PartClassDetail>> {
  return request<PartClassDetail>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes/${encodeURIComponent(partClassCode)}`,
    method: 'GET',
  });
}

export function getEquipmentPartClassMembers(
  classCode: string,
  partClassCode: string,
): Promise<ApiResponse<Pick<PartClassDetail, 'sensors' | 'devices'>>> {
  return request<Pick<PartClassDetail, 'sensors' | 'devices'>>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes/${encodeURIComponent(partClassCode)}/members`,
    method: 'GET',
  });
}

export function createEquipmentPartClass(
  classCode: string,
  data: PartClassSaveRequest,
): Promise<ApiResponse<PartClassDetail>> {
  return request<PartClassDetail>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes`,
    method: 'POST',
    data,
  });
}

export function updateEquipmentPartClass(
  classCode: string,
  partClassCode: string,
  data: PartClassSaveRequest,
): Promise<ApiResponse<PartClassDetail>> {
  return request<PartClassDetail>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes/${encodeURIComponent(partClassCode)}`,
    method: 'PUT',
    data,
  });
}

export function deleteEquipmentPartClass(classCode: string, partClassCode: string): Promise<ApiResponse<null>> {
  return request<null>({
    url: `/api/equipment-types/${encodeURIComponent(classCode)}/part-classes/${encodeURIComponent(partClassCode)}`,
    method: 'DELETE',
  });
}

/* ---------- 装备实例 ---------- */

export function listEquipments(): Promise<ApiResponse<EquipmentEntity[]>> {
  return request<EquipmentEntity[]>({ url: '/api/equipments', method: 'GET' });
}

export function getEquipment(id: string): Promise<ApiResponse<EquipmentDetail>> {
  return request<EquipmentDetail>({ url: `/api/equipments/${encodeURIComponent(id)}`, method: 'GET' });
}

export function nextEquipmentCode(classCode: string): Promise<ApiResponse<string>> {
  return request<string>({
    url: '/api/equipments/next-code',
    method: 'GET',
    params: { classCode },
  });
}

export function availableEquipmentMembers(
  classCode: string,
  partClassCode: string,
): Promise<ApiResponse<AvailableEquipmentMembers>> {
  return request<AvailableEquipmentMembers>({
    url: '/api/equipments/available-members',
    method: 'GET',
    params: { classCode, partClassCode },
  });
}

export function createEquipment(data: EquipmentSaveRequest): Promise<ApiResponse<EquipmentDetail>> {
  return request<EquipmentDetail>({ url: '/api/equipments', method: 'POST', data });
}

export function updateEquipment(id: string, data: EquipmentSaveRequest): Promise<ApiResponse<EquipmentDetail>> {
  return request<EquipmentDetail>({ url: `/api/equipments/${encodeURIComponent(id)}`, method: 'PUT', data });
}

export function deleteEquipment(id: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/equipments/${encodeURIComponent(id)}`, method: 'DELETE' });
}
