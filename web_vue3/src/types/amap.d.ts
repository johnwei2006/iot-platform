/** 高德地图 JS API 2.0 最小类型声明，仅覆盖区域管理用到的能力。 */

export interface AmapLngLat {
  getLng(): number;
  getLat(): number;
}

export interface AmapMap {
  setZoom(zoom: number): void;
  setCenter(center: [number, number] | AmapLngLat): void;
  add(overlay: unknown): void;
  remove(overlay: unknown): void;
  clearMap(): void;
  setFitView(overlays?: unknown[], immediately?: boolean, avoid?: number[]): void;
  resize(): void;
  destroy(): void;
  on(event: string, handler: (event?: unknown) => void): void;
  off(event: string, handler: (event?: unknown) => void): void;
}

export interface AmapPolygon {
  setPath(path: AmapLngLat[]): void;
  getPath(): AmapLngLat[];
  setMap(map: AmapMap | null): void;
  on(event: string, handler: (event?: unknown) => void): void;
  off(event: string, handler: (event?: unknown) => void): void;
}

export interface AmapMouseTool {
  polygon(options?: Record<string, unknown>): void;
  close(clear?: boolean): void;
  on(event: string, handler: (event?: unknown) => void): void;
  off(event: string, handler: (event?: unknown) => void): void;
}

export interface AmapPolyEditor {
  open(): void;
  close(): void;
  on(event: string, handler: (event?: unknown) => void): void;
  off(event: string, handler: (event?: unknown) => void): void;
}

export interface AmapText {
  setMap(map: AmapMap | null): void;
}

/** 点标记：机构位置选点、区域落点都用它。 */
export interface AmapMarker {
  setPosition(position: [number, number] | AmapLngLat): void;
  getPosition(): AmapLngLat;
  setMap(map: AmapMap | null): void;
  on(event: string, handler: (event?: unknown) => void): void;
  off(event: string, handler: (event?: unknown) => void): void;
}

export interface AmapMarkerCluster {
  setMap(map: AmapMap | null): void;
}

/** 自定义点标记图标，用于区分网关、节点与装备。 */
export interface AmapIcon {
  [key: string]: unknown;
}

/** 逆地理编码：坐标 → 行政区信息。 */
export interface AmapGeocoder {
  getAddress(
    location: [number, number],
    callback: (status: string, result: {
      regeocode?: {
        formattedAddress?: string;
        addressComponent?: { adcode?: string; city?: string | string[] };
      };
    }) => void,
  ): void;
}

/** 天气查询：实况与未来 3~4 天预报。 */
export interface AmapWeatherLive {
  weather?: string;
  temperature?: string;
  humidity?: string;
  windDirection?: string;
  windPower?: string;
  reportTime?: string;
}

export interface AmapWeatherForecastItem {
  date?: string;
  week?: string;
  dayWeather?: string;
  dayTemp?: string;
  nightWeather?: string;
  nightTemp?: string;
}

export interface AmapWeather {
  getLive(city: string, callback: (err: unknown, data: AmapWeatherLive) => void): void;
  getForecast(city: string, callback: (err: unknown, data: { forecasts?: AmapWeatherForecastItem[] }) => void): void;
}

export interface AmapNamespace {
  Map: new (container: HTMLElement | string, options?: Record<string, unknown>) => AmapMap;
  LngLat: new (lng: number, lat: number) => AmapLngLat;
  Text: new (options?: Record<string, unknown>) => AmapText;
  Polygon: new (options?: Record<string, unknown>) => AmapPolygon;
  Icon: new (options?: Record<string, unknown>) => AmapIcon;
  Marker: new (options?: Record<string, unknown>) => AmapMarker;
  MarkerCluster?: new (map: AmapMap, markers: AmapMarker[], options?: Record<string, unknown>) => AmapMarkerCluster;
  MouseTool: new (map: AmapMap) => AmapMouseTool;
  PolyEditor: new (map: AmapMap, polygon: AmapPolygon, options?: Record<string, unknown>) => AmapPolyEditor;
  Geocoder: new (options?: Record<string, unknown>) => AmapGeocoder;
  Weather: new () => AmapWeather;
  TileLayer: {
    Satellite: new (options?: Record<string, unknown>) => unknown;
  };
  GeometryUtil: {
    distance(start: AmapLngLat, end: AmapLngLat): number;
  };
}

declare global {
  interface Window {
    AMap?: AmapNamespace;
    _AMapSecurityConfig?: { securityJsCode: string };
  }
}
