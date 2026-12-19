import AMapLoader from '@amap/amap-jsapi-loader';
import { useUserStore } from '@/stores/modules/user';
import type { AmapNamespace } from '@/types/amap';

/** 机构未设置位置时的地图默认中心（北京天安门）。 */
export const DEFAULT_MAP_CENTER: [number, number] = [116.397428, 39.90923];

/** 位置取值：经纬度均为字符串，未设置时为空串。 */
export interface LocationValue {
  longitude: string;
  latitude: string;
}

/**
 * 全部页面共用的高德插件集合。
 * AMap.Marker 属于核心 API，无需插件；MouseTool / PolyEditor 供区域绘制使用；
 * Geocoder 供坐标反查城市（首页天气），Weather 为天气查询插件。
 * 统一在一处加载，保证多次调用不会重复注入脚本、也不会出现插件缺失。
 */
const AMAP_PLUGINS = ['AMap.MouseTool', 'AMap.PolyEditor', 'AMap.Geocoder', 'AMap.Weather', 'AMap.MarkerCluster'];

let amapPromise: Promise<AmapNamespace> | null = null;

/** 高德 Key 是否已配置；未配置时地图相关功能应降级，不阻塞业务表单。 */
export function amapKeyReady(): boolean {
  return !!import.meta.env.VITE_AMAP_KEY;
}

/** 动态加载高德地图 JS API（全局只加载一次）。 */
export function loadAmap(): Promise<AmapNamespace> {
  if (!amapPromise) {
    const key = import.meta.env.VITE_AMAP_KEY;
    const securityCode = import.meta.env.VITE_AMAP_SECURITY_CODE;
    // 仅当高德控制台为该 Key 配置了「安全密钥」时才注入 securityJsCode；
    // Key 未启用安全密钥却传空值，会被高德判为无效密钥而加载失败。
    if (securityCode) {
      window._AMapSecurityConfig = { securityJsCode: securityCode };
    }
    amapPromise = (AMapLoader.load({
      key,
      version: '2.0',
      plugins: AMAP_PLUGINS,
    }) as Promise<AmapNamespace>)
      .then((amap) => {
        window.AMap = amap;
        return amap;
      })
      .catch((error) => {
        // 失败后清空缓存，允许下次重新加载
        amapPromise = null;
        throw error;
      });
  }
  return amapPromise;
}

/** 坐标字符串 → 数值；空白或非数字返回 null。 */
export function parseCoordinate(value?: string | number | null): number | null {
  if (value === undefined || value === null) {
    return null;
  }
  const raw = String(value).trim();
  if (!raw) {
    return null;
  }
  const parsed = Number(raw);
  return Number.isFinite(parsed) ? parsed : null;
}

/** 经纬度 → 地图中心 [lng, lat]；任一缺失或超出取值范围返回 null。 */
export function resolveCenter(
  longitude?: string | number | null,
  latitude?: string | number | null,
): [number, number] | null {
  const lng = parseCoordinate(longitude);
  const lat = parseCoordinate(latitude);
  if (lng === null || lat === null) {
    return null;
  }
  if (lng < -180 || lng > 180 || lat < -90 || lat > 90) {
    return null;
  }
  return [lng, lat];
}

/** 当前登录账号所属机构的地图中心；机构未设置位置时返回 null。 */
export function currentOrgCenter(): [number, number] | null {
  const user = useUserStore().userInfo;
  return resolveCenter(user?.orgLongitude, user?.orgLatitude);
}

/**
 * 地图初始中心：优先当前账号所属机构的位置，机构未设置位置时回退默认中心。
 * hasOrgLocation 用于提示用户「当前机构未设置位置」。
 */
export function mapCenterForOrg(): { center: [number, number]; hasOrgLocation: boolean } {
  const orgCenter = currentOrgCenter();
  return orgCenter
    ? { center: orgCenter, hasOrgLocation: true }
    : { center: DEFAULT_MAP_CENTER, hasOrgLocation: false };
}

export interface ReverseGeocodeResult {
  adcode: string;
  city: string;
  /** 高德返回的完整地址文本；无结果时为空串。 */
  formattedAddress: string;
}

/**
 * 坐标 → 所在行政区与完整地址。
 * 供首页天气（adcode/city）与装备/机构维护的地址反算（formattedAddress）共用。
 * 失败或无结果返回 null。
 */
export function reverseGeocode(lng: number, lat: number): Promise<ReverseGeocodeResult | null> {
  return loadAmap().then(
    (amap) =>
      new Promise<ReverseGeocodeResult | null>((resolve) => {
        const geocoder = new amap.Geocoder();
        geocoder.getAddress([lng, lat], (status, result) => {
          if (status !== 'complete' || !result.regeocode?.addressComponent?.adcode) {
            resolve(null);
            return;
          }
          const component = result.regeocode.addressComponent;
          const city = Array.isArray(component.city) ? '' : (component.city || '');
          resolve({
            adcode: component.adcode!,
            city,
            formattedAddress: result.regeocode.formattedAddress || '',
          });
        });
      }),
  );
}
