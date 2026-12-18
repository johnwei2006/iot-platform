# platform_java 与 ProxyTcp 本机端到端联调

本手册描述 `ProxyTcp → platform_java` 上行、`platform_java → ProxyTcp` 下行在本机跑通的步骤。
> 2026-11 起原独立的 `dtm` 编解码服务已合并进 `platform_java` 的 `codec/` 包：platform_java 直接消费 `proxy.uplink`、
> 直接发布 `proxy.downlink`，上下行各少一跳 MQ，不再有 `platform.uplink` / `platform.downlink` 两个队列。

协议字段与端序依据见 [protocol-mapping.md](protocol-mapping.md)。

## 1. 前置条件

| 组件 | 说明 |
|---|---|
| JDK | **必须 17**（本机 `E:\JAVAJDK\jdk-17.0.10`）。系统默认 `JAVA_HOME` 若是 JDK 25，测试会因 ByteBuddy 不支持而全部报 `Could not modify all classes`，与代码无关 |
| Maven | 3.6.3+，PATH 中的 `mvn`（本机 `E:\MAVEN_HOME\apache-maven-3.9.8`） |
| RabbitMQ | 两端默认都连 `kebaimaster1.chinanorth2.cloudapp.cn:5673`、vhost `/iot_host`（见下表覆盖方式），管理页需启用 `rabbitmq_management` |
| MySQL | platform_java 业务主库（`MYSQL_*`），表结构由 Liquibase 维护（`LIQUIBASE_ENABLED`） |
| Redis / TDengine | 可选，均为懒连接，不可用时只告警、不影响启动与上行 ACK |
| auth-service | 调用下行 REST 接口需要 Bearer token（`AUTH_SERVICE_BASE_URL`，默认 `http://localhost:8083`） |

## 2. 统一 broker 与 vhost（关键）

两端必须连**同一个 RabbitMQ 实例 + 同一个 vhost**，否则 `iot.exchange` 与两个队列互不可见。

| 应用 | 配置文件 | 默认 vhost | 覆盖方式 |
|---|---|---|---|
| ProxyTcp | `ProxyTcp/src/main/resources/application.yml` | `${MQ_VHOST:/iot_host}` | `--mq_server_vhost=/` 或环境变量 `MQ_VHOST`，其余 `mq_server_*` 同名参数 |
| platform_java | `platform_java/src/main/resources/application.yml` | `${RABBITMQ_VHOST:/iot_host}` | `--spring.rabbitmq.virtual-host=/` 或环境变量 `RABBITMQ_VHOST`（`RABBITMQ_HOST/PORT/USERNAME/PASSWORD` 同理） |

两端默认值已一致，通常无需覆盖。本机自建 broker 时把两边的 host/port/账号/vhost 一起改成本地的即可。

## 3. 构建与启动

> 如果本机已有旧 jar 在运行，先停掉再打包（Windows 会锁定 jar 文件）。
> platform_java 务必 `clean`：IDE 会向 `target/classes` 写入带编译问题的 class，掩盖 Maven 增量编译错误。

```powershell
$env:JAVA_HOME = 'E:\JAVAJDK\jdk-17.0.10'                     # 不要用 JDK 25
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$root = 'e:\codeBudyWorkspace\platform\iot-platform'

cd "$root\platform_java"; mvn -q clean package -DskipTests
cd "$root\ProxyTcp";      mvn -q clean package -DskipTests
```

依次后台启动（日志重定向到 `%TEMP%\iot-logs` 便于排查）：

```powershell
$java = "$env:JAVA_HOME\bin\java.exe"
$logs = "$env:TEMP\iot-logs"; New-Item -ItemType Directory -Force $logs | Out-Null

# platform_java：本地调试可关闭 Liquibase 自动建表
$env:LIQUIBASE_ENABLED = 'false'
Start-Process -FilePath $java -ArgumentList '-jar', "$root\platform_java\target\platform-java-0.0.1-SNAPSHOT.jar" `
  -RedirectStandardOutput "$logs\platform.log" -RedirectStandardError "$logs\platform.err.log" -WindowStyle Hidden

Start-Process -FilePath $java -ArgumentList '-Xms512M','-Xmx2048M','-jar', `
  "$root\ProxyTcp\target\proxytcp-0.0.1-SNAPSHOT.jar" `
  -RedirectStandardOutput "$logs\proxy.log" -RedirectStandardError "$logs\proxy.err.log" -WindowStyle Hidden
```

端口自检：

```powershell
Get-NetTCPConnection -State Listen -LocalPort 50001,8010,8081 -ErrorAction SilentlyContinue |
  Select-Object LocalPort,OwningProcess | Sort-Object LocalPort
Invoke-RestMethod http://localhost:8081/actuator/health
```

启动后 platform_java 日志应出现 `Started PlatformApplication`，且管理页 `Queues` 中只有两个业务队列：
`proxy.uplink` / `proxy.downlink`（durable，`x-dead-letter-exchange=iot.dlx`、`x-dead-letter-routing-key=iot.dlq`），
`proxy.uplink` 的 consumers 等于 `UPLINK_CONCURRENCY`（默认 8）。

## 4. 验证上行（ProxyTcp → platform_java）

有设备/模拟设备时直接走 50001；没有设备时用管理页 `Exchanges → iot.exchange → Publish message`（routing key `proxy.uplink`），或 HTTP API：

```powershell
$user = 'admin'; $pass = 'admin'          # 与 RABBITMQ_USERNAME / RABBITMQ_PASSWORD 一致
$sec  = ConvertTo-SecureString $pass -AsPlainText -Force
$cred = New-Object System.Management.Automation.PSCredential($user, $sec)
$body = @{
  routing_key = 'proxy.uplink'
  payload = (@{
      deviceId = '30261203001'; nodeId = ''; eventId = 2774
      serviceType = 101; serviceVersion = 1
      serviceDataEncoding = 2; serviceDataProtocolVersion = 1; serviceEncryption = 0
      serviceData = 'AQI='        # 0x01 0x09
    } | ConvertTo-Json -Compress)
  payload_encoding = 'string'
  properties = @{ content_type = 'application/json' }
} | ConvertTo-Json -Depth 5
# vhost /iot_host 编码为 %2Fiot_host
Invoke-RestMethod -Method Post -Uri 'http://<broker>:15672/api/exchanges/%2Fiot_host/iot.exchange/publish' `
  -Credential $cred -ContentType 'application/json' -Body $body
```

预期 platform_java 日志（同一条消息、同一线程 `uplink-worker-N`）：

```text
uplink decode: device=30261203001 serviceType=101 protocol=GATEWAY_REBOOT status=OK bytes=2
ingested uplink from 30261203001 serviceType=101 protocol=GATEWAY_REBOOT decodeStatus=OK transactionType=downlink
```

随后处理链并行执行（入库 `iot_data_record`、设备在线、告警规则、业务转换、实时状态、规则/控制反馈等由 `uplink-handler-*` 线程并发完成，不保证顺序），`proxy.uplink` 的 `message_stats.ack` +1。

解码结果已不再经过第二个队列，直接体现在：

- MySQL `iot_data_record.service_data_decoded`：

```json
{ "appType": 1, "action": 9 }
```

- 同一行的 `protocol_name=GATEWAY_REBOOT`、`decode_status=OK`、`transaction_type=downlink`；
- Redis 实时状态 `device:status:30261203001`，或 `GET /api/devices/realtime/30261203001`（需 Bearer token）。

## 5. 验证下行（platform_java → ProxyTcp）

下行的唯一入口是 REST 接口（`platform.downlink` 队列已废弃，不再有消费者）：

```powershell
$token = '<access_token>'
$downlink = @{
  serviceType = 101; serviceVersion = 1
  serviceDataEncoding = 2; serviceDataProtocolVersion = 1; serviceEncryption = 0
  serviceDataDecoded = @{ appType = 1; action = 9 }
} | ConvertTo-Json -Compress
Invoke-RestMethod -Method Post -Uri 'http://localhost:8081/api/devices/30261203001/downlink' `
  -Headers @{ Authorization = "Bearer $token" } -ContentType 'application/json' -Body $downlink
```

预期 platform_java 日志：

```text
downlink encode: device=30261203001 serviceType=101 bytes=2
sent downlink to device 30261203001 serviceType=101 exchange=iot.exchange routingKey=proxy.downlink
```

`proxy.downlink` 收到的是**标准 ServiceRequest**（不含任何附加字段）：

```json
{
  "gatewayId": "30261203001",
  "serviceType": 101,
  "serviceVersion": 1,
  "serviceDataEncoding": 2,
  "serviceDataProtocolVersion": 1,
  "serviceEncryption": 0,
  "serviceData": "AQk="
}
```

ProxyTcp 的 `PlatformDownlinkReceiver` 用 `JsonUtils.gson()` 把 `AQk=` 还原成 `byte[]{1,9}` 并交给 `TransportDownlinkProcessor` 编码设备帧。
设备不在线时 Netty 侧会记录「无可用 Channel」，属预期（可用 `DeviceMockTCP` 连 50001 后重测）。

## 6. 手动 ACK / publisher confirm / DLQ 验证

上行处理顺序（全部在 platform_java 进程内）：

```text
proxy.uplink 消息 -> mq/ProxyUplinkConsumer（listener 线程，手动 ACK）
  -> 提交 uplinkWorkerExecutor（线程名 uplink-worker-N）
  -> codec/service/UplinkDecodeService.decode：base64 -> 结构化字段
  -> UplinkProcessingService.process：提交 uplinkHandlerExecutor（线程名 uplink-handler-N）并行执行全部 UplinkHandler，不保证顺序
  -> 等待全部 handler 结束（critical 失败此时才抛出，非 critical 失败只告警降级）
  -> 全部完成 -> listener 线程 basicAck
  -> 提交失败 / 中断 / 超时 -> basicNack(requeue=true)，稍后重新投递
  -> 信封非法 / fail-close 解码失败 / critical 处理器失败 -> basicNack(requeue=false) -> iot.dlx -> iot.dlq
```

下行：

```text
DownlinkValidationHandler(1) -> DownlinkNormalizationHandler(2) -> ProxyDownlinkPublisher(3)
  -> DownlinkEncodeService.encode（serviceDataDecoded -> base64 serviceData，剥离扩展字段）
  -> ConfirmMessagePublisher.publish（iot.exchange / proxy.downlink，等待 broker confirm）
  -> 任一步失败：原始指令先发到 iot.dlx/iot.dlq，再抛 DownlinkPublishException（HTTP 5xx）
```

验证点：

| 场景 | 操作 | 预期 |
|---|---|---|
| 正常 ACK | 发布一条合法上行 | 管理页 `proxy.uplink` 的 ack 计数 +1；platform_java 日志 `uplink decode ... status=OK` + `ingested uplink ...`，线程名 `uplink-worker-*` |
| 信封非法进 DLQ | 向 `proxy.uplink` 发布非 JSON、非对象，或字段类型不匹配的报文（如 `serviceType` 为非数字字符串） | 日志 `uplink worker failed: ... invalid uplink JSON envelope ...`；消息被 nack 且不 requeue，进入 `iot.dlq` |
| fail-close 进 DLQ | `CODEC_FAIL_OPEN=false` 后发布 `serviceType` 非数字或 base64 非法的报文 | 日志 `uplink envelope error: ...` → `uplink worker failed`，消息进入 `iot.dlq` |
| fail-open 透传 | 保持默认 `CODEC_FAIL_OPEN=true` 发布同样的报文 | 日志 `uplink envelope error`，但 `decodeStatus=FAILED` 继续走处理链并 ACK，不丢消息 |
| 超时 requeue | 调小 `CODEC_WORKER_AWAIT_TIMEOUT_MS` 并制造慢处理 | 日志 `uplink worker timeout after Nms; requeue`，消息重新投递，可能重复处理 |
| 下行 confirm 失败 | 停掉 ProxyTcp 对应的队列消费者不影响发送；停掉 broker 或阻断 AMQP 端口后再调下行接口 | 日志 `publisher confirm timeout after 10000ms` 或 `publisher confirm nack`，接口返回 5xx |
| 下行不可路由 | 临时把 `app.mq.proxy-downlink` 改成不存在的 routing key | 日志 `unroutable message: ...`，接口 5xx |
| 结构化下行 | 第 5 节的请求 | `proxy.downlink` 输出标准 ServiceRequest，`serviceData` 为编码后的 base64，扩展字段全部消失 |

> 管理页 `Ready` 常为 0 是正常的：消费者会立即取走。看 `message_stats.ack` / `deliver_get` 与 `iot.dlq` 的 `messages` 更准确。

## 7. 可观测点

| 检查项 | 位置 |
|---|---|
| 队列声明 | 管理页 `Queues`：`proxy.uplink` / `proxy.downlink`（durable，带 DLX `iot.dlx`）；不应再依赖 `platform.uplink` / `platform.downlink` |
| 交换器 | `iot.exchange`（topic）、`iot.dlx`（topic）、`iot.dlq` |
| 发布/消费速率 | `Exchanges → iot.exchange` 的 Publish / Deliver rate；队列 `Ready` 常为 0 是因为消费者立即取走 |
| 解码状态 | `iot_data_record.decode_status`：`OK` / `EMPTY` / `UNSUPPORTED` / `FAILED`；失败原因在 `decode_error` 及日志 `uplink decode failed` |
| 手动 ACK | `proxy.uplink` 的 `message_stats.ack` 随成功处理增长；未 ack 的消息在消费者断开后重新投递 |
| 发布确认 | 日志 `sent downlink to device ...`（confirm 成功后才打印）；失败时 `failed to send downlink to device ...` + 异常信息 |
| 线程池 | 日志线程名前缀 `uplink-worker-`；队列满时 `CallerRunsPolicy` 在 listener 线程执行，表现为消费速率下降而非丢消息 |
| 死信 | `iot.dlq`：上行信封非法 / fail-close 解码失败 / critical 处理失败；下行编码 / 序列化 / confirm 失败。超时消息 requeue 而非进 DLQ |

## 8. 开关与回退

`platform_java/src/main/resources/application.yml`：

```yaml
spring:
  rabbitmq:
    publisher-confirm-type: correlated      # Boot 3 写法（原 dtm 的 publisher-confirms 已废弃）
    publisher-returns: true
    template:
      mandatory: true
    listener:
      simple:
        acknowledge-mode: manual
        prefetch: ${UPLINK_PREFETCH:32}
        concurrency: ${UPLINK_CONCURRENCY:8}
        max-concurrency: ${UPLINK_MAX_CONCURRENCY:32}
        retry:
          enabled: false                    # 与手动 ACK 叠加会重复处理，失败统一显式 nack
app:
  mq:
    exchange: iot.exchange
    proxy-uplink: proxy.uplink
    proxy-downlink: proxy.downlink
  codec:
    enabled: ${CODEC_ENABLED:true}          # false = 回退为纯字节透传
    fail-open: ${CODEC_FAIL_OPEN:true}      # false = 解码失败时 reject 进死信
    max-payload-bytes: 8192
    max-repeat-items: 256
    worker:
      core-size: ${CODEC_WORKER_CORE:8}
      max-size: ${CODEC_WORKER_MAX:32}
      queue-capacity: ${CODEC_WORKER_QUEUE:1024}
      keep-alive-seconds: 60
      await-timeout-ms: ${CODEC_WORKER_AWAIT_TIMEOUT_MS:60000}
      confirm-timeout-ms: ${CODEC_CONFIRM_TIMEOUT_MS:10000}
      profile-cache-max: ${CODEC_PROFILE_CACHE_MAX:10000}
```

启动时覆盖：`--app.codec.enabled=false`、`--app.codec.worker.core-size=16`。

## 9. 常见故障

| 现象 | 原因 |
|---|---|
| 管理页看不到任何队列 | 两端未启动，或连的不是同一 broker/vhost |
| 日志 `uplink unsupported: serviceType=0x2` | 0x02 是 ProxyTcp 内部在线检测，不在 37 条协议里，按设计原样透传 |
| `decodeStatus=FAILED` + `truncated field ...` | 报文字节数少于 Excel 字段定义（多为设备固件实现差异），检查 `protocol-mapping.md` 第 4 节 |
| 上行有日志但平台没数据 | ProxyTcp 仍是旧 jar（发送语句被注释），必须重新打包 |
| `proxy.uplink` 消息直接进 `iot.dlq`，日志 `uplink worker failed` | 处理链 critical 步骤失败（如 MySQL 不可用导致入库失败）。合并前这类失败发生在 platform_java 自己的消费者上，语义不变；看日志堆栈定位 |
| 下行 ProxyTcp 报 JSON 解析错 | platform_java 输出带了非标准字段或 `serviceData` 为 JSON null；正常情况下会剥离附加字段并保证 `serviceData` 是 base64 字符串，核对 schema 与 `DownlinkMessageContractTest` |
| 下行接口 5xx，`iot.dlq` 多一条 | 下行编码 / 信封 / broker confirm 失败均会进 DLQ 留痕，检查 `serviceDataDecoded` 是否与协议 schema 匹配、`serviceEncryption` 是否为 0、`serviceDataEncoding` 是否为 1/2，以及 broker 是否可达 |
| ProxyTcp 日志反复 `PRECONDITION_FAILED - inequivalent arg 'x-dead-letter-exchange' for queue 'proxy.downlink'`（或 `proxy.uplink`） | 两个队列现在由 platform_java 的 `config/RabbitConfig` 与 ProxyTcp 的 `@QueueBinding` 各自声明，参数必须一致（durable + `x-dead-letter-exchange=iot.dlx` + `x-dead-letter-routing-key=iot.dlq`）；修改任一侧都要同步 |
| 升级后管理页仍有 `platform.uplink` / `platform.downlink` | 旧队列已无消费者，不会再被处理；确认 `Ready=0` 后可在管理页手动删除 |

## 10. DeviceMockTCP 模拟设备（全业务类型）

`ProxyTcp/src/test/java/com/proxy/test/DeviceMockTCP.java` 可收发 37 类平台-网关协议：

- 发送：按 `ProxyTcp/src/test/resources/protocol-schemas.json` 编码 `u8/u16/u32/string/hex/time6/time3/repeat`，自动组 `FF EE + 小端长度 + payload` 帧；
- 接收：独立线程拆包/粘包、校验 XOR CRC、解析 deviceId/nodeId/messageId/eventId/serviceType，并按 schema 解码业务字段、缩进打印；
- `0x60 GATEWAY_GNSS` 没有字段定义，走原始字节路径，打印 raw hex；
- `0x00 SERVICE_ACK` 是 ProxyTcp 内部确认，按空载荷识别并打印 `EMPTY`，不会显示成 UNKNOWN；
- 测试 API：`sendService`、`sendRawService`、`sendJsonService`、`sendAllServices`、`awaitMessage`、`drainMessages`。

### 10.1 编译测试类

```powershell
cd e:\codeBudyWorkspace\platform\iot-platform\ProxyTcp
mvn -q -DskipTests test-compile
```

### 10.2 生成测试 classpath

```powershell
mvn -q dependency:build-classpath '-Dmdep.outputFile=target/test-classpath.txt' '-Dmdep.includeScope=test'
$cp = "target\test-classes;target\classes;" + ((Get-Content target/test-classpath.txt -Raw).Trim())
$java = "$env:JAVA_HOME\bin\java.exe"
```

### 10.3 无参数启动：完整测试（推荐）

```powershell
& $java -cp $cp com.proxy.test.DeviceMockTCP
# 等价于
& $java -cp $cp com.proxy.test.DeviceMockTCP --test
```

无参数默认执行内置完整测试套件，**不依赖外部 ProxyTcp / RabbitMQ / MySQL**：

| 测试类 | 覆盖 |
|---|---|
| `MockProtocolCodecTest` | 37 协议 encode/decode round-trip、空载荷、unsupported、JSON、ACK、CRC/截断 |
| `ProtocolSchemaSyncTest` | 测试 schema 与 platform_java 生产 schema 字节级一致 |
| `DeviceMockTcpNettyE2ETest` | 内嵌真实 Netty 接入层（临时端口），发送 37 类上行、回写 37 类下行、设备端解码业务字段 |

输出包含每个用例的 `[TEST PASS]`，最后打印汇总，失败时退出码为 1：

```text
[DeviceMockTCP] no live args: running built-in full test suite (3 test classes)
[TEST PASS] com.proxy.test.protocol.MockProtocolCodecTest.loadsAll37Protocols
...
[DeviceMockTCP] built-in tests: run=12 failures=0 ignored=0 time=2500ms => PASS
```

> 在 IDE 里直接 Run `DeviceMockTCP.main` 即可完整执行；不要只发一条 `0x65` 后等待——那是旧的默认行为。

### 10.4 真实链路 CLI（`--live`）

```powershell
# 连本机 50001，发送全部 37 类业务并等待下行（默认 20 秒）
& $java -cp $cp com.proxy.test.DeviceMockTCP --live --listen=30

# 等价显式写法
& $java -cp $cp com.proxy.test.DeviceMockTCP 127.0.0.1 50001 --all --listen=30

# 指定业务类型 / 自定义字段
& $java -cp $cp com.proxy.test.DeviceMockTCP 127.0.0.1 50001 --type=101 --listen=15
& $java -cp $cp com.proxy.test.DeviceMockTCP 127.0.0.1 50001 --type=101 --json='{"appType":1,"action":9}' --listen=15
```

`--type` 支持十进制或 `0x` 十六进制、可重复；`--device-id` 可覆盖默认 `30261203001`。

> **真实链路只会收到 `0x00 SERVICE_ACK`**（ProxyTcp 对每条上行的确认，解码为 `EMPTY`）。要收到业务下行需按第 5 节调用下行接口；若想自动收齐 37 类业务下行，请改用无参数内置测试（10.3）。
>
> 若调用下行接口后仍只有 ACK：看 platform_java(8081) 日志是否有 `sent downlink to device ...`；有则检查 ProxyTcp 是否在运行、管理页 `proxy.downlink` 的 consumers 是否大于 0；没有则按第 9 节排查编码/confirm 失败。内置测试（10.3）不依赖这些外部服务。

收到业务下行时打印：

```text
[DOWNLINK] 0x65 GATEWAY_REBOOT direction=downlink
  deviceId=30261203001, nodeId=, messageId=8037, eventId=7037
  time=2026-11-10 16:11:54, serviceVersion=1, transportEncoding=2, transportVersion=1, frameLength=48
  serviceDataEncoding=2, protocolVersion=1, encryption=0, serviceDataLength=2
  serviceData(hex)=0109
  business=OK
{ "appType": 1, "action": 9 }
```

### 10.5 单独运行自动化测试

```powershell
cd e:\codeBudyWorkspace\platform\iot-platform\ProxyTcp

mvn -q '-Dtest=MockProtocolCodecTest' test
mvn -q '-Dtest=DeviceMockTcpNettyE2ETest' test
mvn -q '-Dtest=ProtocolSchemaSyncTest' test
mvn -q test
```

> `ProxyTcp/src/test/resources/protocol-schemas.json` 是 `platform_java/src/main/resources/protocol-schemas.json` 的测试副本；协议变更时两处必须同步，`ProtocolSchemaSyncTest` 会做字节级比较并在不一致时失败（platform_java 不在本仓同级目录时自动跳过）。
