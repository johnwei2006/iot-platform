# 生产试用部署（systemd 裸机 · 单 IP 多端口 HTTP）

在一台 Linux 服务器上部署六个组件：`auth-service`、`admin-service`、`platform_java`、`ProxyTcp`、`GatewayMock`、`web_vue3`。
MySQL / Redis / RabbitMQ 复用现有远端实例，**直接使用现有 `iot-platform` 库的数据**（含历史设备与账号），不导入、不重建表。

## 端口与链路

| 端口 | 服务 | 说明 |
| --- | --- | --- |
| 80 | nginx | 前端 dist + 同域 API 反代（`/api`、`/admin-api`、`/auth-api`、`/sso`） |
| 8081 | platform_java | 业务接口与 `/actuator/health` |
| 8083 | auth-service | 登录、refresh、SSO、JWKS |
| 8084 | admin-service | 菜单、用户、角色、组织 |
| 8010 | ProxyTcp | REST，仅本机/内网使用 |
| 50001 | ProxyTcp | 网关 TCP 接入，需对网关/模拟器开放 |

请求路径映射：

- 浏览器 `/api/auth/*`、`/api/sso/*`、`/sso/*`、`/.well-known/jwks.json` → auth-service:8083
- 浏览器 `/admin-api/menus/tree` → 重写为 `/api/admin/menus/tree` → admin-service:8084
- 其他 `/api/*`（设备、告警、数据、下行等）→ platform_java:8081
- 上行：`GatewayMock → 50001 → ProxyTcp → proxy.uplink → platform_java`（进程内解码入库）
- 下行：`platform_java → proxy.downlink → ProxyTcp → GatewayMock`

## 前置条件

- Linux 服务器（Ubuntu 22.04 / CentOS 7+），可 `sudo`
- JDK 17、Maven 3.6+、Node 20 + npm、nginx、openssl、curl
- 远端 MySQL / Redis / RabbitMQ 网络可达（地址在 `.env` 中）
- **注意**：试用操作会写进现有 `iot-platform` 库，不要在其中做不可逆的数据清理

## 部署步骤

### 1. 填写环境变量

```bash
cd deploy
cp .env.example .env
vi .env
```

必须填写：`SERVER_IP`、`MYSQL_PASSWORD`、`REDIS_PASSWORD`（RabbitMQ 默认 admin/admin，按实际改）。
`<填写服务器IP>` 占位会被 `install.sh` 自动替换为 `SERVER_IP`；`<生成>` 占位会自动生成随机密钥。

### 2. 构建

```bash
chmod +x build.sh install.sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64   # 按实际路径
./build.sh
```

构建五个 jar 到各模块 `target/`，并构建前端 `web_vue3/dist`。构建时通过 `VITE_*` 注入 API 地址，**不修改仓库里的 `.env.production`**。
如需连单测一起跑，把 `build.sh` 里的 `MVN_ARGS` 判断改为始终执行测试。

也可以在开发机构建后把整个仓库目录复制到服务器，再在服务器上执行 `install.sh`。

### 3. 安装并启动

```bash
sudo ./install.sh            # 或 sudo ./install.sh /path/to/.env
```

脚本会：创建 `iot` 系统用户与 `/opt/iot-platform` 目录 → 安装 jar/dist → 生成 RS256 JWT 私钥、HMAC 服务密钥、客户端密钥、网关 token（写入 `secrets.env`，权限 0600）→ 注册五个 systemd unit → 配置 nginx → 按 auth → admin → platform → ProxyTcp → GatewayMock 顺序启动并等待端口就绪。

重复执行会保留 `.env` 与 `secrets.env` 中已有的真实密钥，只更新 jar/dist 与配置。

### 4. 验证

```bash
# 端口
ss -lntp | grep -E ':(80|8081|8083|8084|8010|50001)\b'

# 服务状态
systemctl is-active auth-service admin-service platform-java proxytcp gatewaymock

# 登录与接口
curl -s -X POST http://<SERVER_IP>/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"sysadmin","password":"<现有密码>","clientId":"web"}'
curl -s http://<SERVER_IP>/admin-api/menus/tree -H 'Authorization: Bearer <accessToken>'
curl -s http://<SERVER_IP>/api/devices -H 'Authorization: Bearer <accessToken>'

# 网关模拟链路：应看到周期上报 sent=37 failed=0
journalctl -u gatewaymock -n 80 --no-pager

# RabbitMQ 管理页：/iot_host 下 proxy.uplink 与 proxy.downlink 的 consumers 与 ack 计数
```

浏览器打开 `http://<SERVER_IP>/`，用现有 `sysadmin` 账号登录。 admin 引导程序只在账号不存在时创建，不会重置已有密码。

## 密钥与认证

- **JWT**：使用 RS256。安装脚本生成 2048 位 PKCS#8 私钥并以单行 base64 写入 `AUTH_JWT_PRIVATE_KEY`（`TokenService.pemBody()` 会剥离 PEM 头尾和空白）。auth-service 在 `/.well-known/jwks.json` 发布公钥，admin/platform 通过 `AUTH_SERVICE_BASE_URL=http://127.0.0.1:8083` 拉取验签。不要改回 HS256：兼容模式下 JWKS 为空，下游无法验签。
- **服务间 HMAC**：`AUTH_SERVICE_ADMIN_SECRET` / `AUTH_SERVICE_PLATFORM_SECRET` / `AUTH_SERVICE_PROXY_SECRET` 由脚本生成并写入 `secrets.env`，各服务通过 `EnvironmentFile` 读取，值必须一致。
- **GatewayMock**：默认 `GATEWAY_AUTH_MODE=master`，脚本生成 10 字符 master token，同时注入 ProxyTcp 与模拟器。这是**联调机制**，适合生产试用；若要更贴近真实网关，先在平台上把设备 `30410007102` 的预共享密钥写入数据库或调用 `PUT /api/devices/30410007102/secret`，然后把 `.env` 改为 `GATEWAY_AUTH_MODE=secret` + `GATEWAY_AUTH_SECRET=<密钥>`，清空 `GATEWAY_AUTH_MASTER_TOKEN` 后重跑 `install.sh`。
- 所有密钥文件权限为 0600，只有 `iot` 用户可读；不要把 `.env` / `secrets.env` 提交到 git。

## 日志

五个 Java 模块都带 `logback` 配置：控制台输出到 journal，同时按天/按大小滚动写文件。

| 服务 | 日志文件 |
| --- | --- |
| auth-service | `/var/log/iot-platform/auth-service/{application,error}.log` |
| admin-service | `/var/log/iot-platform/admin-service/{application,error}.log` |
| platform-java | `/var/log/iot-platform/platform-java/{application,error}.log` |
| ProxyTcp | `/var/log/iot-platform/proxytcp/{application,error}.log` |
| GatewayMock | `/var/log/iot-platform/gatewaymock/{application,error}.log` |

- 路径由 `LOG_PATH` 控制，子目录由 systemd unit 中的 `LOG_APP` 决定；`install.sh` 会自动创建并授权 `iot` 用户。
- 级别由 `LOG_LEVEL` 控制（默认 INFO）；改完 `.env` 重跑 `install.sh` 并 `systemctl restart <服务>` 生效。
- `error.log` 只收 ERROR 及以上；全量日志单文件超过 100MB 或跨天滚动，保留 30 天、上限 2GB（error 为 50MB/1GB），gzip 归档。
- 本地直接运行 jar 时默认写到各模块目录下的 `./logs/<模块名>/`，不依赖部署环境。
- ProxyTcp 的旧 `log4j.properties` 在 Spring Boot 3 下不生效，实际使用的是 `logback-spring.xml`。

## 运维

```bash
# 启停
sudo systemctl restart platform-java
sudo systemctl stop gatewaymock && sudo systemctl start gatewaymock

# 日志
journalctl -u proxytcp -f
journalctl -u platform-java -n 100 --no-pager

# 升级：重新构建后 reinstall（保留密钥）
./build.sh && sudo ./install.sh

# 回滚
sudo systemctl disable --now auth-service admin-service platform-java proxytcp gatewaymock
sudo rm -f /etc/systemd/system/{auth-service,admin-service,platform-java,proxytcp,gatewaymock}.service /etc/nginx/conf.d/iot-platform.conf
sudo systemctl daemon-reload && sudo nginx -t && sudo systemctl reload nginx
```

ProxyTcp 的 H2 文件库位于 `/opt/iot-platform/proxytcp/data/proxy.mv.db`，systemd 固定了工作目录；**不要手工删除**，否则下行重发缓存与设备在线态会丢失。

## 注意事项与 FAQ

- **共用开发库**：启动时 `LIQUIBASE_ENABLED=false`，不再执行建表变更；所有设备、账号、历史数据与开发环境是同一份，试用的数据会互相影响。
- **health 503**：platform_java 的 `/actuator/health` 若因远端 Redis 不通返回 503，属环境问题；上行处理按设计 fail-open，不阻断链路。
- **前端登录页**：`VITE_APP_SSO_LOGIN_URL` 留空时使用前端内置登录页，账号密码走 `/api/auth/login`；若已配置统一登录页，可把它改为 `/sso/login`（nginx 已代理 auth-service 的 SSO 页面）。
- **nginx 403/404**：检查 `/opt/iot-platform/web/dist/index.html` 是否存在，以及 `/etc/nginx/conf.d/iot-platform.conf` 是否已被 `nginx -t` 通过；若服务器已有默认站点占用 80，脚本会移除 `sites-enabled/default`。
- **网关连不上 50001**：检查防火墙/安全组是否放行 TCP 50001，以及 `journalctl -u proxytcp`。
