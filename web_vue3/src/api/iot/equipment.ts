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
  sensorCount?: number;
  deviceCount?: number;
}

export interface EquipmentClassSensorEntity {
  id?: string;
  classCode?: string;
  seq?: number;
  sensorClassType?: string;
  defaultName?: string;
}

export interface EquipmentClassDeviceEntity {
  id?: string;
  classCode?: string;
  seq?: number;
  deviceClassType?: string;
  defaultName?: string;
}

export interface EquipmentTypeDetail {
  type: EquipmentClassEntity;
  sensors: EquipmentClassSensorEntity[];
  devices: EquipmentClassDeviceEntity[];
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
  sensors: TypeMemberRequest[];
  devices: TypeMemberRequest[];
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
  sensorCount?: number;
  deviceCount?: number;
}

export interface EquipmentMemberEntity {
  id?: string;
  equipmentId?: string;
  seq?: number;
  sensorId?: string;
  sensorCode?: string;
  deviceId?: string;
  deviceCode?: string;
  name?: string;
}

export interface EquipmentDetail {
  equipment: EquipmentEntity;
  sensors: EquipmentMemberEntity[];
  devices: EquipmentMemberEntity[];
}

export interface EquipmentMemberRequest {
  id?: string;
  sensorId?: string;
  deviceId?: string;
  sensorCode?: string;
  deviceCode?: string;
  seq?: number;
  name?: string;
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
  sensors: EquipmentMemberRequest[];
  devices: EquipmentMemberRequest[];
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

export function getEquipmentTypeMembers(code: string): Promise<ApiResponse<Pick<EquipmentTypeDetail, 'sensors' | 'devices'>>> {
  return request<Pick<EquipmentTypeDetail, 'sensors' | 'devices'>>({
    url: `/api/equipment-types/${encodeURIComponent(code)}/members`,
    method: 'GET',
  });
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

export function availableEquipmentMembers(classCode: string): Promise<ApiResponse<AvailableEquipmentMembers>> {
  return request<AvailableEquipmentMembers>({
    url: '/api/equipments/available-members',
    method: 'GET',
    params: { classCode },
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
