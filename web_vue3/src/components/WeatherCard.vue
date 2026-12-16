<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { Refresh } from '@element-plus/icons-vue';
import * as echarts from 'echarts';
import { fetchWeather, type WeatherInfo } from '@/utils/weather';

/**
 * 首页天气卡：高德 Weather 插件实况 + 未来 3 天预报 + 温度趋势曲线。
 * 数据源与地图共用 Key；机构坐标反查城市，无坐标回退默认城市。
 */
const { t } = useI18n();

const state = ref<'loading' | 'unavailable' | 'failed' | 'ready'>('loading');
const weather = ref<WeatherInfo | null>(null);

const trendRef = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;

/** 高德天气现象 → 展示图标（其余回落 ☁️）。 */
function weatherIcon(text?: string): string {
  if (!text) return '☁️';
  if (text.includes('雷')) return '⚡';
  if (text.includes('雨')) return '🌧️';
  if (text.includes('雪')) return '❄️';
  if (text.includes('雾') || text.includes('霾')) return '🌫️';
  if (text.includes('晴')) return '☀️';
  if (text.includes('多云')) return '⛅';
  if (text.includes('阴')) return '☁️';
  return '☁️';
}

const forecasts = computed(() => weather.value?.forecasts ?? []);

/** 周几显示：高德返回数字周（1-7，周日为 1）；空则取日期后缀。 */
function weekdayLabel(item: { date: string; week: string }): string {
  const weekMap: Record<string, string> = {
    '1': '日', '2': '一', '3': '二', '4': '三', '5': '四', '6': '五', '7': '六',
  };
  const zh = weekMap[item.week];
  const md = item.date?.slice(5) ?? '';
  return zh ? `周${zh} ${md}` : md;
}

async function load() {
  state.value = 'loading';
  try {
    const info = await fetchWeather();
    if (!info) {
      state.value = 'unavailable';
      return;
    }
    weather.value = info;
    state.value = 'ready';
    renderTrend();
  } catch {
    state.value = 'failed';
  }
}

/** 温度趋势：每天白天/夜间两条折线。 */
function renderTrend() {
  if (!trendRef.value || !weather.value) return;
  if (!chart) {
    chart = echarts.init(trendRef.value);
  }
  const items = weather.value.forecasts;
  const option = {
    grid: { left: 34, right: 12, top: 28, bottom: 22 },
    legend: { top: 0, right: 4, itemWidth: 14, textStyle: { fontSize: 11 } },
    tooltip: { trigger: 'axis' as const },
    xAxis: {
      type: 'category' as const,
      data: items.map((item) => weekdayLabel(item)),
      axisLabel: { fontSize: 11 },
    },
    yAxis: { type: 'value' as const, axisLabel: { fontSize: 11, formatter: '{value}°' } },
    series: [
      {
        name: t('home.dayTemp'),
        type: 'line' as const,
        smooth: true,
        data: items.map((item) => Number(item.dayTemp)),
        itemStyle: { color: '#409eff' },
      },
      {
        name: t('home.nightTemp'),
        type: 'line' as const,
        smooth: true,
        data: items.map((item) => Number(item.nightTemp)),
        itemStyle: { color: '#909399' },
        lineStyle: { type: 'dashed' },
      },
    ],
  };
  chart.setOption(option);
}

function onResize() {
  chart?.resize();
}

onMounted(() => {
  window.addEventListener('resize', onResize);
  void load();
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize);
  chart?.dispose();
  chart = null;
});
</script>

<template>
  <el-card shadow="never" class="weather-card" v-loading="state === 'loading'">
    <template #header>
      <div class="card-head">
        <span>{{ $t('home.weatherTitle') }}</span>
        <el-button v-if="state === 'ready'" :icon="Refresh" link size="small" @click="load">
          {{ $t('common.refresh') }}
        </el-button>
      </div>
    </template>

    <el-empty
      v-if="state === 'unavailable'"
      :description="$t('home.weatherUnavailable')"
      :image-size="64"
    />
    <div v-else-if="state === 'failed'" class="weather-failed">
      <span>{{ $t('home.weatherFailed') }}</span>
      <el-button size="small" @click="load">{{ $t('home.weatherRetry') }}</el-button>
    </div>

    <template v-else-if="state === 'ready' && weather">
      <div class="weather-body">
        <div class="live-block">
          <div class="live-city">{{ weather.city }}</div>
          <div class="live-main">
            <span class="live-icon">{{ weatherIcon(weather.live.weather) }}</span>
            <span class="live-temp">{{ weather.live.temperature }}°</span>
          </div>
          <div class="live-desc">{{ weather.live.weather }}</div>
          <div class="live-meta">
            <span>{{ $t('home.humidity') }} {{ weather.live.humidity }}%</span>
            <span>{{ weather.live.windDirection }} {{ weather.live.windPower }}</span>
          </div>
          <div v-if="weather.live.reportTime" class="live-report">{{ $t('home.reportTime') }} {{ weather.live.reportTime }}</div>
        </div>

        <div class="forecast-block">
          <div v-for="item in forecasts" :key="item.date" class="forecast-row">
            <span class="forecast-day">{{ weekdayLabel(item) }}</span>
            <span class="forecast-weather">
              {{ weatherIcon(item.dayWeather) }} {{ item.dayWeather }} / {{ item.nightWeather }}
            </span>
            <span class="forecast-temp">{{ item.nightTemp }}° ~ {{ item.dayTemp }}°</span>
          </div>
        </div>
      </div>
      <div class="trend-block">
        <div class="trend-title">{{ $t('home.tempTrend') }}</div>
        <div ref="trendRef" class="trend-chart" />
      </div>
    </template>
  </el-card>
</template>

<style scoped>
.weather-card { border-radius: 4px; }
.card-head { display: flex; align-items: center; justify-content: space-between; }
.card-head span { font-weight: 600; color: #303133; }
.weather-failed {
  display: flex; align-items: center; gap: 12px; justify-content: center;
  color: var(--kb-text-muted, #909399); padding: 24px 0;
}
.weather-body { display: flex; gap: 24px; flex-wrap: wrap; }
.live-block { min-width: 180px; display: flex; flex-direction: column; gap: 4px; }
.live-city { font-size: 14px; font-weight: 600; color: #303133; }
.live-main { display: flex; align-items: center; gap: 8px; }
.live-icon { font-size: 34px; }
.live-temp { font-size: 34px; font-weight: 700; color: #303133; }
.live-desc { color: #606266; font-size: 13px; }
.live-meta { display: flex; gap: 12px; color: var(--kb-text-muted, #909399); font-size: 12px; }
.live-report { color: var(--kb-text-muted, #909399); font-size: 11px; }
.forecast-block { flex: 1; min-width: 260px; display: flex; flex-direction: column; justify-content: center; gap: 6px; }
.forecast-row {
  display: grid; grid-template-columns: 92px 1fr 100px; align-items: center; gap: 8px;
  font-size: 13px; color: #303133;
  border-bottom: 1px dashed #ebeef5; padding-bottom: 6px;
}
.forecast-row:last-child { border-bottom: none; padding-bottom: 0; }
.forecast-day { color: var(--kb-text-muted, #909399); font-size: 12px; }
.forecast-temp { text-align: right; font-family: monospace; }
.trend-block { margin-top: 12px; }
.trend-title { font-size: 12px; color: var(--kb-text-muted, #909399); margin-bottom: 4px; }
.trend-chart { height: 180px; width: 100%; }
</style>
