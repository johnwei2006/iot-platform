import request, { service } from '../request';
import type { ApiResponse } from '@/types';

export interface PageResult<T> {
  records: T[];
  total: number;
  page: number;
  size: number;
  pages: number;
}

export interface FirmwareRecord {
  id: string;
  orgCode?: string;
  firmwareType: number;
  appType?: number;
  transferProtocol: string;
  version: string;
  differential: number;
  baseVersion?: string;
  description?: string;
  filePath?: string;
  fileUrl?: string;
  md5?: string;
  fileSize?: number;
  status?: string;
  createBy?: string;
  createTime?: string;
  updateTime?: string;
}

export interface FirmwareQuery {
  page: number;
  size: number;
  transferProtocol?: string;
  keyword?: string;
  firmwareType?: number | '';
  differential?: number | '';
  startDate?: string;
  endDate?: string;
}

export interface GatewayUpgradeRow {
  gatewayCode: string;
  name?: string;
  orgCode?: string;
  gatewayType?: number;
  firmwareVersion?: string;
  status?: string;
  createdAt?: string;
}

export interface GatewayUpgradeQuery {
  page: number;
  size: number;
  orgName?: string;
  version?: string;
  gatewayType?: number | '';
  status?: string;
  orgCodes?: string[];
}

export interface UpgradeRecordRow {
  id: string;
  orgCode?: string;
  gatewayCode: string;
  gatewayName?: string;
  firmwareId?: string;
  firmwareType?: number;
  status?: number | null;
  statusText?: string;
  percent?: number;
  sourceVersion?: string;
  targetVersion?: string;
  startedAt?: string;
  finishedAt?: string;
  createTime?: string;
}

export interface UpgradeRecordQuery {
  page: number;
  size: number;
  gatewayCode?: string;
  version?: string;
  firmwareType?: number | '';
  status?: number | '';
  startDate?: string;
  endDate?: string;
}

export interface UpgradeStepRow {
  id: string;
  seq: number;
  status: number;
  statusText?: string;
  percent?: number;
  nodeId?: string;
  reportedAt?: string;
}

export function listFirmwares(query: FirmwareQuery): Promise<ApiResponse<PageResult<FirmwareRecord>>> {
  return request<PageResult<FirmwareRecord>>({ url: '/api/firmware', method: 'GET', params: query });
}

export function uploadFirmware(
  form: FormData,
  onProgress?: (percent: number) => void,
): Promise<ApiResponse<FirmwareRecord>> {
  return service.post('/api/firmware/upload', form, {
    onUploadProgress: (event) => {
      if (onProgress && event.total) onProgress(Math.round((event.loaded / event.total) * 100));
    },
  }) as unknown as Promise<ApiResponse<FirmwareRecord>>;
}

export function updateFirmware(id: string, data: Partial<FirmwareRecord>): Promise<ApiResponse<FirmwareRecord>> {
  return request<FirmwareRecord>({ url: `/api/firmware/${id}`, method: 'PUT', data });
}

export function deleteFirmware(id: string): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: `/api/firmware/${id}`, method: 'DELETE' });
}

export function downloadFirmware(id: string): Promise<Blob> {
  return service.get(`/api/firmware/${id}/download`, { responseType: 'blob' }) as unknown as Promise<Blob>;
}

export function listUpgradeGateways(query: GatewayUpgradeQuery): Promise<ApiResponse<PageResult<GatewayUpgradeRow>>> {
  return request<PageResult<GatewayUpgradeRow>>({
    url: '/api/gateway-upgrade/gateways',
    method: 'GET',
    params: query,
  });
}

export function issueUpgrade(data: {
  gatewayCode: string;
  firmwareId: string;
  requestId?: string;
}): Promise<ApiResponse<UpgradeRecordRow>> {
  return request<UpgradeRecordRow>({ url: '/api/gateway-upgrade/issue', method: 'POST', data });
}

export function listUpgradeRecords(query: UpgradeRecordQuery): Promise<ApiResponse<PageResult<UpgradeRecordRow>>> {
  return request<PageResult<UpgradeRecordRow>>({
    url: '/api/gateway-upgrade/records',
    method: 'GET',
    params: query,
  });
}

export function listUpgradeSteps(id: string): Promise<ApiResponse<UpgradeStepRow[]>> {
  return request<UpgradeStepRow[]>({ url: `/api/gateway-upgrade/records/${id}/steps`, method: 'GET' });
}
