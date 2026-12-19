# third_party 第三方厂商设备对接方案

> 状态：M1 已完成（未部署）；M2/M3 设计定稿 2026-12-19，基于及时雨滴灌与慧尔水肥机两家真实接口文档。
> 目标目录：仓库根 `third_party/`，与 auth/admin/platform_java/dtm/ProxyTcp 平级的独立 Maven/Spring Boot 模块（9004，部署 158）。

## 1. 目标与范围

把第三方厂商的传感器/控制设备统一接入平台现有数据模型：前端页面、TDengine、告警引擎、控制日志与在线离线逻辑全部复用，前端零改动。已对接/参考的两种真实形态：

| 厂商 | 形态 | 数据入口 | 控制出口 | 鉴权 |
|---|---|---|---|---|
| 及时雨滴灌（api.jsyzhineng.com:9005，测试账号 openapi/ao1234；companyId=102/landId=186/userId=299） | REST **PULL+OUT** | 定时拉取设备列表与运行状态（阀门/施肥机/首部控制器/气象站/虫情/孢子 6 类） | 阀门控制(angleKey/rate)、施肥机控制(controlType/irrigateNo/controlValve)、首部/虫情/孢子控制 | 登录换 Bearer token（`Authorization: Bearer`） |
| 慧尔水肥机/电动阀（测试 121.43.154.227:9999，账号 kebai/Huier@123） | REST **OUT+IN** | 厂商回调推送（deviceType=01 电动阀/02 施肥机，messageType=control/process） | 电动阀启停(valveSide/openAngle/action)、施肥机启停(fertNo/fertilizerSetting/fertSetTime/type) | 登录换 token（`X-Access-Token`）+ `X-Tenant-Id` |

M1 的 MQTT 透传通道保留（未来 MQTT 厂商直接复用），但两家真实厂商目前都不用 MQTT。厂商报文均**无 eventId**，反馈闭环走设备+通道对账。

不在范围：厂商固件升级/OTA；厂商 as MQTT client 反向接入我方 broker。

## 2. 已确认的架构决策

| 决策 | 结论 |
|---|---|
| 部署形态 | 独立服务 `third_party`（9004），与 platform_java 只经 RabbitMQ 交换业务数据；配置表只读直连 MySQL 139 |
| 设备建模 | **一厂商 = 一虚拟网关**（`iot_gateway.gateway_kind='THIRD_REST'`）；**一台厂商设备 = 一采集节点（挂全部传感器）+ 一控制节点（挂全部控制设备）**，全部复用现有 `iot_node/iot_sensor/iot_device_ctrl` 表 |
| 控制转换 | 混合：配置表模板（`iot_third_control_mapping`）为主，Java 适配器 SPI 兜底复杂语义 |
| 设备建档 | 自动发现 + 自动建档（及时雨拉列表、慧尔回调首次到达），人工仅审核/调整 |
| 密钥 | `*_enc` 字段 AES-256-GCM 落库，主密钥 `THIRD_PARTY_CRYPTO_KEY` 从 env 注入，轮换需重加密 |

> `iot_gateway` 已有整型 `gateway_type`（1-4G/2-工控/3-5G/4-其它）不动；来源标识用新增 `gateway_kind VARCHAR(16)`（`BUILTIN/THIRD_MQTT/THIRD_REST`）+ `vendor_code`。

## 3. 总体架构

```
及时雨 REST 拉取 ──┐
慧尔 webhook 回调 ─┤
MQTT 厂商 broker ──┤（预留/未来）
                   ▼
        third_party 服务（158:9004）
        ├─ TokenManager / VendorRestClient（登录、401 刷新）
        ├─ PullScheduler / JsyPullAdapter / HuierCallbackParser
        ├─ DeviceProvisioner（自动建虚拟网关/双节点/传感器/映射）
        ├─ PayloadConverter（metric mapping 驱动，scale/offset）
        ├─ RawLogWriter（Mongo third_raw_log，TTL 7d）
        └─ ThirdDownlinkConsumer（M3：模板执行器 + 适配器）
             │ ▲
  third.uplink│ │third.downlink        RabbitMQ(139, /iot_host)
             ▼ │
        platform_java（158:9002）
        ├─ ThirdPartyUplinkConsumer → 合成 0x18/0x1A → 既有 UplinkProcessingService
        │   └─ TDengine / markReport / Redis 快照 / 告警 / ControlLog / 上下线日志
        └─ ControlExecutionService：BUILTIN→proxy.downlink；THIRD_*→third.downlink
```

原则：第三方业务数据只经 `third.uplink` 一条路进平台；third_party 只写配置表以外的 Mongo 留痕，不写业务库/TDengine。

## 4. MQ 契约（iot.exchange，vhost /iot_host，durable + iot.dlx/iot.dlq）

### 4.1 third.uplink（third_party → platform_java）

```json
{
  "gatewayCode": "JSY001", "vendorCode": "JSY", "externalDeviceId": "F0001102",
  "eventType": "READING",              // READING | FEEDBACK | ONLINE | OFFLINE
  "ts": 1797577000000,
  "nodeCode": "JSY001_C1",             // 采集节点；网关级事件可空
  "readings": [{"channel": 1, "sensorCode": "s_JSY_F0001102_press1", "value": -0.05}],
  "feedback": {                        // FEEDBACK 时；厂商无 eventId 时可省略
    "eventId": 0, "deviceCode": "平台控制设备编码", "nodeCode": "JSY001_K1",
    "channel": 1, "channelResult": 1,  // 1=成功，对齐 0x1A
    "status": 1, "value": 100, "message": "vendor ok"
  }
}
```

platform_java `ThirdPartyUplinkConsumer` 合成内置协议报文后交给 `UplinkProcessingService.process`：
- READING → 合成 0x18（`serviceType=24`，decoded `sensors[{channel,channelResult:0,sensorValue}]`）；
- FEEDBACK → 合成 0x1A（`serviceType=26`），有 eventId 按事件匹配，**无 eventId 走既有 deviceId+nodeId+channel 查 PENDING 控制单回退**（`DeviceControlResponseProtocolService`）；
- ONLINE/OFFLINE → `GatewayOnlineLogService.record`（OFFLINE 联动网关状态），ONLINE 额外置网关 ONLINE/last_seen。

### 4.2 third.downlink（platform_java → third_party，M3）

```json
{
  "vendorCode": "JSY", "eventId": 123456, "gatewayCode": "JSY001",
  "nodeCode": "JSY001_K1", "deviceCode": "s_JSY_F0001102_valve", "externalDeviceId": "F0001102",
  "channel": 1, "action": "ON", "value": 100,
  "createdBy": "admin", "timeoutSeconds": 120
}
```

路由：`ControlExecutionService.resolveGatewayCode` 之后按 `gateway_kind`：`BUILTIN`→现有 `proxy.downlink`（不变）；`THIRD_*`→`ThirdDownlinkPublisher`。PENDING/TIMEOUT(120s)/状态机逻辑完全复用。

## 5. 数据模型（MySQL 5.6，utf8mb4，`third_party/sql/m2_init.sql` 幂等重建）

### 5.1 五张配置表

1. **iot_third_vendor**：`id, vendor_code(uniq), vendor_name, status, contact, remark, create_time, update_time, is_deleted`。
2. **iot_third_endpoint**：`vendor_code, channel_type(MQTT/REST), direction(PULL/PUSH/OUT/IN), status, gateway_code,`
   REST：`auth_type(NONE/API_KEY/BASIC/BEARER/HMAC/PASSWORD_LOGIN), login_path, tenant_id, username_enc, password_enc, extra_params(text, 账号级参数 JSON), rest_base_url, api_key_enc, secret_enc, rest_timeout_ms, poll_interval_seconds, webhook_token_enc, webhook_callback_path`；
   MQTT 列保留（`mqtt_broker_url/mqtt_username/mqtt_password_enc/mqtt_topics/mqtt_qos/mqtt_client_id_prefix/keepalive_seconds`）。
3. **iot_third_device_mapping**（设备级）：`vendor_code, gateway_code, external_device_id, device_category(VALVE/FERTIGATOR/HEAD/WEATHER/INSECT/SPOR/HUIER_VALVE/HUIER_FERT), collect_node_code, control_node_code, extra_params(text), status, remark, 时间戳, is_deleted`；唯一键 `(vendor_code, external_device_id)`。
4. **iot_third_metric_mapping**（指标级）：`vendor_code, external_device_id, external_metric(厂商字段名/类型码，如 press1/t/ph/instantFlow), data_kind(SENSOR/STATUS), sensor_code, channel, sensor_class_type, unit, scale, offset_value, status, 时间戳, is_deleted`；唯一键 `(vendor_code, external_device_id, external_metric)`。变换：`内置值 = 原始值 × scale + offset_value`。
5. **iot_third_control_mapping**（动作级）：`vendor_code, device_category, action(ON/OFF/STOP/LEVEL), http_path, body_template(text), success_condition, feedback_mode(SYNC_RESULT/VENDOR_CALLBACK/POLL_STATUS), extra_params(text), status, 时间戳, is_deleted`；唯一键 `(vendor_code, device_category, action)`。

模板占位符：`{externalId}` `{channel}` `{value}` `{value:默认值}` `{param:xxx}`（endpoint/device/control 的 extra_params 合并取值）。

示例：
- 及时雨阀门 ON：`/valveControl`，`{"landId":"{param:landId}","userId":"{param:userId}","deviceCode":"{externalId}","angleKey":1,"rate":"{value:100}"}`，feedback_mode=`POLL_STATUS`；
- 慧尔电动阀 ON：`/huier-module-electric/electric/electric/operate`，`{"id":"{externalId}","valveSide":"{channel}","openAngle":"{value:100}","action":"1","electricNo":"{externalId}"}`，feedback_mode=`VENDOR_CALLBACK`。

### 5.2 现有表扩展

- `iot_gateway`：`gateway_kind VARCHAR(16) DEFAULT 'BUILTIN'`、`vendor_code VARCHAR(32)`（M1 已建）；
- `iot_node/iot_sensor/iot_device_ctrl` 不加列：厂商外部标识只保存在映射表，节点按 `gateway_code` 归属虚拟网关；
- 自动建档规则：厂商设备 → `collect_node_code={gatewayCode}_C{seq}`（挂该设备全部传感器，channel 按默认指标集顺序分配）+ `control_node_code={gatewayCode}_K{seq}`（挂控制设备）。

### 5.3 原始报文留痕（Mongo 139 `proxy` 库）

集合 `third_raw_log`：`{vendorCode, gatewayCode, direction, topicOrUrl, payload(≤64KB), receivedAt, status, error}`，TTL 7 天，仅排障用。

## 6. REST 接入实现

### 6.1 PULL（及时雨）

- `TokenManager`：按 endpoint 缓存 token，登录响应带过期则用之，否则 TTL 保守过期；401 自动重新登录重试一次；
- `VendorRestClient`：`SimpleClientHttpRequestFactory` 设置 connect/read 超时，统一 JSON 序列化与错误日志；
- `PollScheduler`：按 `poll_interval_seconds` 对启用的 `direction=PULL` 接入点轮询：设备列表（2.2.2）+ 各类运行状态（2.2.3/2.2.11~2.2.15）→ `JsyPullAdapter` 解析 → 指标映射转换 → READING/ONLINE/OFFLINE 事件；
- 在线判定：`onlineStatus=online/offline` → 采集节点在线/离线；本轮拉取成功 → 网关 ONLINE，连续 3 次失败 → 网关 OFFLINE；
- `DeviceProvisioner`：新设备自动创建虚拟网关（首次）、双节点、按 `device_category` 默认指标集建传感器与 metric_mapping（人工再调整 class_type/scale/offset）。

### 6.2 IN（慧尔回调）

- `POST /thirdparty/webhook/{vendorCode}?token=xxx`（9004；Nginx 反代待配置）；
- 慧尔文档未定义签名 → URL token（`webhook_token_enc` 解密比对）+ 可选 IP 白名单；错误 token → 403 + Mongo 留痕；
- `HuierCallbackParser`：`messageType=control` → 设备状态/在线 → FEEDBACK 对账 + ONLINE；`messageType=process` → 瞬时流量/压力/累计量/报警位 → READING；`deviceType=01/02` 区分电动阀/施肥机；
- 首次收到未知 `deviceNo` → 自动建档（同 6.1）。

### 6.3 凭证

`*_enc` 字段 AES-256-GCM（`CryptoService`，主密钥 env 注入）；`auth_type=PASSWORD_LOGIN` 时用户名/密码解密后登录换 token；出向兼容 API_KEY/BASIC/BEARER/HMAC。

## 7. MQTT 接入（M1 实现保留）

Paho 客户端按 endpoint 建立连接（CleanSession=false + automaticReconnect），订阅 topics，JSON 透传 payload 结构：

```json
{"ts":1797577000000,"devices":[{"externalId":"ext-01","channel":1,
  "values":[{"typeCode":"TEMP_A","value":25.6}]}]}
```

topic `third/{gatewayCode}/data`。M2 后 MQTT 通道也要适配「双节点」建模（采集节点挂传感器、控制节点挂控制设备）；本期不部署 MQTT broker。

## 8. 控制下行闭环（M3 时序）

```
前端控制页 → ControlCommandController / ControlExecutionService（落 PENDING）
  → gateway_kind=THIRD_* → ThirdDownlinkPublisher → MQ third.downlink
  → third_party ThirdDownlinkConsumer → VendorAdapterRegistry
       ├─ 默认 TemplateControlExecutor：查 control_mapping 模板 + 渲染 + HTTP 调用
       └─ 兜底适配器：HuierAdapter / JsyAdapter（模板覆盖不了的语义）
  → 厂商执行结果：
       SYNC_RESULT      → 同步判定 success_condition → FEEDBACK
       VENDOR_CALLBACK  → 等慧尔回调 control 消息 → FEEDBACK（M2 已有链路）
       POLL_STATUS      → 轮询及时雨运行状态 → FEEDBACK
  → third.uplink FEEDBACK → 合成 0x1A → ControlLog SUCCESS/FAILED
  → 120s 未回报 → ControlLogStateMachine TIMEOUT（不变）
```

## 9. third_party 模块结构

```
third_party/
├── DESIGN.md / pom.xml / sql/m1_init.sql / sql/m2_init.sql
└── src/main/java/com/iot/thirdparty/
    ├── ThirdPartyApplication.java, config/（属性、MapperScan、Scheduling）
    ├── crypto/CryptoService.java
    ├── model/ + mapper/（5 张配置表只读）
    ├── mq/ThirdUplinkPublisher.java, ThirdDownlinkConsumer.java, ThirdUplinkMessage.java
    ├── mqtt/VendorMqttClientManager.java（M1 保留）
    ├── rest/TokenManager.java, VendorRestClient.java, PullScheduler.java, JsyPullAdapter.java
    ├── webhook/WebhookController.java, HuierCallbackParser.java
    ├── convert/PayloadConverter.java（metric_mapping 驱动）
    ├── provision/DeviceProvisioner.java（自动建档）
    ├── persist/RawLogWriter.java（Mongo 留痕）
    └── spi/VendorAdapter.java + VendorAdapterRegistry.java（模板兜底适配器）
```

SPI：`VendorAdapter`（`buildControlRequest(cmd)` / `parseFeedback(resp)` / `parsePayload(raw)`），默认模板实现；新厂商优先配置表解决，解决不了才写类。

## 10. 在线/离线与数据权限

- 在线：READING/FEEDBACK 到达即 `markReport`（与内置 0x18 一致）；厂商 `onlineStatus/runStatus` 显式 OFFLINE 事件更快；
- 离线：`DeviceOfflineScanService` 按 `iot_node.last_report_time` 超时(300s)+级联控制设备照常生效；REST 厂商连续拉取失败额外置网关 OFFLINE；
- 数据权限：虚拟网关照常分配 `org_code`；厂商/映射维护是平台级配置，写接口 `@RequireRoles({"ADMIN"})`（实际只有 SUPER_ADMIN 命中）。

## 11. 前端与权限（后续）

「第三方对接」菜单（厂商/接入点/设备映射/指标映射/控制映射 5 页，超管）；第三方设备在现有设备/传感器/控制设备页正常展示；权限点 `thirdparty:*` 走 `@RequirePerm`，菜单由机构产品分配下发。

## 12. 配置项（application.yml）

```yaml
server.port: 9004
thirdparty:
  mq: {exchange: iot.exchange, uplink-routing-key: third.uplink, downlink-queue: third.downlink}
  crypto-key: ${THIRD_PARTY_CRYPTO_KEY:}    # 必填
  mqtt: {reconnect-delay-seconds: 10}
  heartbeat-interval-seconds: 60           # 仅 MQTT 心跳
  webhook: {timestamp-tolerance-seconds: 300}
  rawlog: {mongo-uri: ${THIRDPARTY_MONGO_URI:mongodb://120.26.254.139:27017/proxy}, ttl-days: 7}
spring.rabbitmq.* / spring.datasource.*    # env 覆盖（复用 158 deploy.env 的 RABBITMQ_*/MYSQL_*）
```

## 13. 分期实施计划

| 期 | 内容 | 验收 |
|---|---|---|
| M1（代码完成，未部署） | 建表 + CRUD + MQTT 透传 + third.uplink 消费者 + 在线离线打通 | mosquitto 模拟推数 → TDengine/前端出数、在线正确、停推超时离线 |
| M2（本次重构） | 5 表重构 + REST PULL（及时雨）+ webhook IN（慧尔）+ token 管理 + 自动建档 + metric 转换 + Mongo 留痕 | 及时雨测试环境拉取出数；慧尔模拟回调出数；错误 token 403 且留痕 |
| M3 | 控制下行路由 + 模板执行器 + 适配器兜底 + 三类反馈对账 | 前端下发 → PENDING → SUCCESS/FAILED/TIMEOUT 三态验证 |
| M4 | 告警联动、指标监控、限流压测 | 阈值告警对第三方读数生效；100 点 5s 上报无积压 |

## 14. 风险与待定项

1. 158 jar 消失原因未查明（另一活跃 root 会话 + 阿里云安骑士），恢复部署前须确认；
2. 慧尔回调无签名规范：URL token + IP 白名单，联调确认能否加签；
3. 及时雨账号级参数（companyId/landId/userId）放 endpoint.extra_params；测试账号有效期需厂商确认；
4. 控制模板占位符语法与按 device_category 的默认指标集在 M2 实现时定稿；
5. 5.6 索引键长 767B：device_id varchar(80)、metric varchar(64)；
6. webhook 公网可达需在 139 nginx 增加 `/thirdparty/` 反代并评估 IP 放行；
7. 密钥轮换需重加密所有 `*_enc` 字段（运维手册）。
