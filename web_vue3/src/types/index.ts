/** 后端统一响应结构（platform_java 约定：code=200 成功） */
export interface ApiResponse<T = unknown> {
  code: number;
  message: string;
  data: T;
}

/** auth-service 签发的令牌组：登录、刷新、SSO 换票共用 */
export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInMs: number;
  /** refresh 响应不带 user；登录与 SSO 换票带。 */
  user?: {
    id: string;
    username: string;
    roles: string[];
    /** 机构编码（登录响应可选返回） */
    orgCode?: string;
    /** 机构名称（登录响应可选返回） */
    orgName?: string;
  };
}

export interface UserInfo {
  name: string;
  roles: string[];
  username?: string;
  role?: string;
  /** 机构编码（顶栏"用户 | 机构"展示） */
  orgCode?: string;
  /** 机构名称（顶栏"用户 | 机构"展示） */
  orgName?: string;
  /** 所属机构经度（地图默认定位用；机构未设置位置时为空） */
  orgLongitude?: string;
  /** 所属机构纬度（地图默认定位用；机构未设置位置时为空） */
  orgLatitude?: string;
}

export interface LoginPayload {
  username: string;
  password: string;
}

/** ============ 系统管理（admin-service）类型 ============ */

/** 菜单树节点：DIR 目录 / MENU 菜单 / BUTTON 按钮（perm 权限点） */
export interface MenuNode {
  id: string;
  parentId: string | null;
  name: string;
  type: 'DIR' | 'MENU' | 'BUTTON';
  path?: string;
  component?: string;
  perm?: string;
  icon?: string;
  sort?: string;
  status?: string;
  children?: MenuNode[];
}

/** 机构节点（6-2-2 编码层级树） */
export interface OrgNode {
  id: string;
  code: string;
  name: string;
  parentCode: string | null;
  leader?: string;
  phone?: string;
  /** 机构所在位置经度（地图选点写入） */
  longitude?: string;
  /** 机构所在位置纬度（地图选点写入） */
  latitude?: string;
  sort?: string;
  status?: string;
  level?: number;
  children?: OrgNode[];
}

/** 机构原始记录 */
export interface OrgRecord {
  id: string;
  code: string;
  name: string;
  parentCode: string | null;
  leader?: string;
  phone?: string;
  /** 机构所在位置经度（地图选点写入） */
  longitude?: string;
  /** 机构所在位置纬度（地图选点写入） */
  latitude?: string;
  sort?: string;
  status?: string;
}

/** 角色视图 */
export interface RoleView {
  id: string;
  code: string;
  name: string;
  menuIds?: string[];
  builtIn?: boolean;
  status?: string;
  /** 归属机构编码；平台级角色（如 SUPER_ADMIN）为空 */
  orgCode?: string | null;
  /** 归属机构名称；平台级角色为空 */
  orgName?: string | null;
}

/** auth 用户摘要 */
export interface AdminUser {
  id: string;
  username: string;
  roles: string[];
  status?: string;
  tokenVersion?: number;
  orgId?: string;
  orgCode?: string;
  /** 创建人账号/subject；由后端内部接口写入 */
  createBy?: string;
  /** 创建来源：SUPER_ADMIN / ORG_ADMIN / WECHAT / SYSTEM / UNKNOWN */
  createSource?: string;
}

/** 产品主数据（sys_product） */
export interface ProductRecord {
  id: string;
  code: string;
  name: string;
  description?: string;
  sort?: string;
  status?: string;
  builtIn?: boolean;
}

/** /api/admin/me 响应 */
export interface MeResponse {
  user: {
    id: string;
    username: string;
    roles: string[];
    orgCode?: string;
    orgName?: string;
    /** 所属机构经度（地图默认定位用） */
    orgLongitude?: string;
    /** 所属机构纬度（地图默认定位用） */
    orgLatitude?: string;
    superAdmin: boolean;
  };
  menus: MenuNode[];
  perms: string[];
  products: ProductRecord[];
  /** 品牌等个性化参数；旧后端可能不返回，调用方需回退到 /parameters/effective。 */
  parameters?: Record<string, string>;
}

/** 设备 / 网关（对应 iot_gateway） */
export interface Device {
  id?: string;
  deviceId: string;
  name?: string;
  identifierType?: string;
  /** 安装区域ID（iot_area.id） */
  areaId?: string;
  /** 网关认证预共享密钥（查询返回为掩码 ******，仅录入/更新时传明文） */
  authSecret?: string;
  status?: string;
  orgCode?: string;
  ownerUserId?: string;
  address?: string;
  longitude?: string;
  latitude?: string;
  /** 网关类型：1-4G，2-工控网关，3-5G，4-其它 */
  gatewayType?: number;
  firmwareVersion?: string;
  pic?: string;
  lastSeen?: string;
  createdAt?: string;
  updatedAt?: string;
}

/** 网关连接/重连记录（ProxyTcp 落库） */
export interface GatewayReconnectRecord {
  gatewayId: string;
  ip: string;
  port: number;
  connectTime: string;
  /** FIRST: 首次联网; RECONNECT: 重连 */
  type: string;
}

/** 网关 token 申请记录（ProxyTcp 落库） */
export interface GatewayTokenRequestRecord {
  gatewayId: string;
  ip: string;
  port: number;
  requestTime: string;
  /** SUCCESS / UNKNOWN_GATEWAY / INVALID_SECRET / ERROR */
  result: string;
  /** 认证成功时的 token（hex），失败为 null */
  tokenHex: string | null;
}

/** ProxyTcp 记录分页响应（裸 JSON，无 ApiResponse 包装） */
export interface GatewayRecordPage<T> {
  total: number;
  page: number;
  size: number;
  records: T[];
}

/** 上行数据记录 */
export interface DataRecord {
  id?: string;
  deviceId: string;
  serviceType: number;
  serviceVersion: number;
  serviceData?: string;
  eventId?: number;
  createdAt?: string;
}

/** 告警 */
export interface Alarm {
  id?: string;
  deviceId: string;
  rule?: string;
  level?: string;
  message?: string;
  status?: string;
  createdAt?: string;
  resolvedAt?: string;
}

/** 下行指令载荷（对齐后台 DownlinkMessage） */
export interface DownlinkPayload {
  gatewayId?: string;
  nodeId?: string;
  serviceType: number;
  serviceVersion: number;
  serviceData?: string;
  serviceDataEncoding?: number;
  serviceDataProtocolVersion?: number;
  serviceEncryption?: number;
  eventId?: number;
}
