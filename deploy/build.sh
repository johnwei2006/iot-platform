#!/usr/bin/env bash
set -euo pipefail

# 在 Windows Git Bash 下运行时，MSYS 会把 /admin-api 这类环境变量值转换成
# Windows 路径（C:/Program Files/Git/admin-api），被打进前端产物导致 axios
# 报 Unsupported protocol c:。必须关闭路径转换。
export MSYS_NO_PATHCONV=1
export MSYS2_ARG_CONV_EXCL='*'

# 在装有 JDK17 / Maven / Node 的机器上运行；构建产物保留在各模块 target/，由 install.sh 安装到服务器。
REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
MAVEN="${MAVEN:-mvn}"
NPM="${NPM:-npm}"
WITH_TESTS=0
ENV_RAW="${1:-$REPO_DIR/deploy/.env}"
ENV_FILE="$(mktemp)"
trap 'rm -f "$ENV_FILE"' EXIT

# Git Bash 下 JAVA_HOME 可能是 Windows 形式（C:\\Program Files\\Java\\jdk-17），
# bash 判断可执行文件与 PATH 需要 Unix 形式，但 mvn.cmd 仍需保留 Windows 形式。
JAVA_HOME_POSIX="$(cygpath -u "$JAVA_HOME" 2>/dev/null || printf '%s' "$JAVA_HOME")"
if [[ ! -x "$JAVA_HOME_POSIX/bin/java" ]]; then
  echo "JDK 17 not found at: $JAVA_HOME" >&2
  exit 1
fi
if [[ ! -f "$ENV_RAW" ]]; then
  echo "env file not found: $ENV_RAW (copy deploy/.env.example to deploy/.env first)" >&2
  exit 1
fi
# 与 install.sh 一致：<填写...> / <生成> 不能直接被 bash source，先做安全替换。
ENV_SERVER_IP="$(grep -E '^SERVER_IP=' "$ENV_RAW" | tail -1 | cut -d= -f2- | sed 's/\r$//')"
sed -e 's/\r$//' \
    -e "s|<填写服务器IP>|$ENV_SERVER_IP|g" \
    -e 's|=<生成>|=|g' \
    -e 's/<填写[^>]*>/__FILL__/g' "$ENV_RAW" >"$ENV_FILE"
export JAVA_HOME PATH="$JAVA_HOME_POSIX/bin:$PATH"
"$JAVA_HOME_POSIX/bin/java" -version 2>&1 | head -1

MVN_ARGS=(-q clean package)
if [[ "$WITH_TESTS" -eq 0 ]]; then
  MVN_ARGS+=(-DskipTests)
fi

for module in auth-service admin-service platform_java message_manager ProxyTcp GatewayMock; do
  echo "[build] $module"
  (cd "$REPO_DIR/$module" && "$MAVEN" "${MVN_ARGS[@]}")
done

echo "[build] web_vue3"
set -a
. "$ENV_FILE"
set +a
export VITE_APP_ENV=production
export VITE_APP_API_BASE_URL=""                 # 前端接口路径自带 /api 前缀，走同域
export VITE_APP_AUTH_API_BASE_URL=""            # 认证接口路径自带 /api/auth 前缀
export VITE_APP_ADMIN_API_BASE_URL=/admin-api   # nginx 重写为 /api/admin/
export VITE_APP_AI_API_BASE_URL=/ai-api         # nginx 重写后转发到 iot-ai:9010
export VITE_APP_SSO_LOGIN_URL=""
export VITE_APP_AUTH_CLIENT_SECRET="${AUTH_CLIENT_WEB_SECRET:-}"
export VITE_APP_TIMEOUT=15000
(cd "$REPO_DIR/web_vue3" && "$NPM" ci --legacy-peer-deps && "$NPM" run build)

echo "[build] done. Now run: deploy/install.sh"
