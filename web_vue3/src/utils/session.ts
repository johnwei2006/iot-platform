import { ElMessage } from 'element-plus';
import { tokens } from './token';
import { i18n } from '@/locales';

const t = i18n.global.t;

/** 同一页面只跳一次登录页，避免多个并发 401 反复触发跳转与提示。 */
let redirecting = false;

/**
 * 会话失效统一处理：清除本地令牌并跳回登录页。
 *
 * 触发场景：access token 过期、被服务端撤销（改密/强制退出/迁移后作废）、
 * 或请求未携带令牌。此时停留在原页面只会得到持续失败的请求，
 * 应直接回到登录页让用户重新登录。
 */
export function expireSession(): void {
  tokens.clear();
  if (redirecting) {
    return;
  }
  redirecting = true;
  ElMessage.error(t('common.sessionExpired'));
  const loginPath = `${import.meta.env.BASE_URL}login`;
  if (window.location.pathname !== loginPath) {
    const redirect = `${window.location.pathname}${window.location.search}${window.location.hash}`;
    window.location.assign(`${loginPath}?redirect=${encodeURIComponent(redirect)}`);
  }
}
