# platform-java — IoT 后台业务平台

通用 IoT 平台的**后台业务平台**：设备管理、上行数据接入与持久化、规则/告警、对外 REST API，内置业务协议编解码（原独立 `dtm` 模块已合并进来），直接与 `ProxyTcp` 经 RabbitMQ 完成上下行。

> 设计基线见文档仓 [`12_design/platform_java/design.md`](https://github.com/johnwei2006/iot-platform-docs/blob/main/12_design/platform_java/design.md) 与 [`12_design/api-design.md`](https://github.com/johnwei2006/iot-platform-docs/blob/main/12_design/api-design.md)。

## 功能

- **设备管理**：注册、查询、状态维护（MySQL `iot_gateway`；上报信息在 `iot_gateway_info`，配置在 `iot_gateway_config`）。
- **上行接入**：直接消费 `proxy.uplink`（ProxyTcp 上行），进程内解码 `serviceData`，持久化 `iot_data_record`，刷新设备在线状态。
- **业务转换**：上行按 `serviceType` 分派给协议 service（`service/{gateway,node,device,task}` 下 37 个 `*ProtocolService`），实现传感器配置元数据、实时读数、网关/节点/设备/任务上报处理。
- **时序归档**：`0X18 GATEWAY_SENSOR_DATA_REPORT` 的多通道读数写入 TDengine 超级表 `sensordata`，按 `sensordata_{sensorcode}` 分表。
- **实时状态**：上行旁路把「在线状态 + 最新业务数据」写入 Redis（String JSON + TTL），提供只读 REST 查询。
- **规则/告警**：简单规则示例（serviceType=99 生成 ERROR 告警），可扩展。
- **下行指令**：`POST /api/devices/{id}/downlink` → 按 `serviceType` 路由到协议 service → 进程内编码后发布到 `proxy.downlink`（ProxyTcp 透传至网关）。
- **鉴权**：不本地签发/校验令牌；`JwtFilter` 调用独立 auth-service 的 `/api/auth/verify` 远程验签，认证服务统一负责签名、过期、黑名单与 tokenVersion。

## 技术栈

- Spring Boot 3.3.5（与 `ProxyTcp` 对齐，Java 17；2026-11 由 Boot 2.1.6 / Java 8 迁移）
- Spring AMQP（RabbitMQ）、MySQL 8 + MyBatis-Plus 3.5.7（设备/数据记录/告警）、Spring Data Redis（Lettuce，配置键 `spring.data.redis.*`）、Actuator
- TDengine（原生 JDBC `taos-jdbcdriver` 3.2.11 + 手工 `JdbcTemplate`，仅用于传感器时序数据；与 MySQL 数据源隔离）
- 表结构由 `db/changelog` 的 Liquibase 在启动时自动维护（`sql/platform-mysql.sql` 仅作参考）；历史 MongoDB 数据用 `scripts/mongo-to-mysql` 迁移
- jjwt 0.12.6（本地验签）、JUnit 5

## 主要接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 兼容代理：转发到 auth-service 登录（白名单） |
| POST | `/api/auth/refresh` | 兼容代理：转发到 auth-service 刷新令牌（白名单） |
| POST | `/api/auth/logout` | 兼容代理：转发到 auth-service 登出（白名单） |
| GET | `/api/gateway` | 网关列表 |
| GET | `/api/devices/realtime` | 实时状态列表（TTL 内在线的设备） |
| GET | `/api/devices/realtime/{deviceId}` | 单设备实时状态，无 key 返回业务码 404 |
| GET/PUT/DELETE | `/api/gateway/{id}` | 网关详情/更新/删除 |
| POST | `/api/devices/{id}/downlink` | 下发下行指令 |
| GET | `/api/data?deviceId=` | 设备数据查询 |
| GET | `/api/data/latest?deviceId=` | 最新数据 |
| GET | `/api/alarms?status=` | 告警列表 |
| POST | `/api/alarms/{id}/resolve` | 处理告警 |
| GET | `/health`, `/actuator/health` | 健康检查 |

所有受保护接口需在请求头携带 `Authorization: Bearer <token>`。

### 鉴权链路

`security/JwtFilter`（白名单：`/api/auth/**`、`/health`、`/actuator/**`、`/error`、`/favicon.ico`）从请求头取出 Bearer token，调用 `security/AuthServiceClient` 向 auth-service 的 `/api/auth/verify` 发起远程验签。验签通过后写入 request 属性 `subject`、`clientId`、`roles`、`tokenVersion`；令牌无效返回 401，认证服务不可达或返回 5xx 返回 503（均 fail-closed，不放行）。本模块不再持有 JWT 密钥、不再读写本地用户密码，原先的 `JwtUtil` 与本地 `User`/`UserRepository`/种子管理员账号已移除。

| 配置项 | 环境变量 | 默认值 |
| --- | --- | --- |
| `app.auth-service.base-url` | `AUTH_SERVICE_BASE_URL` | `http://localhost:8083` |
| `app.auth-service.verify-path` | `AUTH_SERVICE_VERIFY_PATH` | `/api/auth/verify` |
| `app.auth-service.connect-timeout-ms` | `AUTH_SERVICE_CONNECT_TIMEOUT_MS` | `2000` |
| `app.auth-service.read-timeout-ms` | `AUTH_SERVICE_READ_TIMEOUT_MS` | `2000` |

## 处理分层

### 上行接收链路

上行链路按职责拆为四层，处理器集中在 `service/handler/` 包（与下行的 `service/downlink/` 对称）。新增处理步骤只需注册一个 `UplinkHandler` Bean，无需标注 `@Order`，也无需改动监听与编排代码：

| 层 | 组件 | 职责 | 失败语义 |
| --- | --- | --- | --- |
| MQ 接入 | `mq/ProxyUplinkConsumer` | 唯一 `@RabbitListener`（`proxy.uplink`，手动 ACK）：把任务提交到 `uplinkWorkerExecutor` 线程池，`codec/service/UplinkDecodeService` 进程内解码后交给并行处理链 | 成功 ack；提交失败 / 超时 requeue；解码拒绝或处理链失败 nack 不重入队 → `iot.dlq` |
| 队列处理 | `mq/UplinkProcessingService` | 并行执行处理器，统一记录步骤、耗时与失败位置；不保证顺序 | 由处理器的 `critical()` 决定；critical 失败等待全部 handler 结束后抛错 |
| 上行处理器（主链路） | `service/handler/`：`DataRecordPersistHandler`、`GatewayOnlineHandler`、`AlarmRuleHandler` | MySQL 记录、设备 ONLINE 刷新、serviceType=99 告警 | `critical=true`：失败在所有 handler 结束后抛异常 |
| 上行处理器（旁路） | `service/handler/`：`BusinessDispatcherHandler`、`RealtimeStatusHandler`、`ConditionRuleEvaluateHandler`、`ThresholdAlarmHandler` | 业务分派 → `service/{gateway,node,device,task}` 下的 37 个协议 service；Redis 实时状态、规则评估、阈值告警 | `critical=false`：失败只告警降级，消息仍 ACK |

队列层集中在 `mq/` 与 `codec/` 包：`mq/ProxyUplinkConsumer` 负责接入边界（手动 ACK + `uplinkWorkerExecutor` 线程池 + `codec/service/UplinkDecodeService` 进程内解码），`mq/UplinkProcessingService` 负责队列处理编排，并通过独立的 `uplinkHandlerExecutor` 并行执行各 handler；协议 schema、字段编解码与设备画像在 `codec/protocol`、`codec/profile`。协议级业务集中在 `service/{gateway,node,device,task}` 的 `*ProtocolService`，由 `BusinessDispatcherHandler` 按 `serviceType` 调用；横切处理器集中在 `service/handler/`。`service/converter/` 保留扩展点、结果类型和字段读取辅助，`timeseries/`、`realtime/` 分别是时序写入、缓存存储层，由协议 service 委托，不反向依赖 MQ 层。`service/DataIngestionService` 保留为 deprecated 兼容入口，仅反序列化后委托编排服务，后续版本将移除。

### 下行发送链路

下行按同样的分层规则拆分；区别是同步发送链路，没有旁路，任一步骤失败都会抛异常：

| 层 | 组件 | 职责 | 失败语义 |
| --- | --- | --- | --- |
| REST 接入 | `controller/DownlinkController` | 绑定路径参数 `deviceId`、解析 `DownlinkMessage`，按 `serviceType` 路由到协议 service；未知类型返回 400 | 由 Spring MVC 转换为 4xx |
| 编排 | `service/DownlinkService` | 按 `@Order` 执行处理器，统一记录步骤、耗时与失败位置 | 任一步骤失败抛异常，转换为 5xx |
| 下行处理器 | `DownlinkValidationHandler`(1)、`DownlinkNormalizationHandler`(2)、`ProxyDownlinkPublisher`(3) | deviceId 校验、空载荷规范化、`codec/service/DownlinkEncodeService` 进程内编码后发布到 `proxy.downlink`（等待 broker confirm） | 全部为必须成功步骤，失败中止后续；发布失败先进 `iot.dlq` 再抛异常 |

下行处理链集中在 `service/downlink/` 包。`DownlinkController` 通过 `ProtocolDownlinkServiceRegistry` 找到对应的 `*ProtocolService`，调用其 `process(DownlinkMessage)` 并把 `ProcessResult` 放入响应 `data`；协议 service 内部再调用 `DownlinkService.send()`；编码、发布与失败处理仍在既有下行管线中。

### 网关配置与任务入口

`controller/GatewayConfigController`（`/api/gateway-config`）承载配置记录、14 个下行配置协议和本地任务管理；`GatewayManageController` 只保留节点、上报、信息、命令日志和重启。所有发送端点复用 `GatewayConfigDownlinkService`，保留命令日志与 `requestId` 幂等。配置记录用 `GET/POST /configs`，任务 CRUD 用 `GET/POST /tasks` 与 `DELETE /tasks/{id}`。

| 路径 | 协议 | serviceType |
| --- | --- | --- |
| `POST /query` | GATEWAY_CONFIG_QUERY | 7 |
| `POST /radio` | GATEWAY_CONFIG | 9 |
| `POST /node/query` | GATEWAY_CONFIG_NODE_QUERY | 11 |
| `POST /node` | GATEWAY_CONFIG_NODE | 13 |
| `POST /sensor/query` | GATEWAY_CONFIG_SENSOR_QUERY | 15 |
| `POST /sensor` | GATEWAY_CONFIG_SENSOR | 17 |
| `POST /device/query` | GATEWAY_CONFIG_DEVICE_QUERY | 19 |
| `POST /device` | GATEWAY_CONFIG_DEVICE | 21 |
| `POST /sensor-data-upload-notice` | GATEWAY_SENSOR_DATA_UPLOAD_NOTICE | 23 |
| `POST /device-control` | GATEWAY_DEVICE_CONTROL | 25 |
| `POST /device-control/batch` | GATEWAY_DEVICE_CONTROL_BATCH | 27 |
| `POST /task/query` | GATEWAY_CONFIG_TASK_QUERY | 33 |
| `POST /task` | GATEWAY_CONFIG_TASK | 35 |
| `POST /tasks/deploy` | GATEWAY_CONFIG_TASK_LIST | 37 |

## 构建与运行

```bash
mvn clean package
java -jar target/platform-java-0.0.1-SNAPSHOT.jar
# 或开发运行
mvn spring-boot:run
```

- 端口：`8081`。
- 依赖中间件：`MongoDB`（`MONGO_URI`）、`RabbitMQ`（`RABBITMQ_*`）、`auth-service`（`AUTH_SERVICE_BASE_URL`，鉴权必需）、时序库（`TDENGINE_*`，可选）、缓存（`REDIS_*`，可选）。

## 传感器时序数据（TDengine）

### 分派与转换

上行由 `mq/ProxyUplinkConsumer` 接入并进程内解码，`UplinkProcessingService` 并行执行各 `UplinkHandler`，不保证顺序。`BusinessDispatcherHandler` 按 `serviceType` 唯一映射到一个协议 service，直接返回其 `ProcessResult`，不再聚合多个 service 结果：

| serviceType | 协议 | 协议 service | 行为 |
| --- | --- | --- | --- |
| `0X06`(6) | GATEWAY_INFO_REPORT | `GatewayInfoReportProtocolService` | 快照 + `iot_gateway_info` 历史 + 命令反馈 |
| `0X08`(8) | GATEWAY_CONFIG_REPORT | `GatewayConfigReportProtocolService` | 确认待下发配置并记录快照 |
| `0X10`(16) | GATEWAY_CONFIG_SENSOR_REPORT | `SensorConfigReportProtocolService` | 登记 `(stationcode, nodecode, channel) -> (sensorCode, sensorType)` |
| `0X18`(24) | GATEWAY_SENSOR_DATA_REPORT | `SensorDataReportProtocolService` | 按注册表/数据库补全元数据，生成多通道读数并写入 TDengine；未命中仅临时兜底，不缓存 |
| `0X1A`(26) | GATEWAY_DEVICE_CONTROL_RESPONSE | `DeviceControlResponseProtocolService` | 迁移控制记录状态 |
| `0X26`(38) | GATEWAY_CONFIG_TASK_LIST_RESPONSE | `TaskListResponseProtocolService` | 回写网关任务部署状态 |
| 其他 | — | 对应 `*ProtocolService` | 快照/命令反馈，或空报文协议只记录日志 |

新增协议只需创建实现 `UplinkProtocolService` 的 Spring Bean，分派器无需改动；同一个 `serviceType` 注册多个 service 会在构造分派器时失败。`decodeStatus` 非 `OK` 的消息直接跳过；是否需要 `serviceDataDecoded` 由各协议 service 自己判断，因此 1/4/96 等空报文协议也会被分派到自己的 service。`AlarmRuleHandler` 仍保留 legacy `serviceType=99` 告警语义；当前 schema 中 `0X63`(99) 是网关远程重启，两者同码，后续需确认是否改为独立告警码。

### 表结构

```sql
CREATE STABLE IF NOT EXISTS iot.sensordata
  (ts TIMESTAMP, sensorvalue DOUBLE)
  TAGS (sensortype NCHAR(64), stationcode NCHAR(64), nodecode NCHAR(64),
        sensorcode NCHAR(64), unit NCHAR(64));

CREATE TABLE IF NOT EXISTS iot.sensordata_{sensorcode}
  USING iot.sensordata TAGS (...);
```

- 普通列只有 `ts`、`sensorvalue`；其余 5 个业务维度为 TAGS。子表名 `sensordata_{sensorcode}`，`sensorcode` 只保留字母数字下划线并限长。
- `stationcode` 取上行信封 `deviceId`（原始需求中的 `gatewaycode` 为旧称，标签名集中在 `TdEngineWriter` 常量中定义）。
- `nodecode` 取 `serviceDataDecoded.nodeId`，缺失时回退信封 `nodeId`。
- `sensortype` / `sensorcode` 来自 `0X10/0X11` 配置报文按 channel 关联；未命中时 `sensorcode` 用 `CH{channel}` 兜底并汇总告警，不丢数据。
- `unit` 由 `tdengine.unit-by-sensor-type` 按 sensorType 映射，未配置为空串。
- `ts` 优先 `collectTime`（time6，两位年份按 2000+ 处理），否则上行 `timestamp`，再否则服务当前时间；`channelResult != 0` 的无效读数跳过。
- 首次写入时幂等建库、建超级表；每个子表建一次后缓存，TAGS 以首次建表时的元数据为准。

### 配置

连接参数已直接写入 `application.yml` 的 `tdengine.*`，IDE/命令行直接启动即可连接远程实例；同名环境变量仍可覆盖默认值。

| `application.yml` 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `tdengine.enabled` | `true` | 置 `false` 完全跳过时序库写入 |
| `tdengine.host` / `tdengine.port` | `47.104.160.158` / `6041` | REST JDBC 地址 |
| `tdengine.rest` | `true` | `true` 使用 REST JDBC（`jdbc:TAOS-RS`，驱动 `RestfulDriver`）；`false` 使用原生 JDBC 6030 |
| `tdengine.username` / `tdengine.password` | `kebai` / `Caipos010` | 连接凭据（明文写在配置文件中，生产建议改用环境变量/密钥管理） |
| `tdengine.database` | `iot` | 库名 |
| `tdengine.stable` | `sensordata` | 超级表名 |
| `tdengine.unit-by-sensor-type` | 见 `application.yml` | sensorType -> 单位映射示例 |

可用同名环境变量 `TDENGINE_ENABLED` / `TDENGINE_HOST` / `TDENGINE_PORT` / `TDENGINE_REST` / `TDENGINE_USER` / `TDENGINE_PASSWORD` / `TDENGINE_DATABASE` 覆盖上述默认值。

默认 `enabled=true` 但采用**懒连接**：启动时不会建连，因此未部署 TDengine 时应用与单元测试仍可正常启动。写入失败（含连接不可用、DDL/INSERT 异常）只在分派旁路内做限频告警并累计 `totalWritten/totalFailed`，**不抛出、不触发 RabbitMQ 重试或死信**；MongoDB 写入仍保持原有语义。

> REST 模式（`TDENGINE_REST=true`）下，`jdbc:TAOS-RS` 驱动在获取连接时会先执行 `use <database>`，因此**首次接入需预先创建数据库**（例如 `CREATE DATABASE IF NOT EXISTS iot`），否则连接会因 `Invalid database name` 失败；原生模式无此限制。建库后应用内的 `CREATE STABLE IF NOT EXISTS` 会继续幂等完成超级表与子表创建。

## 设备实时状态（Redis）

### 写入链路

`UplinkProcessingService` 并行执行主链路处理器（MySQL 记录、设备在线、告警）与旁路处理器：`BusinessDispatcherHandler`（在 handler 内按 `serviceType` 分派业务转换 / TDengine）和 `RealtimeStatusHandler`（委托 `GatewayRealtimeStatusService` 更新 Redis 实时状态）。每收到一条上行就刷新一次状态，因此 key 的 TTL 就是「最近活跃窗口」：TTL 内存在即 `ONLINE`，过期后 key 自动消失，查询方视为 `OFFLINE`，无需定时扫描或显式下线。

Redis 采用一个设备一个 String key：`<prefix><deviceId>`，值为 `DeviceRealtimeStatus` 的 JSON：

| 字段 | 说明 |
| --- | --- |
| `deviceId` / `nodeId` / `status` | 设备标识与 `ONLINE` 状态；`nodeId` 优先取 `serviceDataDecoded.nodeId` |
| `lastSeen` / `updatedAt` / `ttlSeconds` | 平台接收时间（epoch millis）与写入时使用的 TTL |
| `serviceType` / `protocolName` / `transactionType` / `decodeStatus` / `eventId` / `deviceTimestamp` | 最近一条上行的信封信息 |
| `latestBusinessData` | 最近一次 `serviceDataDecoded` 的全量结构化业务数据 |
| `sensors` | 最近一次有效通道读数摘要（过滤 channel 缺失、`channelResult != 0`、NaN/Inf） |
| `truncated` | 是否因超过字节上限被裁剪 |

`sensors` 摘要直接来自解码后的 `sensors` 数组，不查传感器配置元数据；`sensorCode` / `sensorType` / `unit` 仅在报文本身携带时填充，完整元数据关联以 TDengine 子表为准。

### 读接口与枚举

- `GET /api/devices/realtime`：用 **SCAN**（非 `KEYS`）枚举 `<prefix>*` 后批量取值；单条坏 JSON 跳过，最多返回 `realtime.max-list-size` 条。静态路径 `/realtime` 比 `DeviceController` 的 `/{id}` 更具体，由 Spring MVC 优先匹配（有 MockMvc 单测覆盖）。
- `GET /api/devices/realtime/{deviceId}`：读取单个 key，不存在时返回业务码 `404`。
- 两个接口都不在 `JwtFilter` 白名单内，需要 `Authorization: Bearer <token>`。

### 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `REDIS_ENABLED` | `true` | 置 `false` 完全跳过状态写入与读取 |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis 地址 |
| `REDIS_PASSWORD` | 空 | 连接口令，不写日志 |
| `REDIS_DATABASE` / `REDIS_TIMEOUT` | `0` / `2000` | 库编号与超时（ms） |
| `REDIS_TTL_SECONDS` | `120` | 状态 key TTL，应大于设备上行周期 |
| `REDIS_KEY_PREFIX` | `device:status:` | key 前缀 |
| `REDIS_MAX_JSON_BYTES` | `8192` | 单条状态 JSON 上限；超出时按 `latestBusinessData` → `sensors` → 最小在线骨架逐级裁剪 |
| `REDIS_SCAN_COUNT` / `REDIS_MAX_LIST_SIZE` | `200` / `1000` | SCAN 每批数量与列表返回上限（对应 `realtime.scan-count` / `realtime.max-list-size`） |

### 错误隔离

Lettuce 为懒连接，未部署 Redis 时应用与单元测试仍可启动。所有 Redis 读写异常都在 `RedisDeviceStatusStore` 内限频告警并降级，并由 `DeviceRealtimeStatusService` 二次兜底：写失败只丢缓存，读失败返回空列表 / `404`，**不影响 Mongo 写入、设备在线刷新、告警、业务转换和 RabbitMQ ACK**。

## 与网关/传输的契约

- 上行：设备 → ProxyTcp → `proxy.uplink` → platform_java（`mq/ProxyUplinkConsumer` 手动 ACK 接入 → `uplinkWorkerExecutor` 线程池内 `UplinkDecodeService` 解码 → `UplinkProcessingService.process()` 进程内处理链，**不再经过第二次 MQ 中转**）。
  队列报文为 JSON：`UplinkMessage`，即网关 `ServiceRequest` 信封，字段对齐：deviceId/nodeId/serviceType/serviceVersion/serviceDataProtocolVersion/serviceDataEncoding/serviceData(原始字节 base64)/serviceEncryption。
- 下行：后台 `DownlinkService` → `service/downlink/ProxyDownlinkPublisher`（`DownlinkEncodeService` 进程内编码 → `codec/mq/ConfirmMessagePublisher` 等待 confirm）→ `proxy.downlink` → ProxyTcp（JSON：`DownlinkMessage`，对齐网关 `ServiceRequest`；`serviceData` 为编码后的 base64，不含任何扩展字段）。
- 两个队列（`proxy.uplink` / `proxy.downlink`）由 platform_java 的 `config/RabbitConfig` 声明（durable + 死信 `iot.dlx` / `iot.dlq`），参数与 ProxyTcp 侧保持一致；原 `platform.uplink` / `platform.downlink` 队列已废弃，broker 上的残留可手动删除。

## 协议编解码（原 dtm 模块）

原独立部署的 `dtm`（协议解码/编码服务，端口 8082）已整体合并进本服务 `codec/` 包，上下行各减少一次 MQ 通信：

| 组件 | 说明 |
| --- | --- |
| `codec/protocol` | 37 个 serviceType 的声明式 schema（`src/main/resources/protocol-schemas.json`）、`ServiceType`、`ProtocolRegistry`（启动校验）、`BinaryReader/Writer`、`encoder/*` |
| `codec/profile` | 设备画像（`DeviceProfile` + `DeviceProfileCache`），区分「未携带」与 0 |
| `codec/service/UplinkDecodeService` | 上行 base64 → 结构化字段；`decodeStatus`：`OK` / `EMPTY` / `UNSUPPORTED` / `FAILED` |
| `codec/service/DownlinkEncodeService` | 结构化字段 → base64，返回副本不改入参 |
| `codec/mq/AckConsumerSupport` | 手动 ACK 语义：成功 ack；提交失败 / 中断 / 超时 requeue；处理异常 nack 不重入队 |
| `codec/mq/ConfirmMessagePublisher` | 下行发布等待 broker confirm（`publisher-confirm-type: correlated`），nack / 超时 / 不可路由均抛异常 |
| `codec/config/ExecutorConfig` | `uplinkWorkerExecutor` 线程池，线程名前缀 `uplink-worker-`；`uplinkHandlerExecutor` 线程池，线程名前缀 `uplink-handler-` |

失败语义与合并前一致：解码失败按 `fail-open` 透传原报文（`decodeStatus=FAILED`），`fail-open=false` 时拒绝进 `iot.dlq`；下行编码 / 发布失败先进 `iot.dlq` 再抛异常。

| `application.yml` 配置项 | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `app.codec.enabled` | `CODEC_ENABLED` | `true` | `false` 回退为纯字节透传 |
| `app.codec.fail-open` | `CODEC_FAIL_OPEN` | `true` | 解码失败仍继续处理原报文；`false` 时拒绝进死信 |
| `app.codec.worker.core-size` / `max-size` / `queue-capacity` | `CODEC_WORKER_CORE` / `CODEC_WORKER_MAX` / `CODEC_WORKER_QUEUE` | `8` / `32` / `1024` | 外层上行 worker 线程池 |
| `app.codec.worker.await-timeout-ms` | `CODEC_WORKER_AWAIT_TIMEOUT_MS` | `60000` | 外层 worker 超时 requeue（可能重复处理） |
| `app.codec.worker.handler-core-size` / `handler-max-size` / `handler-queue-capacity` | `CODEC_HANDLER_CORE` / `CODEC_HANDLER_MAX` / `CODEC_HANDLER_QUEUE` | `8` / `32` / `1024` | 上行 handler 并行线程池（与外层 worker 隔离） |
| `app.codec.worker.handler-await-timeout-ms` | `CODEC_HANDLER_AWAIT_TIMEOUT_MS` | `30000` | 等待所有 handler 结束的上限，超时进死信 |
| `app.codec.worker.confirm-timeout-ms` | `CODEC_CONFIRM_TIMEOUT_MS` | `10000` | 下行发布等待 confirm 的上限 |
| `app.codec.worker.profile-cache-max` | `CODEC_PROFILE_CACHE_MAX` | `10000` | 设备画像缓存上限 |
| `spring.rabbitmq.listener.simple.prefetch` / `concurrency` / `max-concurrency` | `UPLINK_PREFETCH` / `UPLINK_CONCURRENCY` / `UPLINK_MAX_CONCURRENCY` | `32` / `8` / `32` | `proxy.uplink` 消费者 |

协议字段、端序与固件差异见 [docs/protocol-mapping.md](docs/protocol-mapping.md)；本机联调步骤见 [docs/local-integration.md](docs/local-integration.md)。
