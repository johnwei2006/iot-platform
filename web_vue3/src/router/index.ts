import { createRouter, createWebHistory } from 'vue-router';
import { routes } from './routes';
import { buildRoutesFromMenus } from './dynamicRoutes';
import { tokens } from '@/utils/token';
import { useUserStore } from '@/stores/modules/user';
import { i18n } from '@/locales';
import { isDynamicRegistered, setDynamicRegistered } from './dynamicState';
import { reportAccess } from '@/api/system/access';

const t = i18n.global.t;

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior: () => ({ top: 0 }),
});

/** 注册动态菜单路由（仅一次；退出登录时 resetDynamicRoutes 重置标记）。返回本次是否新增了路由。 */
async function ensureDynamicRoutes(forceReload = false): Promise<boolean> {
  const userStore = useUserStore();
  if (forceReload) {
    userStore.resetMe();
  }
  if (isDynamicRegistered() && !forceReload) {
    return false;
  }
  await userStore.loadMe();
  if (userStore.menus.length === 0) {
    return false;
  }

  let added = false;
  for (const record of buildRoutesFromMenus(userStore.menus)) {
    if (record.name && router.hasRoute(record.name)) {
      continue;
    }
    router.addRoute('Layout', record);
    added = true;
  }
  setDynamicRegistered(true);
  return added;
}

/** 菜单名翻译：按 sys_menu.path 查 menus 语言包，未命中返回空串（调用方回退数据库名）。 */
function menuTitleOf(path: string): string {
  if (!path) return '';
  const key = `menus.${path}`;
  const translated = t(key);
  return translated !== key ? translated : '';
}

// 全局前置守卫：标题设置 + 登录鉴权 + 动态菜单路由
router.beforeEach(async (to) => {
  const title = to.meta.title as string | undefined;
  // 静态路由 title 存 i18n key（route.*）；动态路由 title 为数据库菜单名，
  // 按菜单 path（动态路由 path 与菜单 path 一致）查菜单语言包，未命中回退数据库名
  document.title =
    (title && title.startsWith('route.') ? t(title) : menuTitleOf(to.path) || title)
    || import.meta.env.VITE_APP_TITLE;
  if (to.meta.requiresAuth && !tokens.access) {
    return { name: 'Login', query: { redirect: to.fullPath } };
  }
  if (to.meta.requiresAuth && tokens.access) {
    // 登录后（含刷新直链进入）先加载菜单并注册动态路由，避免 404。
    // addRoute 不会让当前导航重新解析，必须重推一次目标地址。
    const added = await ensureDynamicRoutes();
    if (added) {
      return { path: to.path, query: to.query, hash: to.hash, replace: true };
    }
    if (to.matched.length === 0 || to.name === 'NotFound') {
      // 菜单可能在当前 SPA 会话建立后才新增；强制重拉 /me 并补注册缺失路由。
      const recovered = await ensureDynamicRoutes(true);
      if (recovered) {
        return { path: to.path, query: to.query, hash: to.hash, replace: true };
      }
      return { name: 'Home' };
    }
  }
  // 静态业务页不再按角色白名单拦截；菜单与接口权限由后端 /me 和业务 API 控制。
  return true;
});

/** 导航埋点：按落地的末级菜单上报访问记录（同路径 15 秒内去重，失败静默）。 */
let lastAccess: { path: string; at: number } = { path: '', at: 0 };
router.afterEach((to) => {
  if (!tokens.access) {
    return;
  }
  const now = Date.now();
  if (to.path === lastAccess.path && now - lastAccess.at < 15000) {
    return;
  }
  lastAccess = { path: to.path, at: now };
  const rawTitle = to.meta.title;
  const title = typeof rawTitle === 'string' && !rawTitle.startsWith('route.') ? rawTitle : undefined;
  const menuId = typeof to.meta.menuId === 'string' ? to.meta.menuId : undefined;
  void reportAccess({ menuId, path: to.path, title });
});

export default router;
