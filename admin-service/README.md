# admin-service

独立系统管理服务（端口 8084）：多级机构、菜单/按钮、角色与用户管理。

> 构建要求：JDK 17+、Maven 3.6.3+。技术栈：Java 17 / Spring Boot 3.3.5 / MyBatis-Plus 3.5.7 + MySQL 8 / jjwt 0.12.6 / JUnit 5（2026-11 由 Java 8 / Boot 2.1.6 迁移，JPA 已切换为 MyBatis-Plus）。
> 机构/角色/菜单按钮持久化在 MySQL `iot-platform` 库的 `sys_org`/`sys_role`/`sys_menu`；用户仍由 auth-service 通过 HMAC 内部 API 管理，存 `sys_user`。表结构基线为 `sql/sys-mysql.sql`（含基础种子数据），项目已移除 Liquibase changelog。
> 2026-12：数据权限功能（dataScopes/ds 声明）已整体移除；角色新增 `org_code` 归属机构列，内置 `ORG_ADMIN` 角色废除（存量迁移见 `sql/migrations/2026-12-11-role-org-code.sql`）。

## 架构定位

- **auth-service（8083）**：身份凭证与令牌签发中心（BCrypt 密码、JWT RS256/JWKS、SSO、tokenVersion）。
- **admin-service（8084）**：组织与权限管理中心（机构/菜单/按钮/角色），通过 HMAC 内部 API 代理用户管理。
- **platform_java（8081）**：业务服务，按 JWT 中的 `org` 声明做机构归属，数据全量可见（无数据权限过滤）。

## 机构编码（6-2-2）

一级 6 位数字，逐级 +2 位（8/10 位），最深 3 级；子编码以父编码为前缀，天然表达层级：

```
000001（总部）
├── 00000102（研发部）
│   └── 0000010203（平台组）
└── 00000103（运营部）
```

层级查询用编码前缀匹配（`orgCode startsWith user.org`），免递归查树。

## 角色模型

- `sys_role.org_code` 标识角色归属机构；NULL = 平台级角色（仅内置 `SUPER_ADMIN`）。
- 每个一级机构一个专属管理员角色：code = `ORG_ADMIN_<机构编码>`、org_code = 机构编码（双写），由机构创建/产品分配流程幂等 upsert，menuIds = 机构全部产品的菜单并集。
- `AdminRoleInterceptor` 判定 `ORG_ADMIN` 要求：用户持有的角色必须归属本人机构（org_code 一致）且为 `ORG_ADMIN_<机构>` 管理员角色；防止他机构角色或普通机构角色越权。
- 机构管理员只能查看/管理本机构（含下级）的角色、用户；创建角色强制归属本机构，且只能授予本机构范围内的角色。

## 主要端点（除 /api/admin/me 外仅 SUPER_ADMIN / ORG_ADMIN）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /api/admin/me | 当前管理员上下文：动态菜单树/权限点 |
| GET/POST/PUT/DELETE | /api/admin/orgs[...] | 机构 CRUD + /tree 层级树；POST /create-with-admin 一步建机构（见下）；删除前校验无子机构且无用户关联，并清理该机构专属管理员角色 |
| GET/POST/PUT/DELETE | /api/admin/menus[...] | 菜单/按钮树 CRUD |
| GET/POST/PUT/DELETE | /api/admin/roles[...] | 角色 CRUD（机构管理员仅见本机构角色） |
| GET/POST | /api/admin/users[...] | 用户列表/创建（代理 auth-service 内部 API） |
| PUT | /api/admin/users/{id} | 改名/启停（禁用强制下线） |
| POST | /api/admin/users/{id}/password | 重置密码（tokenVersion 递增，全端下线） |
| POST | /api/admin/users/{id}/assign | 分配机构/角色并同步 auth-service |

### 一键创建机构（POST /api/admin/orgs/create-with-admin）

前端向导三步：机构信息 → 分配产品（必选，≥1）→ 管理员账号（初始密码默认 `12345687`）。后端按顺序原子执行：

1. 校验（编码/名称/管理员账号/密码≥8 位/`productIds` 非空），任一失败则整体不落库；
2. `orgService.create` 建机构；
3. `productService.assignOrgProducts` 建机构-产品关联；
4. `roleService.syncOrgAdminRole` 幂等 upsert 机构专属管理员角色：code = `ORG_ADMIN_<机构编码>`、org_code = 机构编码，builtIn=false，menuIds = 该机构全部产品的菜单权限并集；
5. `authClient.createUser` 创建管理员账号并授予该角色，`syncIdentity` 同步机构归属到 auth-service。

后续调整机构产品分配（PUT /orgs/{id}/products）会自动同步该角色的 menuIds；行级 org-products 端点不同步角色，`/me` 菜单按「角色 menuIds ∩ 机构产品权限并集」取交集防越权。删除机构时同步清理该机构的 `ORG_ADMIN_<code>` 角色。

## 鉴权整合

- **本地验签**：从 auth-service `/.well-known/jwks.json` 拉取 RS256 公钥（kid 平滑轮换）+ Redis 撤销检查（`auth:` 前缀共享）；公钥未就绪回退远程 `/api/auth/verify`。
- **内部 HMAC**：与 auth-service `/internal/users/**` 通信，签名
  `X-Signature = HMAC-SHA256(secret, serviceId \n timestamp \n method \n path \n sha256hex(body))`；
  密钥 `AUTH_SERVICE_ADMIN_SECRET` 两侧必须一致（启动 fail-fast 校验）。
- **RBAC**：管理接口标注 `@RequireRoles`，`AdminRoleInterceptor` 拦截。

## 启动初始化（幂等）

根机构（`ADMIN_ROOT_ORG_CODE`，默认 000001 总部）、SUPER_ADMIN 内置角色（全部菜单，平台级 org_code=NULL）、
系统管理菜单树（机构/用户/角色/菜单四页 + 按钮权限点）、初始管理员 `sysadmin`（经内部 API 创建，
密码 `ADMIN_BOOTSTRAP_PASSWORD`，首次登录后请立即修改）。
历史内置 `ORG_ADMIN` 角色会在启动时幂等清理；仍只持有该角色的存量账号需重新分配本机构的 `ORG_ADMIN_<机构编码>` 角色。

## 前端接入

web_vue3 通过 `/admin-api` 代理（生产同域反代）访问；登录后拉取 `/api/admin/me` 生成动态路由，
按钮用 `v-permission` 指令控制，系统管理页面位于 `src/views/system/{org,user,role,menu}`。
