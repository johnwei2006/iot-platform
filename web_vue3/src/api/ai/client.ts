import axios, { type AxiosInstance } from 'axios';
import { computed, ref, watch } from 'vue';
import type { ApiResponse } from '@/types';
import { i18n } from '@/locales';
import { expireSession } from '@/utils/session';
import { useUserStore } from '@/stores/modules/user';

/** iot-ai 客户端：经 /ai-api 代理（生产由 nginx 同域反代到 9010），JWT 由拦截器注入 */
export const AI_BASE_URL = import.meta.env.VITE_APP_AI_API_BASE_URL || '/ai-api';

// 上传并建索引（解析 + 分块 + 向量化）可能较慢，超时放宽到 5 分钟
export const aiHttp: AxiosInstance = axios.create({
  baseURL: AI_BASE_URL,
  timeout: 300000,
});

aiHttp.interceptors.request.use((config) => {
  const token = readAccessToken();
  if (token) {
    config.headers = config.headers || {};
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

aiHttp.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error?.response?.status === 401) {
      expireSession();
    }
    return Promise.reject(error);
  },
);

export function unwrapAi<T>(promise: Promise<{ data: ApiResponse<T> }>): Promise<T> {
  return promise.then((r) => {
    const body = r.data;
    if (body.code !== 200) {
      throw new Error(body.message || i18n.global.t('common.requestFailed'));
    }
    return body.data;
  });
}

/** 与 stores/modules/token 的存放位置保持一致：localStorage 的 app_token 即访问令牌 */
export function readAccessToken(): string {
  const raw = localStorage.getItem('app_token');
  if (!raw) return '';
  try {
    const parsed: unknown = JSON.parse(raw);
    return typeof parsed === 'string' ? parsed : '';
  } catch {
    return raw;
  }
}

/** 超级管理员没有绑定机构，所有接口必须带 orgCode 指定目标机构；普通用户无需传。 */
export function withOrg(path: string, orgCode: string): string {
  if (!orgCode) return path;
  return `${path}${path.includes('?') ? '&' : '?'}orgCode=${encodeURIComponent(orgCode)}`;
}

const ORG_STORAGE_KEY = 'ai.orgCode';

/**
 * AI 页面的机构作用域：普通用户固定为本人机构；超管需要先选择机构（选择结果按会话记住）。
 */
export function useAiScope() {
  const user = useUserStore();
  const orgCode = ref(user.superAdmin ? sessionStorage.getItem(ORG_STORAGE_KEY) || '' : user.userInfo?.orgCode || '');

  function setOrg(code: string) {
    orgCode.value = code;
    if (user.superAdmin) {
      sessionStorage.setItem(ORG_STORAGE_KEY, code);
    }
  }

  // 页面用 v-model 直接改 orgCode.value，所以在这里统一持久化，不能依赖 setOrg
  watch(orgCode, (code) => {
    if (!user.superAdmin) return;
    if (code) sessionStorage.setItem(ORG_STORAGE_KEY, code);
    else sessionStorage.removeItem(ORG_STORAGE_KEY);
  });

  return {
    superAdmin: computed(() => user.superAdmin),
    orgCode,
    ready: computed(() => !!orgCode.value),
    setOrg,
  };
}
