import type { RoleView } from '@/types';
import { adminHttp, unwrap } from './client';

export function fetchRoles(): Promise<RoleView[]> {
  return unwrap<RoleView[]>(adminHttp.get('/api/admin/roles'));
}

/** 新增用户时可选择的角色：本机构角色（平台级角色仅超管可见）。 */
export function fetchCreatableRoles(): Promise<RoleView[]> {
  return unwrap<RoleView[]>(adminHttp.get('/api/admin/roles/creatable'));
}

export function createRole(payload: {
  code: string;
  name: string;
  menuIds: string[];
  /** 归属机构编码：服务端以创建者所在机构为准，此处仅作校验 */
  orgCode?: string;
}): Promise<RoleView> {
  return unwrap<RoleView>(adminHttp.post('/api/admin/roles', payload));
}

export function updateRole(
  id: string,
  payload: { name?: string; menuIds?: string[]; status?: string },
): Promise<RoleView> {
  return unwrap<RoleView>(adminHttp.put(`/api/admin/roles/${id}`, payload));
}

export function deleteRole(id: string): Promise<void> {
  return unwrap<void>(adminHttp.delete(`/api/admin/roles/${id}`));
}
