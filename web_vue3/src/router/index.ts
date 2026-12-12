import { createRouter, createWebHistory } from 'vue-router';
import { ElMessage } from 'element-plus';
import { routes } from './routes';
import { buildRoutesFromMenus } from './dynamicRoutes';
import { tokens } from '@/utils/token';
import { useUserStore } from '@/stores/modules/user';
import { i18n } from '@/locales';
import { isDynamicRegistered, setDynamicRegistered } from './dynamicState';
import { reportAccess } from '@/api/system/access';

const t = i18n.global.t;

/**
 * 机构管理员角色编码为 ORG_ADMIN_<机构编码>（见 RoleService.syncOrgAdminRole），
 * 前端按前缀识别，与后端 AdminRoleInterceptor 的 ORG_ADMIN 语义保持一致。
 */
const ORG_ADMIN_ROLE_PREFIX = 'org_admin';

function isOrgAdminRole(userRoles: string[]): boolean {
  return userRoles.some((r) => r === ORG_ADMIN_ROLE_PREFIX || r.startsWith(`${ORG_ADMIN_ROLE_PREFIX}_`));
}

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

// 全局前置守卫：标题设置 + 登录鉴权 + 动态菜单路由 + 角色鉴权
router.beforeEach(async (to) => {
  const title = to.meta.title as string | undefined;
  // 静态路由 title 存 i18n key（route.*）；动态路由 title 为数据库菜单名，原样展示
  document.title = (title && title.startsWith('route.') ? t(title) : title) || import.meta.env.VITE_APP_TITLE;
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
  // RBAC：meta.roles 声明允许访问的角色（与后端角色名大小写不敏感比对）
  // SUPER_ADMIN 为内置超管，恒通过（与 admin-service AdminRoleInterceptor 语义一致）
  const required = to.meta.roles as string[] | undefined;
  if (required && required.length > 0) {
    const userStore = useUserStore();
    const userRoles = (userStore.roles || []).map((r) => String(r).toLowerCase());
    // ORG_ADMIN 为机构管理员（角色码 ORG_ADMIN_<机构编码>），业务页面访问权由服务端菜单/产品上限控制
    if (!userStore.superAdmin && !userRoles.includes('super_admin') && !isOrgAdminRole(userRoles)) {
      const allowed = required.some((r) => userRoles.includes(String(r).toLowerCase()));
      if (!allowed) {
        ElMessage.error(t('common.noAccessPage'));
        // 回退目标页若也受限会形成重定向死循环（登录后卡在登录页），此时停在当前页
        if (to.name === 'Home') {
          return false;
        }
        return { name: 'Home' };
      }
    }
  }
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
