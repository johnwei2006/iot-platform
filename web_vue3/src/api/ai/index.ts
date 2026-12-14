import type { ApiResponse } from '@/types';
import { expireSession } from '@/utils/session';
import { aiHttp, unwrapAi, withOrg, readAccessToken, AI_BASE_URL } from './client';

// ---------- 类型 ----------

export type KmStatus = 'PENDING' | 'READY' | 'FAILED';

export interface KmDocument {
  id: string;
  orgCode: string;
  title: string;
  fileName: string | null;
  fileSize: number | null;
  mimeType: string | null;
  status: KmStatus;
  chunkCount: number;
  errorMsg: string | null;
  createBy: string | null;
  createTime: string | null;
  updateTime: string | null;
}

export interface KmHit {
  chunk_id: string;
  doc_id: string;
  doc_title: string;
  content: string;
  score: number;
}

export interface ChatSession {
  id: string;
  title: string;
  createTime: string | null;
  updateTime: string | null;
}

export interface ChatMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  createTime: string | null;
}

export type ChatEvent =
  | { type: 'session'; session_id: string | null; title: string | null }
  | { type: 'status'; stage: string; message?: string }
  | { type: 'km_sources'; sources: { doc_id: string; title: string; score: number }[] }
  | { type: 'delta'; text: string }
  | { type: 'tool_call'; id: string; name: string; arguments: Record<string, unknown> }
  | { type: 'tool_result'; id: string; name: string; ok: boolean }
  | { type: 'control_request'; pending_id: string; tool: string; arguments: Record<string, unknown> }
  | { type: 'done' }
  | { type: 'error'; message: string };

export interface StreamPayload {
  content: string;
  session_id?: string | null;
  confirm?: { pending_id: string; allow: boolean };
}

// ---------- 知识库 ----------

export function listDocuments(orgCode: string): Promise<KmDocument[]> {
  return unwrapAi<KmDocument[]>(aiHttp.get(withOrg('/km/documents', orgCode)));
}

export function uploadDocument(
  orgCode: string,
  file: File,
  title: string,
  onProgress?: (percent: number) => void,
): Promise<KmDocument> {
  const form = new FormData();
  form.append('file', file);
  if (title.trim()) form.append('title', title.trim());
  return unwrapAi<KmDocument>(
    aiHttp.post(withOrg('/km/documents', orgCode), form, {
      onUploadProgress: (e) => {
        if (onProgress && e.total) onProgress(Math.round((e.loaded / e.total) * 100));
      },
    }),
  );
}

export function deleteDocument(orgCode: string, id: string): Promise<void> {
  return unwrapAi<void>(aiHttp.delete(withOrg(`/km/documents/${id}`, orgCode)));
}

export function rebuildDocument(orgCode: string, id: string): Promise<KmDocument> {
  return unwrapAi<KmDocument>(aiHttp.post(withOrg(`/km/documents/${id}/rebuild`, orgCode)));
}

export function searchDocuments(orgCode: string, query: string, topK = 5): Promise<KmHit[]> {
  return unwrapAi<KmHit[]>(aiHttp.post(withOrg('/km/search', orgCode), { query, top_k: topK }));
}

// ---------- 会话 ----------

export function listSessions(orgCode: string): Promise<ChatSession[]> {
  return unwrapAi<ChatSession[]>(aiHttp.get(withOrg('/chat/sessions', orgCode)));
}

export function createSession(orgCode: string, title?: string): Promise<{ id: string }> {
  return unwrapAi<{ id: string }>(aiHttp.post(withOrg('/chat/sessions', orgCode), { title: title || null }));
}

export function listMessages(orgCode: string, sessionId: string): Promise<{ session: { id: string; title: string }; messages: ChatMessage[] }> {
  return unwrapAi(aiHttp.get(withOrg(`/chat/sessions/${sessionId}/messages`, orgCode)));
}

export function deleteSession(orgCode: string, sessionId: string): Promise<void> {
  return unwrapAi<void>(aiHttp.delete(withOrg(`/chat/sessions/${sessionId}`, orgCode)));
}

// ---------- 流式问答 ----------

/**
 * 流式问答：原生 fetch + ReadableStream 读取 SSE。
 * 不复用共享请求实例：它带 15 秒超时，且 axios 在浏览器端不支持流式读取。
 */
export async function streamChat(
  orgCode: string,
  payload: StreamPayload,
  onEvent: (event: ChatEvent) => void,
  signal?: AbortSignal,
): Promise<void> {
  const token = readAccessToken();
  const response = await fetch(withOrg(`${AI_BASE_URL}/chat/stream`, orgCode), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    body: JSON.stringify(payload),
    signal,
  });

  if (response.status === 401) {
    expireSession();
    throw new Error('unauthorized');
  }
  if (!response.ok || !response.body) {
    let message = `HTTP ${response.status}`;
    try {
      const body = (await response.json()) as ApiResponse<null>;
      message = body.message || message;
    } catch {
      // 非 JSON 响应，保留 HTTP 状态
    }
    throw new Error(message);
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    // SSE 以空行分隔事件，这里每条事件只有一行 data:
    let index = buffer.indexOf('\n');
    while (index >= 0) {
      const line = buffer.slice(0, index).replace(/\r$/, '');
      buffer = buffer.slice(index + 1);
      if (line.startsWith('data:')) {
        const data = line.slice(5).trim();
        if (data) onEvent(JSON.parse(data) as ChatEvent);
      }
      index = buffer.indexOf('\n');
    }
  }
}
