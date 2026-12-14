IoT 平台（iot-platform）
========================

面向物联网设备接入、监测与控制的单体仓库（monorepo），覆盖「网关固件 → TCP 接入 →
业务平台 → Web 管理端 / 微信小程序」的完整链路，并提供统一的认证、机构权限、
系统管理与 AI 智能助手能力。所有源码只在本仓库提交。

整体链路
--------
  设备侧   Gateway4GCat1(固件) / GatewayMock(模拟器) --TCP 50001--> ProxyTcp
  消息层   ProxyTcp --RabbitMQ(iot.exchange)--> platform_java
  业务层   platform_java(物联网业务)  admin-service(系统管理)  auth-service(认证)
  应用层   web_vue3(管理端)  mini_uniapp(微信小程序)  iot-ai(AI 服务)
  存储     MySQL / Redis / RabbitMQ / TDengine(可选) / Milvus(可选)

仓库模块
--------
后端（Java 17 + Spring Boot 3.3.5）
  api/                    共享契约包（Feign 客户端、常量、DTO/VO）：
                          auth-service-api / admin-service-api / platform-api，
                          版本 0.0.1-SNAPSHOT，其余服务依赖它，构建前必须先 install。
  auth-service/           认证中心（端口 9000）：账号登录、JWT 签发、refresh token、
                          SSO 单点登录、JWKS 公钥发布、微信登录、会话撤销。
  admin-service/          系统管理（端口 9001）：机构、角色、菜单、产品、参数、
                          用户、用户访问管理、网关二维码绑定编排、管理端审计。
  platform_java/          物联网业务平台（端口 9002）：设备/网关/节点/传感器/控制设备/
                          区域/告警/视频/生产管理，内置协议编解码（原独立 dtm 模块已合并）。
  ProxyTcp/               TCP 接入网关（Netty）：TCP 端口 50001，REST 端口 8010；
                          负责网关认证、token 校验、上下行转发与重发。
  GatewayMock/             常驻网关模拟器（TCP 客户端），用于联调与生产环境常驻压测链路。

前端
  web_vue3/               管理端（Vue3 + TypeScript + Vite + Element Plus）。
  mini_uniapp/            微信小程序（uni-app，Vue3 + TypeScript）。

固件与硬件
  Gateway4GCat1/         网关固件：RT-Thread + STM32F4 + 4G Cat.1，
                          含 lora / lte / modbus / sensor_read / power_manager /
                          iap / flash_internal / flash_external / console 等模块。
  Gateway4GCat1_bootloader/  网关 bootloader（Keil MDK 工程）。

AI 服务
  iot-ai/                 Python 3.11+ / FastAPI 智能助手服务（端口 9010）：
                          机构范围内的数据问答、知识库（Milvus 向量检索）、设备控制。

其他
  sql/                    表结构基线与增量脚本。
  deploy/                 生产部署脚本、systemd 单元、Nginx 配置、环境变量模板。
  docs/                   协议文档（protocol-gateway-auth.md）。
  Protocal5.0.xlsx        通信协议 5.0 定义。

技术栈与构建环境
----------------
- Java 后端统一 JDK 17 + Spring Boot 3.3.5，Spring Cloud 2023.0.3（OpenFeign），
  MyBatis-Plus 3.5.7（MySQL），jjwt 0.12.6，JUnit 5。
  构建要求：JDK 17+、Maven 3.6.3+。
- ProxyTcp 使用 JPA + H2 文件库（profile=h2）或 MongoDB（profile=mongo），具体见下文。
- 管理端要求 Node.js >= 22.12（Vite 8）；小程序使用 uni-app + Vite 5。
- AI 服务依赖 FastAPI / SQLAlchemy / pymilvus / openai 等，见 iot-ai/pyproject.toml。

服务端口与路由
--------------
  9000    auth-service      /api/auth/**、/api/sso/**、/sso/**、/.well-known/jwks.json
  9001    admin-service     /api/admin/**、/api/gateway-bind/**
  9002    platform_java     /api/**（业务接口）、/internal/**（服务间 HMAC 调用）
  8010    ProxyTcp REST     /api/gateway/reconnect-records、/api/gateway/token-requests 等
  50001   ProxyTcp TCP     网关接入端口
  9010    iot-ai             /health、/chat/**、/km/**
  18080   Nginx（生产）     前端静态资源 + 同域反向代理

  Nginx 路径映射：/api/auth、/api/sso、/sso、/.well-known/jwks.json → auth-service；
  /admin-api 去前缀 → admin-service；/m/ → 网关绑定 H5 页；其余 /api → platform_java。
  开发环境由 web_vue3/vite.config.ts 代理：/api → 9002、/auth-api → 9000、
  /admin-api → 9001、/proxy-api → 8010。
  各端口可用环境变量覆盖：AUTH_PORT / ADMIN_PORT / PLATFORM_PORT / AI_PORT。

认证与权限体系
--------------
1. 登录与令牌
   - auth-service 统一签发 JWT（RS256 推荐，经 /.well-known/jwks.json 发布公钥；
     兼容 HS256）。access token 默认 30 分钟，refresh token 默认 7 天，
     以 HttpOnly Cookie（auth_refresh）携带，也可退回响应体模式。
   - SSO：统一登录页 /sso/login 签发 ticket，客户端（web / app / mini）兑票换 token。
   - 微信登录：小程序登录、小程序码扫码登录（web 弹窗轮询 /api/auth/wechat/qr/*）、
     微信开放平台网站应用授权。
   - 登录失败限流（默认 10 次 / 15 分钟）；审计事件异步写入 sys_auth_event。
2. 下游验签
   - admin-service / platform_java 优先从 JWKS 拉公钥本地验签（校验签名、过期、
     iss/aud），再查 Redis 撤销状态；公钥未就绪时回退 auth-service /api/auth/verify。
   - 服务间调用 /internal/** 使用 HMAC 密钥（auth-service 配置 auth.service-keys，
     各服务用 AUTH_SERVICE_*_SECRET 注入同一密钥）。
3. 机构与权限
   - 机构编码规则 6-2-2：一级 6 位，每级 2 位，最多 3 级（总部根编码默认 000001）。
   - 角色：SUPER_ADMIN 为平台级角色（sys_role.org_code 为空）；其余角色归属具体机构。
   - 业务数据（机构、角色、用户、参数、全部 iot_* 表）按机构编码过滤，
     机构管理员只能管理本机构及下级机构。
   - 用户可见菜单由「机构 → 产品 → 菜单」决定：产品（sys_product）绑定菜单
     （sys_product_menu）并分配给机构（sys_product_org），未分配产品的菜单不可见。
   - 超管专属菜单（菜单管理、产品列表、参数列表、用户访问管理）对机构管理员隐藏。
   - 管理端写操作审计写入 sys_admin_audit_log（不含密码、令牌等敏感信息）。

系统管理业务（admin-service）
-----------------------------
- 机构管理：新增机构时同步创建管理员与角色并可分配产品；机构带经纬度位置，
  供地图默认定位。
- 角色管理：新建角色归属当前机构；机构管理员不可编辑、删除角色。
- 用户管理：单角色新增；超管专属分配；受保护删除。
- 参数管理：按机构生效的参数（sys_parameter / sys_parameter_org），支持标题、图标。
- 产品与菜单：菜单树维护、按钮权限点（sys_menu 中 type=BUTTON）。
- 用户访问管理：在线会话查看与强制下线（sys_user_access / sys_user_token_session）。
- 网关二维码绑定：网关二维码为小程序码，微信扫码后在 H5 页确认，
  自动创建机构并把网关绑定到该机构；事件写入 iot_gateway_bind_log；
  公开扫码接口按 IP / 网关限流。

物联网业务（platform_java）
---------------------------
- 物联网管理：网关（列表、详情、认证记录）、节点、传感器、传感器数据（总览、分组）、
  控制设备（设备、规则、记录）、区域（高德地图选点）、告警、消息、视频监控。
- 生产管理：网关生产（入库、配置、信息配置、节点、任务）、设备生产、传感器生产；
  编码自动生成。
- 上行处理：ProxyTcp → 交换机 iot.exchange（routing key proxy.uplink）→
  platform_java 进程内解码 → 业务 handler；消费者手动 ACK，失败进入 DLQ。
  连接/断开事件经 proxy.connection 落 iot_gateway_online_log。
- 下行指令：platform_java → proxy.downlink → ProxyTcp → 网关，发布确认后再处理重发。
- 编解码开关：app.codec.enabled（关闭即纯字节透传）、app.codec.fail-open（解码失败
  继续处理原报文）。
- 视频：iot_video 表 + 萤石 / 乐橙云平台取流，前端用 hls.js / flv.js 播放。

数据存储
--------
- MySQL（库名 iot-platform）：系统管理与物联网业务数据。基线：
  sql/sys-mysql.sql（13 张 sys_* 表 + 种子数据）、sql/iot-mysql.sql（24 张 iot_* 表
  + 字典数据）。新库依次执行两个基线；存量库执行 sql/migrations 下对应的幂等脚本。
  Liquibase 已移除，三个 MySQL 服务的 liquibase.enabled 均为 false。
- Redis：设备实时状态（key 前缀 device:status:，TTL 过期即离线）、
  会话/撤销状态（前缀 auth:）、扫码限流。
- TDengine：传感器时序数据（超级表 sensordata），懒连接，未部署时应用仍可启动。
- RabbitMQ：交换机 iot.exchange，vhost /iot_host。
- Milvus：iot-ai 知识库向量库。
- ProxyTcp 存储：dbtype=mongo（MongoDB）或 dbtype=h2（H2 文件库 ./data/proxy，
  生产使用 h2，文件勿删）。

网关认证协议（协议 5.0 扩展，传输版本 2）
------------------------------------------
详见 docs/protocol-gateway-auth.md。要点：

1. 网关每次联网（含重连）先发送认证请求（命令字 105 / 0x69）：
   gateway_id + 预共享密钥；密钥在网关入库时录入。
2. ProxyTcp 校验后回认证响应（106 / 0x6A），签发 4 字节随机 token。
3. 传输版本 2 的定长段为 45 字节（版本 1 为 41 字节，末尾追加 4 字节 token）。
   认证请求的 token 字段填全 0；之后的收发报文在定长段携带 token。
4. ProxyTcp 逐报文校验 token：无效/未认证报文回错误 ACK（NAK）并丢弃，不转发；
   连接断开 token 失效，重连必须重新认证。
5. 重连记录与 token 申请记录由 ProxyTcp 落库，REST 查询：
   GET /api/gateway/reconnect-records、GET /api/gateway/token-requests。
6. 测试用万能 token：gateway.auth.master-token（4 字符 ASCII 或 8 位十六进制，
   留空关闭）；另有过校验总开关 gateway.auth.token-check-enabled。
   注意：ProxyTcp/src/main/resources/application.yml 的本地默认值为
   token-check-enabled=false、master-token=0000，仅用于本机联调；
   生产环境必须通过环境变量开启校验并清空 master-token。

本地开发
--------
环境：JDK 17、Maven（本机用 C:\Programs\apache-maven-3.9.9\bin\mvn.cmd）、
Node.js >= 22.12，以及 MySQL、Redis、RabbitMQ（vhost /iot_host）。

  # 1) 共享契约包（必须先安装到本地仓库）
  mvn -f api/pom.xml install

  # 2) 按需启动服务（profile 默认、端口见上文）
  mvn -f auth-service/pom.xml spring-boot:run
  mvn -f admin-service/pom.xml spring-boot:run
  mvn -f platform_java/pom.xml spring-boot:run
  mvn -f ProxyTcp/pom.xml spring-boot:run

  # 3) 模拟网关联调
  mvn -f GatewayMock/pom.xml package
  java -jar GatewayMock/target/gateway-mock.jar --token=0000

  # 4) 管理端 / 小程序
  cd web_vue3 && npm install && npm run dev
  cd mini_uniapp && npm install && npm run dev:mp-weixin

  # AI 服务
  cd iot-ai && cp .env.example .env   # 填写大模型与向量库配置
  uv run uvicorn app.main:app --host 127.0.0.1 --port 9010

说明：
- 各服务的 MySQL/Redis/RabbitMQ 连接参数均有 application.yml 默认值，
  可用 MYSQL_*、REDIS_*、RABBITMQ_* 环境变量覆盖。
- ProxyTcp 的 RabbitMQ 连接由 mq_server_url 等参数提供，application.yml 默认
  localhost:5672（guest），可用 MQ_VHOST 等环境变量覆盖；本机联调默认不校验 token。
- 管理端构建命令 npm run build 会在末尾执行 scripts/check-bundle.mjs，
  检测重复的运行时实例，命中即构建失败。
- 回归测试以各模块 mvn test 结果为准。

部署
----
- 生产采用 Nginx + systemd 裸机部署，部署组件：auth-service、admin-service、
  platform_java、ProxyTcp、GatewayMock、web；iot-ai 暂未纳入部署脚本。
- 脚本：deploy/build.sh（构建）→ deploy/pack.sh（打包）→
  deploy/remote-install.py（远程安装，调用 deploy/install.sh）。
  可用 COMPONENTS 变量只部署部分组件。
- 环境变量模板：deploy/.env.example；另有 deploy/.env.158、deploy/.env.prod
  对应不同服务器环境。安装时自动生成 secrets.env（RS256 私钥、HMAC 密钥等，权限 0600）。
- 前端发布：Vite 产物按内容哈希命名，发布时合并到 web/dist 而不是整体替换，
  避免已打开页面请求旧 chunk 导致白屏。
- 详细步骤与验证命令见 deploy/README.md。

文档同步提示
------------
- docs/protocol-gateway-auth.md 与 ProxyTcp 代码一致（token 4 字节、定长段 45 字节）。
- GatewayMock/README.md 中的「51 字节定长段」「platform_java 端口 8081」为过时描述，
  以本文件与代码为准。
- iot-ai 当前尚未纳入 git 跟踪，前端（web_vue3 / mini_uniapp）暂未接入对话入口。
