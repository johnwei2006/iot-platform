/**
 * 构建产物自检：拦截「同一运行时被打进多份」导致的启动白屏。
 *
 * 背景：vue/pinia/element-plus 一旦出现两份实例，Pinia 的 active pinia 会在
 * 另一份实例里查不到，启动即抛 `Cannot read properties of undefined (reading '_s')`，
 * 登录页整页白屏（dev 模式正常，仅生产构建暴露）。
 *
 * 判定方式：统计各产物 chunk 中运行时内部的特征串出现次数，
 * 正常构建每项恰好 1 次；>= 2 视为重复实例，直接让构建失败。
 * 特征串随依赖升级可能消失，此时按 0 处理、不误报。
 */
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const ASSETS_DIR = join(process.cwd(), 'dist', 'assets');

/** 运行时特征串 → 说明（同一份运行时出现多次即为重复实例） */
const MARKERS = [
  { name: 'pinia', pattern: /_s\.has\(/g, expect: 1 },
  { name: 'element-plus icons', pattern: /AddLocation:\(\)=>/g, expect: 1 },
  { name: 'vue-router', pattern: /beforeResolve\(/g, expect: 1 },
];

let files;
try {
  files = readdirSync(ASSETS_DIR).filter((f) => f.endsWith('.js'));
} catch {
  console.error('[check-bundle] 未找到 dist/assets，跳过自检');
  process.exit(0);
}

const contents = files.map((f) => ({ f, s: readFileSync(join(ASSETS_DIR, f), 'utf8') }));
let failed = false;

for (const { name, pattern, expect } of MARKERS) {
  const hits = [];
  for (const { f, s } of contents) {
    const n = (s.match(pattern) || []).length;
    if (n > 0) hits.push(`${f}×${n}`);
  }
  const total = hits.reduce((acc, cur) => acc + Number(cur.split('×')[1]), 0);
  if (total >= expect + 1) {
    console.error(`[check-bundle] ${name} 出现 ${total} 份实例（重复打包）：${hits.join(', ')}`);
    failed = true;
  } else {
    console.log(`[check-bundle] ${name}: ${total} 份实例`);
  }
}

if (failed) {
  console.error('[check-bundle] 构建产物存在重复运行时实例，已阻止发布。请清理 node_modules 后重新安装依赖再构建。');
  process.exit(1);
}
console.log(`[check-bundle] 通过（${files.length} 个 chunk）`);
