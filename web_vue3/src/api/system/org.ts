import type { OrgNode, OrgRecord, ProductRecord } from '@/types';
import { adminHttp, unwrap } from './client';

export function fetchOrgTree(): Promise<OrgNode[]> {
  return unwrap<OrgNode[]>(adminHttp.get('/api/admin/orgs/tree'));
}

export function fetchOrgList(): Promise<OrgRecord[]> {
  return unwrap<OrgRecord[]>(adminHttp.get('/api/admin/orgs'));
}

/** 服务端推荐下一个可用机构编码：parent 为空=一级（仅超管），否则为父机构下的子编码。 */
export function fetchNextOrgCode(parent?: string): Promise<string> {
  return unwrap<{ code: string }>(
    adminHttp.get('/api/admin/orgs/next-code', { params: parent ? { parent } : {} }),
  ).then((data) => data.code);
}

export function createOrg(payload: {
  code: string;
  name: string;
  leader?: string;
  phone?: string;
  /** 机构所在位置经度（地图选点结果） */
  longitude?: string;
  /** 机构所在位置纬度（地图选点结果） */
  latitude?: string;
  sort?: string;
}): Promise<OrgRecord> {
  return unwrap<OrgRecord>(adminHttp.post('/api/admin/orgs', payload));
}

export function updateOrg(
  id: string,
  payload: {
    name?: string;
    leader?: string;
    phone?: string;
    /** 机构所在位置经度；空串表示清空 */
    longitude?: string;
    /** 机构所在位置纬度；空串表示清空 */
    latitude?: string;
    sort?: string;
    status?: string;
  },
): Promise<OrgRecord> {
  return unwrap<OrgRecord>(adminHttp.put(`/api/admin/orgs/${id}`, payload));
}

export function createOrgWithAdmin(payload: {
  code: string;
  name: string;
  leader?: string;
  phone?: string;
  /** 机构所在位置经度（地图选点结果） */
  longitude?: string;
  /** 机构所在位置纬度（地图选点结果） */
  latitude?: string;
  sort?: string;
  productIds: string[];
  adminUsername: string;
  adminPassword: string;
}): Promise<OrgRecord> {
  return unwrap<OrgRecord>(adminHttp.post('/api/admin/orgs/create-with-admin', payload));
}

export function deleteOrg(id: string): Promise<void> {
  return unwrap<void>(adminHttp.delete(`/api/admin/orgs/${id}`));
}

export function fetchOrgProducts(orgId: string): Promise<ProductRecord[]> {
  return unwrap<ProductRecord[]>(adminHttp.get(`/api/admin/orgs/${orgId}/products`));
}

export function assignOrgProducts(orgId: string, productIds: string[]): Promise<string[]> {
  return unwrap<string[]>(adminHttp.put(`/api/admin/orgs/${orgId}/products`, { productIds }));
}
