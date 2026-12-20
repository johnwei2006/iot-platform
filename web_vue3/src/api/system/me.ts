import request from '../request';
import type { ApiResponse, MeResponse } from '@/types';
import type { KbMessage } from '@/types/kb';
import { adminHttp, unwrap } from './client';

/** 当前管理员上下文：动态菜单/按钮权限 */
export function fetchMe(): Promise<MeResponse> {
  return unwrap<MeResponse>(adminHttp.get('/api/admin/me'));
}

/* ---------- 站内消息 ---------- */

export function listMessages(params?: { type?: string; unread?: boolean }): Promise<ApiResponse<KbMessage[]>> {
  return request<KbMessage[]>({ url: '/api/v1/messages/inbox', params, method: 'GET' });
}

export function unreadCount(): Promise<ApiResponse<{ count: number }>> {
  return request<{ count: number }>({ url: '/api/v1/messages/unread-count', method: 'GET' });
}

export function markRead(id: string): Promise<ApiResponse<void>> {
  return request<void>({ url: `/api/v1/messages/inbox/${id}/read`, method: 'POST' });
}
