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
