#!/usr/bin/env bash
set -euo pipefail

# 把构建好的组件安装到 systemd + nginx 运行环境。用法：sudo deploy/install.sh [ env文件 ]
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENV_RAW="${1:-$SCRIPT_DIR/.env}"

if [[ $EUID -ne 0 ]]; then
  echo "please run as root: sudo $0" >&2
  exit 1
fi
if [[ ! -f "$ENV_RAW" ]]; then
  cp "$SCRIPT_DIR/.env.example" "$SCRIPT_DIR/.env"
  echo "created $SCRIPT_DIR/.env - fill SERVER_IP / passwords first, then rerun" >&2
  exit 1
fi
# Strip CR so a Windows-edited .env cannot leak '\r' into systemd environment values.
# 占位符 <填写...> / <生成> 会被 bash 当作输入重定向，source 前必须先替换。
ENV_FILE="$(mktemp)"
ENV_CHECK="$(mktemp)"
trap 'rm -f "$ENV_FILE" "$ENV_CHECK"' EXIT
ENV_SERVER_IP="$(grep -E '^SERVER_IP=' "$ENV_RAW" | tail -1 | cut -d= -f2- | sed 's/\r$//')"
sed -e 's/\r$//' -e "s|<填写服务器IP>|$ENV_SERVER_IP|g" "$ENV_RAW" >"$ENV_CHECK"
if grep -q '<填写' "$ENV_CHECK"; then
  echo "there are unfilled '<填写...>' placeholders in $ENV_RAW" >&2
  exit 1
fi
sed -e 's/\r$//' \
    -e "s|<填写服务器IP>|$ENV_SERVER_IP|g" \
    -e 's|=<生成>|=|g' \
    -e 's/<填写[^>]*>/__FILL__/g' "$ENV_RAW" >"$ENV_FILE"

set -a
. "$ENV_FILE"
set +a
ROOT="${DEPLOY_ROOT:-/opt/iot-platform}"
ROOT="${ROOT%/}"
JAVA_BIN="${JAVA_BIN:-/usr/bin/java}"
SERVER_IP="${SERVER_IP:-}"
# 组件子集（systemd 单元名）。默认五个 Java 组件；只部署部分服务时在 env 中设置：
#   COMPONENTS="auth-service admin-service platform-java"   （web/nginx 用 "web" 表示）
#   iot-ai（AI 助手）为可选组件：需要服务器能联网安装 Python 3.11，并已配置 Milvus，
#   故不放进默认清单，需要时显式加入：COMPONENTS="... web iot-ai"
COMPONENTS="${COMPONENTS:-auth-service admin-service platform-java message-manager proxytcp gatewaymock}"
has() { [[ " $COMPONENTS " == *" $1 "* ]]; }

if [[ "$SERVER_IP" != *.* ]] || [[ "$SERVER_IP" == *'填写'* ]]; then
  echo "SERVER_IP is not set in $ENV_FILE" >&2
  exit 1
fi
gen_hex() { openssl rand -hex 32; }
gen_pass() { openssl rand -hex 16; }
gen_token() { openssl rand -base64 24 | tr -dc 'A-Za-z0-9' | cut -c1-10; }
gen_jwt_key() {
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 \
    -out "$ROOT/secrets/auth-jwt-private.pem" 2>/dev/null
  # AuthProperties 要求值包含 "PRIVATE KEY"（PEM 头），TokenService.pemBody() 会剥离头尾与空白。
  # systemd EnvironmentFile 不支持多行值，故拼成单行：PEM头 + DER的base64 + PEM尾。
  # 注意：openssl 1.0.x 的 `pkey -outform DER` 输出 PKCS#1（Java 按_PKCS8 解析会报
  # algid parse error），必须用 pkcs8 -topk8 显式转成 PKCS#8 DER 再编码。
  printf -- '-----BEGIN PRIVATE KEY-----%s-----END PRIVATE KEY-----' \
    "$(openssl pkcs8 -topk8 -nocrypt -in "$ROOT/secrets/auth-jwt-private.pem" -outform DER 2>/dev/null | openssl base64 -A)"
}
resolve_secret() {
  local key="$1" generator="$2" current="${!1:-}"
  if [[ -n "$current" && "$current" != '<生成>' ]]; then
    printf '%s' "$current"
  else
    "$generator"
  fi
}
copy_jar() {
  local module="$1" target="$2" src
  src="$(find "$REPO_DIR/$module/target" -maxdepth 1 -name '*.jar' ! -name 'original-*' -print -quit)"
  if [[ -z "$src" ]]; then
    echo "jar not found for $module; run deploy/build.sh first" >&2
    exit 1
  fi
  cp "$src" "$target"
  echo "  installed $module -> $target"
}
wait_port() {
  local port="$1" name="$2" i
  for i in $(seq 1 40); do
    if (echo >"/dev/tcp/127.0.0.1/$port") >/dev/null 2>&1; then
      echo "  $name listening on $port"
      return 0
    fi
    sleep 2
  done
  echo "  TIMEOUT waiting $name on $port; check: journalctl -u $name -n 50" >&2
  return 1
}
# iot-ai 不是 jar 包：只同步源码与锁文件，不覆盖服务器上已建好的虚拟环境
copy_iot_ai() {
  mkdir -p "$ROOT/iot-ai"
  (cd "$REPO_DIR/iot-ai" && tar --exclude='./.venv' --exclude='__pycache__' --exclude='./.env' \
      --exclude='.pytest_cache' -cf - .) | (cd "$ROOT/iot-ai" && tar -xf -)
  # 本机可能是 CRLF 换行，统一转 LF，避免服务器上 shebang 解析失败
  find "$ROOT/iot-ai" -type f \( -name '*.py' -o -name '*.sh' -o -name '*.toml' \) -exec sed -i 's/\r$//' {} +
  echo "  installed iot-ai -> $ROOT/iot-ai"
}
# 用 uv 在部署目录内安装独立的 Python 3.11 与虚拟环境，不依赖系统 Python
ensure_iot_ai_runtime() {
  AI_PYTHON="${AI_PYTHON:-$ROOT/iot-ai/.venv/bin/python}"
  if [[ -x "$AI_PYTHON" ]] && "$AI_PYTHON" -c 'import fastapi, pymilvus' >/dev/null 2>&1; then
    echo "  iot-ai runtime ready: $AI_PYTHON"
    return 0
  fi
  local uv_bin="uv"
  if ! command -v uv >/dev/null 2>&1; then
    local uv_install="$ROOT/iot-ai/.uv-install"
    mkdir -p "$uv_install"
    export UV_INSTALL_DIR="$uv_install" UV_NO_MODIFY_PATH=1
    echo "  installing uv -> $uv_install"
    curl -LsSf https://astral.sh/uv/install.sh | sh >&2
    uv_bin="$uv_install/uv"
  fi
  export UV_PYTHON_INSTALL_DIR="$ROOT/iot-ai/python"
  # CentOS 7 的 GCC 4.8 无法编译新版 numpy/pandas：pyproject 已固定为有
  # manylinux2014 wheel 的版本；这里再用国内镜像 + --no-build 双保险。
  export UV_DEFAULT_INDEX="${UV_DEFAULT_INDEX:-https://pypi.tuna.tsinghua.edu.cn/simple}"
  "$uv_bin" python install 3.11 >&2
  "$uv_bin" sync --directory "$ROOT/iot-ai" --no-dev --no-build >&2
  chown -R iot:iot "$ROOT/iot-ai"
  if [[ ! -x "$AI_PYTHON" ]]; then
    echo "iot-ai runtime install failed; check network access to astral.sh / GitHub" >&2
    exit 1
  fi
  echo "  iot-ai runtime installed: $AI_PYTHON"
}

id -u iot >/dev/null 2>&1 || useradd --system --home-dir "$ROOT" --shell /usr/sbin/nologin iot
mkdir -p "$ROOT"/{auth-service,admin-service,platform-java,message-manager,proxytcp/data,gatewaymock,web/dist,secrets,backups}
[ -d "$ROOT/iot-ai" ] || mkdir -p "$ROOT/iot-ai"
chmod 700 "$ROOT/secrets"

LOG_PATH="${LOG_PATH:-/opt/iot-platform/log}"
for app in $COMPONENTS; do
  mkdir -p "$LOG_PATH/$app"
done
chown -R iot:iot "$LOG_PATH"
# 服务以 iot 用户运行（ProxyTcp 的 H2 需要在 proxytcp/data 下建库），统一修正属主
chown -R iot:iot "$ROOT"

echo "[install] environment"
sed "s|<填写服务器IP>|$SERVER_IP|g" "$ENV_FILE" >"$ROOT/deploy.env"
chmod 600 "$ROOT/deploy.env"
chown iot:iot "$ROOT/deploy.env"

if [[ "${INIT_DB:-0}" == "1" ]]; then
  echo "[install] initialize database baseline"
  if [[ ! -f "$REPO_DIR/sql/sys-mysql.sql" || ! -f "$REPO_DIR/sql/iot-mysql.sql" ]]; then
    echo "baseline SQL missing in bundle; expected sql/sys-mysql.sql and sql/iot-mysql.sql" >&2
    exit 1
  fi
  read -r -a MYSQL_CMD <<<"${MYSQL_CLI:-mysql}"
  CLI_BIN="${MYSQL_CMD[0]##*/}"
  if [[ "$CLI_BIN" == "mysql" || "$CLI_BIN" == "mariadb" ]]; then
    # 目标机 MySQL 跑在 Docker 里，宿主机未必有 mysql 客户端；自动复用容器内的客户端。
    if ! command -v "$CLI_BIN" >/dev/null 2>&1 && command -v docker >/dev/null 2>&1; then
      MYSQL_CONTAINER="$(docker ps --format '{{.Names}}' | grep -i mysql | head -1 || true)"
      if [[ -n "$MYSQL_CONTAINER" ]]; then
        echo "  using mysql client in container: $MYSQL_CONTAINER"
        MYSQL_CMD=(docker exec -e "MYSQL_PWD=${MYSQL_PASSWORD:-}" -i "$MYSQL_CONTAINER" mysql)
        MYSQL_ARGS=(-u "${MYSQL_USER:-root}")
      else
        MYSQL_ARGS=(-h "${MYSQL_HOST:-127.0.0.1}" -P "${MYSQL_PORT:-3306}" -u "${MYSQL_USER:-root}")
      fi
    else
      MYSQL_ARGS=(-h "${MYSQL_HOST:-127.0.0.1}" -P "${MYSQL_PORT:-3306}" -u "${MYSQL_USER:-root}")
    fi
  else
    MYSQL_ARGS=(-u "${MYSQL_USER:-root}")
  fi
  MYSQL_PWD="${MYSQL_PASSWORD:-}" "${MYSQL_CMD[@]}" "${MYSQL_ARGS[@]}" <"$REPO_DIR/sql/sys-mysql.sql"
  MYSQL_PWD="${MYSQL_PASSWORD:-}" "${MYSQL_CMD[@]}" "${MYSQL_ARGS[@]}" <"$REPO_DIR/sql/iot-mysql.sql"
fi

echo "[install] artifacts"
# 单元名 -> bundle 模块目录名:jar 名
declare -A MODULE_DIR=( [auth-service]=auth-service [admin-service]=admin-service [platform-java]=platform_java [message-manager]=message_manager [proxytcp]=ProxyTcp [gatewaymock]=GatewayMock )
declare -A JAR_NAME=(  [auth-service]=auth-service.jar [admin-service]=admin-service.jar [platform-java]=platform-java.jar [message-manager]=message-manager.jar [proxytcp]=proxytcp.jar [gatewaymock]=gateway-mock.jar )
for m in $COMPONENTS; do
  [[ "$m" == "iot-ai" ]] && continue   # 非 jar 组件，在下方单独处理
  copy_jar "${MODULE_DIR[$m]}" "$ROOT/$m/${JAR_NAME[$m]}"
done
has iot-ai && copy_iot_ai
if has web; then
  if [[ ! -d "$REPO_DIR/web_vue3/dist" ]]; then
    echo "web_vue3/dist missing; run deploy/build.sh first" >&2
    exit 1
  fi
  cp -a "$REPO_DIR/web_vue3/dist/." "$ROOT/web/dist/"
fi

echo "[install] secrets (RS256 + HMAC + gateway token)"
# 重跑时保留上次安装生成的真实密钥，避免占位符被重新随机化
if [[ -f "$ROOT/secrets.env" ]]; then
  echo "  keeping existing $ROOT/secrets.env"
  set -a
  . "$ROOT/secrets.env"
  set +a
fi
JWT_KEY="$(resolve_secret AUTH_JWT_PRIVATE_KEY gen_jwt_key)"
WEB_SECRET="$(resolve_secret AUTH_CLIENT_WEB_SECRET gen_hex)"
APP_SECRET="$(resolve_secret AUTH_CLIENT_APP_SECRET gen_hex)"
MINI_SECRET="$(resolve_secret AUTH_CLIENT_MINI_SECRET gen_hex)"
ADMIN_SECRET="$(resolve_secret AUTH_SERVICE_ADMIN_SECRET gen_hex)"
PLATFORM_SECRET="$(resolve_secret AUTH_SERVICE_PLATFORM_SECRET gen_hex)"
MESSAGE_SECRET="$(resolve_secret AUTH_SERVICE_MESSAGE_SECRET gen_hex)"
PROXY_SECRET="$(resolve_secret AUTH_SERVICE_PROXY_SECRET gen_hex)"
AI_LLM_KEY="$(resolve_secret AI_LLM_API_KEY true)"
BOOTSTRAP_PWD="$(resolve_secret ADMIN_BOOTSTRAP_PASSWORD gen_pass)"
MASTER_TOKEN="$(resolve_secret GATEWAY_AUTH_MASTER_TOKEN gen_token)"
cat >"$ROOT/secrets.env" <<EOF
AUTH_JWT_PRIVATE_KEY="$JWT_KEY"
AUTH_CLIENT_WEB_SECRET=$WEB_SECRET
AUTH_CLIENT_APP_SECRET=$APP_SECRET
AUTH_CLIENT_MINI_SECRET=$MINI_SECRET
AUTH_SERVICE_ADMIN_SECRET=$ADMIN_SECRET
AUTH_SERVICE_PLATFORM_SECRET=$PLATFORM_SECRET
AUTH_SERVICE_MESSAGE_SECRET=$MESSAGE_SECRET
AUTH_SERVICE_PROXY_SECRET=$PROXY_SECRET
ADMIN_BOOTSTRAP_PASSWORD=$BOOTSTRAP_PWD
GATEWAY_AUTH_MASTER_TOKEN=$MASTER_TOKEN
AI_LLM_API_KEY=$AI_LLM_KEY
EOF
chmod 600 "$ROOT/secrets.env"
chown iot:iot "$ROOT/secrets.env" "$ROOT/secrets"

echo "[install] gateway start script"
if has gatewaymock; then
cat >"$ROOT/gatewaymock/start.sh" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
if [[ "${GATEWAY_AUTH_MODE:-master}" == "secret" ]]; then
  AUTH_ARG="--auth-secret=${GATEWAY_AUTH_SECRET:?GATEWAY_AUTH_SECRET is required in secret mode}"
else
  AUTH_ARG="--token=${GATEWAY_AUTH_MASTER_TOKEN:?GATEWAY_AUTH_MASTER_TOKEN is missing}"
fi
exec "${JAVA_BIN:-/usr/bin/java}" -jar "$(dirname "$0")/gateway-mock.jar" \
  --host=127.0.0.1 --port=50001 \
  --device-id="${GATEWAY_DEVICE_ID:-30261203001}" \
  --interval="${GATEWAY_REPORT_INTERVAL_MS:-30000}" \
  --resend-interval="${GATEWAY_RESEND_INTERVAL_MS:-60000}" \
  --max-resend="${GATEWAY_MAX_RESEND:-8}" \
  "$AUTH_ARG"
EOF
chmod 750 "$ROOT/gatewaymock/start.sh"
chown iot:iot "$ROOT/gatewaymock/start.sh"
fi

echo "[install] systemd units"
# iot-ai 的解释器路径在安装运行时后才能确定
has iot-ai && ensure_iot_ai_runtime
for unit in $COMPONENTS; do
  sed -e "s|/opt/iot-platform|$ROOT|g" -e "s|/usr/bin/java|$JAVA_BIN|g" -e "s|__AI_PYTHON__|${AI_PYTHON:-$ROOT/iot-ai/.venv/bin/python}|g" \
    "$SCRIPT_DIR/systemd/$unit.service" >"/etc/systemd/system/$unit.service"
done
systemctl daemon-reload
for unit in $COMPONENTS; do
  systemctl enable "$unit" >/dev/null
done

if has web && command -v nginx >/dev/null 2>&1; then
  echo "[install] nginx"
  mkdir -p /etc/nginx/snippets
  sed "s|/opt/iot-platform|$ROOT|g" "$SCRIPT_DIR/nginx/iot-platform.conf" \
    >/etc/nginx/conf.d/iot-platform.conf
  cp "$SCRIPT_DIR/nginx/iot-proxy-headers.conf" /etc/nginx/snippets/iot-proxy-headers.conf
  if [[ -e /etc/nginx/sites-enabled/default ]]; then
    rm -f /etc/nginx/sites-enabled/default
  fi
  nginx -t && { systemctl reload nginx 2>/dev/null || systemctl restart nginx; }
else
  echo "  nginx not installed; skip reverse proxy (frontend still available at $ROOT/web/dist)" >&2
fi

echo "[install] start services in dependency order"
# 用 restart 而非 start：重复安装时强制重载新 env/jar（start 对已运行服务是空操作）
start_unit() { # $1=单元名 $2=端口变量名 $3=默认端口
  has "$1" || return 0
  systemctl restart "$1"
  wait_port "${!2:-$3}" "$1"
}
start_unit auth-service AUTH_PORT 9000
start_unit admin-service ADMIN_PORT 9001
start_unit platform-java PLATFORM_PORT 9002
start_unit message-manager MESSAGE_PORT 9005
start_unit proxytcp PROXY_TCP_PORT 50001
start_unit iot-ai AI_PORT 9010
has gatewaymock && systemctl restart gatewaymock
sleep 3
systemctl is-active $COMPONENTS

echo
echo "[install] done"
if has web; then
  echo "  UI:            http://$SERVER_IP:${WEB_PORT:-18080}/"
  echo "  auth:          http://$SERVER_IP:${WEB_PORT:-18080}/api/auth/login"
  echo "  admin:         http://$SERVER_IP:${WEB_PORT:-18080}/admin-api/menus/tree"
  echo "  platform data: http://$SERVER_IP:${WEB_PORT:-18080}/api/devices"
fi
has auth-service && echo "  auth api:      http://$SERVER_IP:${AUTH_PORT:-9000}/api/auth/login"
has platform-java && echo "  platform api:  http://$SERVER_IP:${PLATFORM_PORT:-9002}/actuator/health"
has message-manager && echo "  message api:   http://$SERVER_IP:${WEB_PORT:-18080}/api/v1/messages/unread-count"
has proxytcp && echo "  gateway TCP:   $SERVER_IP:${PROXY_TCP_PORT:-50001}"
has iot-ai && echo "  ai api:        http://$SERVER_IP:${WEB_PORT:-18080}/ai-api/health"
echo "  logs:          journalctl -u $COMPONENTS -f"
