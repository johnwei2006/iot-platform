#!/usr/bin/env bash
set -euo pipefail

# 在开发机上把构建产物组装成可直接安装的部署包（与仓库同构，install.sh 无需改动）：
#   iot-platform-bundle/
#     deploy/{install.sh,systemd/,nginx/,README.md,.env.prod}
#     <module>/target/*.jar        (auth-service admin-service platform_java ProxyTcp GatewayMock)
#     web_vue3/dist/
# 用法：deploy/pack.sh [输出目录]   （默认 deploy/dist）
# 先运行 deploy/build.sh 生成 jar 与 dist，再运行本脚本。

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${1:-$REPO_DIR/deploy/dist}"
ENV_FILE="${2:-$REPO_DIR/deploy/.env}"
if [[ ! -f "$ENV_FILE" ]]; then
  ENV_FILE="$REPO_DIR/deploy/.env.prod"
fi
# 组件子集（bundle 模块目录名；web_vue3 用 "web_vue3" 表示，AI 助手用 "iot-ai"），默认全部 Java 组件
MODULES="${COMPONENTS:-auth-service admin-service platform_java ProxyTcp GatewayMock}"
STAGE="$OUT_DIR/iot-platform-bundle"

for m in $MODULES; do
  [[ "$m" == "iot-ai" ]] && continue   # Python 服务无 jar，下方单独打包
  jar="$(find "$REPO_DIR/$m/target" -maxdepth 1 -name '*.jar' ! -name 'original-*' -print -quit 2>/dev/null || true)"
  if [[ -z "$jar" ]]; then
    echo "jar not found for $m; run deploy/build.sh first" >&2
    exit 1
  fi
done
if [[ " $MODULES " == *" web_vue3 "* ]]; then
  if [[ ! -d "$REPO_DIR/web_vue3/dist" ]]; then
    echo "web_vue3/dist missing; run deploy/build.sh first" >&2
    exit 1
  fi
fi

rm -rf "$STAGE"
mkdir -p "$STAGE/deploy"

cp "$REPO_DIR/deploy/install.sh" "$REPO_DIR/deploy/README.md" "$STAGE/deploy/"
if [[ -f "$ENV_FILE" ]]; then
  cp "$ENV_FILE" "$STAGE/deploy/.env"
else
  echo "warning: env file missing; copy your env as bundle deploy/.env manually" >&2
fi
cp -r "$REPO_DIR/deploy/systemd" "$REPO_DIR/deploy/nginx" "$STAGE/deploy/"
# 新服务器使用 sql/sys-mysql.sql + sql/iot-mysql.sql 建立空库基线，必须随包上传。
cp -r "$REPO_DIR/sql" "$STAGE/sql"
# 本机可能是 CRLF 换行，统一转 LF，避免服务器上 shebang/systemd/nginx 解析失败
find "$STAGE/deploy" -type f -exec sed -i 's/\r$//' {} +

for m in $MODULES; do
  mkdir -p "$STAGE/$m/target"
  find "$REPO_DIR/$m/target" -maxdepth 1 -name '*.jar' ! -name 'original-*' -exec cp {} "$STAGE/$m/target/" \;
done
if [[ " $MODULES " == *" iot-ai "* ]]; then
  # Python 服务没有构建产物：只带源码与锁文件，虚拟环境在服务器上由 uv 创建
  mkdir -p "$STAGE/iot-ai"
  (cd "$REPO_DIR/iot-ai" && tar --exclude='./.venv' --exclude='__pycache__' --exclude='./.env' \
      --exclude='.pytest_cache' -cf - .) | (cd "$STAGE/iot-ai" && tar -xf -)
  cp -r "$REPO_DIR/deploy/milvus" "$STAGE/deploy/"
fi
if [[ " $MODULES " == *" web_vue3 "* ]]; then
  mkdir -p "$STAGE/web_vue3"
  cp -a "$REPO_DIR/web_vue3/dist" "$STAGE/web_vue3/dist"
fi

TARBALL="$OUT_DIR/iot-platform-bundle-$(date +%Y%m%d-%H%M%S).tar.gz"
tar -czf "$TARBALL" -C "$OUT_DIR" iot-platform-bundle
rm -rf "$STAGE"

echo "[pack] done: $TARBALL"
echo "[pack] next: scp it to the server, then:"
echo "       tar -xzf iot-platform-bundle-*.tar.gz"
echo "       sudo iot-platform-bundle/deploy/install.sh iot-platform-bundle/deploy/.env"
