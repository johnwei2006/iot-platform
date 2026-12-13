import request from '../request';
import type { ApiResponse, Device, OrgRecord } from '@/types';
import type { NodeEntity } from './node';
import type { SensorEntity, SensorHistoryPoint } from './sensor';
import type { DeviceCtrlEntity, GatewayEntryVO } from './device';
import type { AreaEntity } from './area';

export type ProductionKind = 'GATEWAY' | 'NODE' | 'SENSOR' | 'CTRL';

/**
 * 生产管理 API：
 * - 列表返回全量设备（含已分配），前端展示分配状态与归属机构；
 * - 生产入库（编号后端自动生成、不属于任何机构）；
 * - 更新/删除仅对未分配设备有效（已分配返回 403）；
 * - 网关级联分配机构。
 *
 * 生产管理是平台级「生产设备池」视图：数据可见范围为平台全量，
 * 因此详情/历史/区域/机构一律走这里的平台级端点，而不是物联网侧按机构过滤的接口。
 */

export interface AssignStat { nodes: number; sensors: number; devices: number }

/* ---------- 生产网关 ---------- */

export function listProductionGateways(): Promise<ApiResponse<Device[]>> {
  return request<Device[]>({ url: '/api/production/gateways', method: 'GET' });
}

/** 未分配网关（归属下拉与分配候选）。 */
export function listUnassignedGateways(): Promise<ApiResponse<Device[]>> {
  return request<Device[]>({ url: '/api/production/gateways/unassigned', method: 'GET' });
}

export function createProductionGateway(data: Partial<Device>): Promise<ApiResponse<Device>> {
  return request<Device>({ url: '/api/production/gateways', method: 'POST', data });
}

export function updateProductionGateway(id: string, data: Partial<Device>): Promise<ApiResponse<Device>> {
  return request<Device>({ url: `/api/production/gateways/${id}`, method: 'PUT', data });
}

export function deleteProductionGateway(id: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/production/gateways/${id}`, method: 'DELETE' });
}

export function assignGatewayOrg(id: string, orgCode: string): Promise<ApiResponse<AssignStat>> {
  return request<AssignStat>({ url: `/api/production/gateways/${id}/assign`, method: 'POST', data: { orgCode } });
}

/* ---------- 生产节点 ---------- */

export function listProductionNodes(gatewayCode?: string): Promise<ApiResponse<NodeEntity[]>> {
  return request<NodeEntity[]>({
    url: '/api/production/nodes',
    method: 'GET',
    params: gatewayCode ? { gatewayCode } : undefined,
  });
}

/** 节点详情（平台级可见，不按机构过滤）。 */
export function getProductionNode(id: string): Promise<ApiResponse<NodeEntity>> {
  return request<NodeEntity>({ url: `/api/production/nodes/${id}`, method: 'GET' });
}

/** 节点绑定/解绑网关（网关控制台用；仅改写 gatewayCode）。 */
export function bindProductionNodeGateway(id: string, gatewayCode: string): Promise<ApiResponse<NodeEntity>> {
  return request<NodeEntity>({
    url: `/api/production/nodes/${id}/binding`,
    method: 'PUT',
    data: { gatewayCode },
  });
}

/** 未分配节点（归属下拉候选）。 */
export function listUnassignedNodes(): Promise<ApiResponse<NodeEntity[]>> {
  return request<NodeEntity[]>({ url: '/api/production/nodes/unassigned', method: 'GET' });
}

export function createProductionNode(data: Partial<NodeEntity>): Promise<ApiResponse<NodeEntity>> {
  return request<NodeEntity>({ url: '/api/production/nodes', method: 'POST', data });
}

export function updateProductionNode(id: string, data: Partial<NodeEntity>): Promise<ApiResponse<NodeEntity>> {
  return request<NodeEntity>({ url: `/api/production/nodes/${id}`, method: 'PUT', data });
}

export function deleteProductionNode(id: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/production/nodes/${id}`, method: 'DELETE' });
}

/* ---------- 生产传感器 ---------- */

export function listProductionSensors(nodeCode?: string): Promise<ApiResponse<SensorEntity[]>> {
  return request<SensorEntity[]>({
    url: '/api/production/sensors',
    method: 'GET',
    params: nodeCode ? { nodeCode } : undefined,
  });
}

/** 传感器详情（平台级可见，不按机构过滤）。 */
export function getProductionSensor(id: string): Promise<ApiResponse<SensorEntity>> {
  return request<SensorEntity>({ url: `/api/production/sensors/${id}`, method: 'GET' });
}

/** 传感器历史曲线（平台级可见，不按机构过滤）。 */
export function getProductionSensorHistory(
  id: string,
  from?: number,
  to?: number,
): Promise<ApiResponse<SensorHistoryPoint[]>> {
  return request<SensorHistoryPoint[]>({
    url: `/api/production/sensors/${id}/history`,
    method: 'GET',
    params: { from, to },
  });
}

export function createProductionSensor(data: Partial<SensorEntity>): Promise<ApiResponse<SensorEntity>> {
  return request<SensorEntity>({ url: '/api/production/sensors', method: 'POST', data });
}

export function updateProductionSensor(id: string, data: Partial<SensorEntity>): Promise<ApiResponse<SensorEntity>> {
  return request<SensorEntity>({ url: `/api/production/sensors/${id}`, method: 'PUT', data });
}

export function deleteProductionSensor(id: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/production/sensors/${id}`, method: 'DELETE' });
}

/* ---------- 生产控制设备 ---------- */

export function listProductionControlDevices(nodeCode?: string): Promise<ApiResponse<DeviceCtrlEntity[]>> {
  return request<DeviceCtrlEntity[]>({
    url: '/api/production/control-devices',
    method: 'GET',
    params: nodeCode ? { nodeCode } : undefined,
  });
}

/** 控制设备详情（平台级可见，不按机构过滤）。 */
export function getProductionControlDevice(id: string): Promise<ApiResponse<DeviceCtrlEntity>> {
  return request<DeviceCtrlEntity>({ url: `/api/production/control-devices/${id}`, method: 'GET' });
}

/** 控制设备 -> 下发三元组（网关编码/节点编码/通道）。 */
export function getProductionControlDeviceEntry(id: string): Promise<ApiResponse<GatewayEntryVO>> {
  return request<GatewayEntryVO>({
    url: `/api/production/control-devices/${id}/gateway-entry`,
    method: 'GET',
  });
}

export function createProductionControlDevice(data: Partial<DeviceCtrlEntity>): Promise<ApiResponse<DeviceCtrlEntity>> {
  return request<DeviceCtrlEntity>({ url: '/api/production/control-devices', method: 'POST', data });
}

export function updateProductionControlDevice(id: string, data: Partial<DeviceCtrlEntity>): Promise<ApiResponse<DeviceCtrlEntity>> {
  return request<DeviceCtrlEntity>({ url: `/api/production/control-devices/${id}`, method: 'PUT', data });
}

export function deleteProductionControlDevice(id: string): Promise<ApiResponse<null>> {
  return request<null>({ url: `/api/production/control-devices/${id}`, method: 'DELETE' });
}

/** 表单打开时获取下一个自动编号（网关/节点按类型；传感器/设备需归属节点+通道）。 */
export function getNextProductionCode(kind: ProductionKind, params?: { type?: number; nodeCode?: string; channel?: string }): Promise<ApiResponse<string>> {
  return request<string>({ url: '/api/production/next-code', method: 'GET', params: { kind, ...params } });
}

/** 编号唯一性校验；id 用于编辑时排除自身。 */
export function checkProductionCode(kind: ProductionKind, code: string, id?: string): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: '/api/production/check-code', method: 'GET', params: { kind, code, id } });
}

/* ---------- 平台级基础数据 ---------- */

/** 区域列表（平台级全量，供节点/设备表单选择安装区域）。 */
export function listProductionAreas(): Promise<ApiResponse<AreaEntity[]>> {
  return request<AreaEntity[]>({ url: '/api/production/areas', method: 'GET' });
}

/** 机构清单（平台级全量，供分配机构下拉与归属机构展示）。 */
export function listProductionOrgs(): Promise<ApiResponse<OrgRecord[]>> {
  return request<OrgRecord[]>({ url: '/api/production/orgs', method: 'GET' });
}
