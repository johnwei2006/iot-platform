/** 顶栏品牌区参数：平台名称、系统图标、地图缩放级别。 */
export const BRAND_PARAM_CODES: string[] = ['010006', '010007', '020001'];

export const DEFAULT_BRAND_NAME_KEY = 'layout.brand';
export const DEFAULT_BRAND_ICON_TEXT = '科';

/** 历史种子值的哨兵：仓库里没有对应文件，统一用内置 SVG 兜底。 */
export const DEFAULT_LOGO_SENTINEL = 'defaultLogo.png';

const DEFAULT_LOGO_SVG = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">
<circle cx="32" cy="32" r="32" fill="#2468b4"/>
<path d="M17 37c7-15 20-20 31-19-1 15-10 25-22 26-5 1-8-2-9-7z" fill="#fff"/>
<path d="M20 45c8-8 17-14 26-18" stroke="#fff" stroke-width="3" fill="none" stroke-linecap="round"/>
</svg>`;

export const DEFAULT_BRAND_ICON_SRC =
  `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(DEFAULT_LOGO_SVG)}`;

/** 图片型值：http(s) / data URI / 相对路径 / 带扩展名与查询串的 URL。 */
export function looksLikeImageSource(value: string): boolean {
  const raw = value.trim();
  if (!raw) return false;
  if (/^(https?:\/\/|\/|\.\/|\.\.\/|data:image\/)/i.test(raw)) return true;
  return /\.(png|jpe?g|svg|webp|gif|avif)(\?|#|$)/i.test(raw);
}

export interface BrandIcon {
  src: string;
  text: string;
  isImage: boolean;
}

/** 解析 010007 的值：默认/空/哨兵 → 内置 SVG；图片 URL → img；其余 → 文字。 */
export function resolveBrandIcon(value?: string | null): BrandIcon {
  const raw = (value || '').trim();
  if (!raw || raw === DEFAULT_LOGO_SENTINEL) {
    return { src: DEFAULT_BRAND_ICON_SRC, text: DEFAULT_BRAND_ICON_TEXT, isImage: true };
  }
  if (looksLikeImageSource(raw)) {
    return { src: raw, text: DEFAULT_BRAND_ICON_TEXT, isImage: true };
  }
  return { src: '', text: raw, isImage: false };
}
