import { adminHttp, unwrap } from './client';

export interface ParameterRecord {
  id: string;
  module: string;
  moduleName?: string | null;
  code: string;
  name: string;
  type: number;
  defaultValue: string;
  isSystem: number;
}

export interface OrgParameterRecord {
  id: string;
  orgId: string;
  orgCode?: string | null;
  orgName?: string | null;
  module: string;
  moduleName?: string | null;
  code: string;
  name: string;
  type: number;
  value: string;
  isSystem: number;
  locked?: boolean;
}

export interface ParameterPage<T> {
  records: T[];
  total: number;
}

export function fetchParameters(params: {
  name?: string;
  module?: string;
  page?: number;
  size?: number;
}): Promise<ParameterPage<ParameterRecord>> {
  return unwrap<ParameterPage<ParameterRecord>>(adminHttp.get('/api/admin/parameters', { params }));
}

export function createParameter(payload: {
  module: string;
  code: string;
  name: string;
  type: number;
  defaultValue: string;
  isSystem: number;
}): Promise<ParameterRecord> {
  return unwrap<ParameterRecord>(adminHttp.post('/api/admin/parameters', payload));
}

export function updateParameter(id: string, payload: {
  module: string;
  name: string;
  type: number;
  defaultValue: string;
  isSystem: number;
}): Promise<ParameterRecord> {
  return unwrap<ParameterRecord>(adminHttp.put(`/api/admin/parameters/${encodeURIComponent(id)}`, payload));
}

export function deleteParameter(id: string): Promise<void> {
  return unwrap<void>(adminHttp.delete(`/api/admin/parameters/${encodeURIComponent(id)}`));
}

export function fetchOrgParameters(params: {
  orgCode?: string;
  module?: string;
  name?: string;
  page?: number;
  size?: number;
}): Promise<ParameterPage<OrgParameterRecord>> {
  return unwrap<ParameterPage<OrgParameterRecord>>(
    adminHttp.get('/api/admin/parameters/orgs', { params }),
  );
}

export function updateOrgParameter(orgId: string, code: string, value: string): Promise<void> {
  return unwrap<void>(
    adminHttp.put(`/api/admin/parameters/orgs/${encodeURIComponent(orgId)}/values`, { code, value }),
  );
}

/** 当前用户机构继承链上的有效参数值；失败静默，不影响页面加载。 */
export function fetchEffectiveParameters(codes: string[]): Promise<Record<string, string>> {
  return unwrap<Record<string, string>>(
    adminHttp.get('/api/admin/parameters/effective', { params: { codes: codes.join(',') } }),
  ).catch(() => ({}));
}
