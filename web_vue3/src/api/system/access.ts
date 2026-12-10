import { adminHttp, unwrap } from './client';

export interface AccessRecord {
  id: string;
  orgCode?: string | null;
  userId?: string | null;
  menuId?: string | null;
  userIp?: string | null;
  address?: string | null;
  updatedTime: string;
  username?: string | null;
  orgName?: string | null;
  menuName?: string | null;
}

export interface AccessPage {
  records: AccessRecord[];
  total: number;
}

export interface AccessQuery {
  menuId?: string;
  userId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface ForceLogoutSession {
  jti: string;
  userId: string;
  username?: string | null;
  orgCode?: string | null;
  orgName?: string | null;
  clientId?: string | null;
  deviceId?: string | null;
  userIp?: string | null;
  address?: string | null;
  issuedAt: string;
  expiresAt: string;
  lastAccessTime: string;
}

export interface ForceLogoutPage {
  records: ForceLogoutSession[];
  total: number;
}

/** 导航埋点：上报失败静默，绝不影响页面访问。 */
export function reportAccess(payload: {
  menuId?: string;
  path?: string;
  title?: string;
}): Promise<void> {
  return unwrap<void>(adminHttp.post('/api/admin/access', payload)).catch(() => undefined);
}

export function fetchAccessRecords(params: AccessQuery): Promise<AccessPage> {
  return unwrap<AccessPage>(adminHttp.get('/api/admin/access', { params }));
}

/** 强制退出列表：有效 JWT 会话（一行一个 jti）。 */
export function fetchForceLogoutSessions(params: {
  username?: string;
  page?: number;
  size?: number;
}): Promise<ForceLogoutPage> {
  return unwrap<ForceLogoutPage>(adminHttp.get('/api/admin/access/sessions', { params }));
}

/** 单会话强制退出：只废除指定 jti。 */
export function revokeSession(jti: string): Promise<void> {
  return unwrap<void>(adminHttp.post(`/api/admin/access/sessions/${encodeURIComponent(jti)}/revoke`));
}

/** 整账号强制退出：递增 tokenVersion，废除全部 JWT。 */
export function revokeUser(userId: string): Promise<void> {
  return unwrap<void>(adminHttp.post('/api/admin/access/revoke', { userId }));
}
