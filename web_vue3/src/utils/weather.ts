import {
  amapKeyReady,
  loadAmap,
  mapCenterForOrg,
  reverseGeocode,
} from './map';

/**
 * 首页天气：复用高德 JS API 的 Weather 插件（与地图共用同一 Key）。
 * 地点取当前机构坐标反查的行政区 adcode；机构未设置位置时回退默认中心（北京）。
 * 高德插件无逐小时数据：实况 + 未来 3~4 天预报（白天/夜间）。
 */

/** 机构位置不可用时的默认行政区：北京市（adcode 110000）。 */
const DEFAULT_ADCODE = '110000';

export interface WeatherLive {
  weather: string;
  temperature: string;
  humidity: string;
  windDirection: string;
  windPower: string;
  reportTime: string;
}

export interface WeatherForecastItem {
  date: string;
  week: string;
  dayWeather: string;
  dayTemp: string;
  nightWeather: string;
  nightTemp: string;
}

export interface WeatherInfo {
  city: string;
  adcode: string;
  live: WeatherLive;
  forecasts: WeatherForecastItem[];
}

/** Key 未配置时返回 null（展示占位态）；加载或查询失败时抛错（展示重试）。 */
export async function fetchWeather(): Promise<WeatherInfo | null> {
  if (!amapKeyReady()) {
    return null;
  }
  const amap = await loadAmap();
  const { center, hasOrgLocation } = mapCenterForOrg();
  const geocoded = await reverseGeocode(center[0], center[1]).catch(() => null);
  const adcode = geocoded?.adcode || DEFAULT_ADCODE;
  const city = geocoded?.city || (hasOrgLocation ? '' : '北京');

  const weather = new amap.Weather();
  const live = await new Promise<WeatherLive>((resolve, reject) => {
    weather.getLive(adcode, (err, data) => {
      if (err || !data?.temperature) {
        reject(err instanceof Error ? err : new Error('weather live failed'));
        return;
      }
      resolve({
        weather: data.weather || '--',
        temperature: data.temperature || '--',
        humidity: data.humidity || '--',
        windDirection: data.windDirection || '--',
        windPower: data.windPower || '--',
        reportTime: data.reportTime || '',
      });
    });
  });
  const forecast = await new Promise<WeatherForecastItem[]>((resolve, reject) => {
    weather.getForecast(adcode, (err, data) => {
      if (err) {
        reject(err instanceof Error ? err : new Error('weather forecast failed'));
        return;
      }
      resolve(
        (data?.forecasts ?? []).map((item) => ({
          date: item.date || '',
          week: item.week || '',
          dayWeather: item.dayWeather || '--',
          dayTemp: item.dayTemp || '--',
          nightWeather: item.nightWeather || '--',
          nightTemp: item.nightTemp || '--',
        })),
      );
    });
  });

  return {
    city: city || '--',
    adcode,
    live,
    forecasts: forecast,
  };
}
