import request from '../request';
import type { ApiResponse } from '@/types';

export interface PageResult<T> {
  records: T[];
  total: number;
  page: number;
  size: number;
  pages: number;
}

export interface MessageMonitorRow {
  messageId: string;
  orgCode?: string;
  productCode?: string;
  bizType?: string;
  bizId?: string;
  title?: string;
  status?: string;
  creator?: string;
  templateCode?: string;
  sendTime?: string;
  createdAt?: string;
  receiverCount: number;
  sentCount: number;
  failedCount: number;
}

export interface MessageReceiver {
  id: string;
  messageId: string;
  userId?: string;
  openid?: string;
  phone?: string;
  dingTalkUserId?: string;
}

export interface MessageDelivery {
  id: string;
  messageId: string;
  receiverId?: string;
  channel?: string;
  status?: string;
  templateId?: string;
  attempts?: number;
  providerMsgId?: string;
  sentAt?: string;
  readAt?: string;
  failReason?: string;
  createdAt?: string;
}

export interface MessageEvent {
  id: string;
  messageId: string;
  deliveryId?: string;
  fromStatus?: string;
  toStatus?: string;
  operator?: string;
  createdAt?: string;
}

export interface MessageDetail {
  message: {
    id: string;
    orgCode?: string;
    productCode?: string;
    bizType?: string;
    bizId?: string;
    title?: string;
    content?: string;
    templateCode?: string;
    templateParams?: string;
    status?: string;
    creator?: string;
    idempotencyKey?: string;
    sendTime?: string;
    createdAt?: string;
  };
  receivers: MessageReceiver[];
  deliveries: MessageDelivery[];
  events: MessageEvent[];
}

export interface StatItem {
  name: string;
  count: number;
}

export interface MessageStats {
  start?: string;
  end?: string;
  totalMessages: number;
  totalReceivers: number;
  totalDeliveries: number;
  sentCount: number;
  failedCount: number;
  successRate: number;
  byOrg: StatItem[];
  byType: StatItem[];
  byStatus: StatItem[];
  byUser: StatItem[];
  byChannel: StatItem[];
}

export function listMessageMonitor(params: Record<string, unknown>): Promise<ApiResponse<PageResult<MessageMonitorRow>>> {
  return request<PageResult<MessageMonitorRow>>({
    url: '/api/v1/messages/admin/monitor/messages',
    data: params,
    method: 'GET',
  });
}

export function getMessageDetail(messageId: string): Promise<ApiResponse<MessageDetail>> {
  return request<MessageDetail>({
    url: `/api/v1/messages/admin/monitor/${messageId}`,
    method: 'GET',
  });
}

export function getMessageStats(params: Record<string, unknown>): Promise<ApiResponse<MessageStats>> {
  return request<MessageStats>({
    url: '/api/v1/messages/admin/stats/overview',
    data: params,
    method: 'GET',
  });
}
