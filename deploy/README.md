# 生产部署（47.105.61.204 · systemd 裸机 · 单 IP 多端口 HTTP）

在 `47.105.61.204` 部署六个组件：`auth-service`、`admin-service`、`platform_java`、`ProxyTcp`、`GatewayMock`、`web_vue3`。

服务器已有 80/8080/8081 站点，且 18083 被 EMQX 占用；本平台使用 18080/9000/9001/9002，不触碰既有服务。MySQL/RabbitMQ 沿用现有远端实例，Redis 使用本机 6379（无密码）。表结构由 `sql/sys-mysql.sql` + `sql/iot-mysql.sql` 建立；Liquibase 已移除并保持关闭。ProxyTcp 使用 H2 文件库。

## 端口与链路

| 端口 | 服务 | 说明 |
| --- | --- | --- |
| 18080 | nginx | 前端 dist + 同域 API 反代 |
| 9000 | auth-service | 登录、refresh、SSO、JWKS |
| 9001 | admin-service | 菜单、用户、角色、组织 |
| 9002 | platform_java | 业务接口与 `/actuator/health` |
| 8010 | ProxyTcp | REST，仅本机/内网使用 |
| 50001 | ProxyTcp | 网关 TCP 接入 |

路径映射：

- `/api/auth/*`、`/api/sso/*`、`/sso/*`、`/.well-known/jwks.json` → auth-service:9000
- `/admin-api/api/admin/*` → 重写为 `/api/admin/*` → admin-service:9001
- 其他 `/api/*` → platform_java:9002
- 上行：`GatewayMock → 50001 → ProxyTcp → proxy.uplink → platform_java`
- 下行：`platform_java → proxy.downlink → ProxyTcp → GatewayMock`

## 环境变量要点

编辑 `deploy/.env`（gitignored）：

- `SERVER_IP=47.105.61.204`，`JAVA_BIN=/usr/bin/java`
- `WEB_PORT=18080`，`AUTH_PORT=9000`，`ADMIN_PORT=9001`，`PLATFORM_PORT=9002`
- MySQL：`kebaimaster1.chinanorth2.cloudapp.chinacloudapi.cn:3310`
- Redis：`127.0.0.1:6379`，**无密码**（`REDIS_PASSWORD=` 留空）
- RabbitMQ：`kebaimaster1.chinanorth2.cloudapp.chinacloudapi.cn:5673`，vhost `/iot_host`
- `INIT_DB=0`：基线 SQL 已在开发机用 mysql 客户端执行；目标机无 mysql 客户端
- `dbtype=h2`

## 构建与部署

```bash
export JAVA_HOME='C:\Program Files\Java\jdk-17.0.11'
export MAVEN='/c/Programs/apache-maven-3.9.9/bin/mvn.cmd'
export NPM='/c/Programs/nodejs22.231/npm.cmd'
bash deploy/build.sh deploy/.env
bash deploy/pack.sh deploy/dist deploy/.env
REMOTE_SSH_PASSWORD='<服务器root口令>' python deploy/remote-install.py \
  --host 47.105.61.204 --user root \
  --bundle deploy/dist/iot-platform-bundle-YYYYMMDD-HHMMSS.tar.gz \
  --env deploy/.env
```

## 验证

```bash
curl -s http://127.0.0.1:9000/actuator/health   # {"status":"UP"}
curl -s http://127.0.0.1:9002/actuator/health   # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18080/   # 200
curl -s -X POST http://47.105.61.204:18080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"sysadmin","password":"Admin@123456","clientId":"web"}'
curl -s http://47.105.61.204:18080/admin-api/api/admin/menus/tree \
  -H 'Authorization: Bearer <accessToken>'
curl -s http://47.105.61.204:18080/api/devices \
  -H 'Authorization: Bearer <accessToken>'
journalctl -u gatewaymock -n 80 --no-pager   # sent=37 failed=0
```

浏览器：`http://47.105.61.204:18080/`，账号 `sysadmin`，密码 `Admin@123456`（本次已将现有账号哈希重置为该密码）。

## 说明

- admin-service 未暴露 `/actuator/health`，返回 500 属正常；请用业务接口验证。
- `secrets.env` 保留安装时生成的 RS256 私钥、HMAC 服务密钥、客户端密钥和网关 token，权限 0600。
- ProxyTcp H2 文件库位于 `/opt/iot-platform/proxytcp/data/proxy.mv.db`，不要删除。
- 旧服务已在本次部署前停用；nginx 80/8080 既有站点和 EMQX 18083 未改动。

### 前端发布注意事项

- Vite 以内容哈希命名 chunk，发布时必须**合并**而不是整体替换 `web/dist/assets`：
  整体替换会让用户已打开的页面请求旧 chunk 全部 404，表现为白屏/点不动。
  `install.sh` 用 `cp -a web_vue3/dist/. web/dist/` 即为合并语义；手工发布时同样保留旧文件。
- `npm run build` 末尾会执行 `scripts/check-bundle.mjs`：检测 vue/pinia/element-plus 等运行时
  是否被打进多份（重复实例会让 Pinia 读不到 active pinia，登录页整页白屏，仅生产构建暴露），
  命中即构建失败，防止坏产物上线。

## AI 助手（iot-ai，可选组件）

`iot-ai` 是独立的 Python 服务（FastAPI，端口 9010），提供 `/ai-api/*`：知识库管理与 SSE 流式对话。
它不保存账号，所有平台访问都透传登录用户的令牌；向量存放在 Milvus，文档与会话存放在 MySQL。

部署步骤（在上述流程基础上）：

1. `deploy/.env` 的 `COMPONENTS` 加入 `iot-ai`（默认清单不含它），并填写 `AI_LLM_BASE_URL`、`AI_LLM_MODEL`、`AI_EMBEDDING_MODEL`、`AI_MILVUS_URI`。
2. 启动 Milvus（单容器，需 docker compose）：`mkdir -p /opt/iot-platform/milvus && cp deploy/milvus/docker-compose.yml /opt/iot-platform/milvus/ && cd /opt/iot-platform/milvus && docker compose up -d`。
3. `pack.sh` 的 `COMPONENTS` 同样带上 `iot-ai`，然后按原流程上传并安装。`install.sh` 会用 uv 在 `/opt/iot-platform/iot-ai/` 内安装独立的 Python 3.11 与虚拟环境（需要服务器能访问 astral.sh 与 GitHub）。
4. 在 139 执行迁移 `sql/migrations/2026-12-15-iot-ai.sql`（新建四张 `ai_*` 表，并登记产品与菜单）。
5. 把大模型密钥写入 `/opt/iot-platform/secrets.env`：`AI_LLM_API_KEY=<密钥>`（权限保持 600），再 `systemctl restart iot-ai`。
6. 在「系统管理 → 机构产品」为需要的机构分配「AI 助手」。

验证：

```bash
systemctl is-active iot-ai
curl -s http://127.0.0.1:9010/health          # {"code":200,"data":{"status":"UP","llm":true,"km":true,...}}
curl -s http://127.0.0.1:18080/ai-api/health
journalctl -u iot-ai -n 50 --no-pager
```

### 当前实际拓扑（158 后端 + 139 前端）

云安全组未放行 9010，139 无法直接访问 `47.104.160.158:9010`。本次部署用反向 SSH 隧道解决：

- 158 生成密钥 `~/.ssh/iot_ai_tunnel`，公钥追加到 139 的 `/root/.ssh/authorized_keys`。
- 158 的 `iot-ai-tunnel.service`（见 `deploy/systemd/iot-ai-tunnel.service`，把 `<前端服务器IP>` 换成实际 IP）把 139 的 `127.0.0.1:9010` 映射到 158 的 `127.0.0.1:9010`。
- 139 的 nginx `location /ai-api/` 使用 `proxy_pass http://127.0.0.1:9010`（而不是 158 公网地址），并关闭缓冲以支持 SSE。
- 已在 139 的 `/etc/nginx/conf.d/iot-platform.conf` 备份原配置：`iot-platform.conf.bak-ai-20261215`。
- 数据库迁移前已备份 `sys_menu`、`sys_product`、`sys_product_menu` 到 139 的 `*bak_20261215` 表。
