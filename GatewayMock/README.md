# GatewayMock — 常驻网关模拟器

完全自包含的 Java 网关模拟器，基于 `DeviceMockTCP.java` 的协议编解码实现，用于**全量模拟网关上下行通讯及网关侧报文处理**。它作为 TCP 客户端连接 ProxyTcp（默认 `127.0.0.1:50001`），联网认证成功后先请求时间同步（`0x04`），随后周期上报心跳（`0x01`，默认 3 分钟）、传感器数据（`0x18`，默认 5 分钟）与设备状态（复用 `0x1A`，`channelResult` 表示设备状态，默认 5 分钟）。画像为本地库中的一个虚拟节点 `c0261203001`、两路传感器（`c126120300101/102`）与一路控制设备（`c226120300101`）；其它业务报文不再周期上报（仍可响应下行触发）。同时接收并解码下行、回 `SERVICE_ACK(0x00)`，并实现断线重连、重新认证与上行重发队列。

## 构建

必须使用 JDK 17（本机 `E:\JAVAJDK\jdk-17.0.10`；JDK 25 会使 Mockito/ByteBuddy 报错）：

```powershell
$env:JAVA_HOME = 'E:\JAVAJDK\jdk-17.0.10'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
cd e:\codeBudyWorkspace\platform\iot-platform\GatewayMock
mvn clean package
# 产物：target/gateway-mock.jar（含全部依赖，可直接 java -jar）
mvn test    # 31 个单测：协议回环、字节布局/CRC、schema 一致性、认证、下行 ACK、状态机与重发
```

## 运行

两种认证方式二选一：

```powershell
# 1) master token（仅联调）：ProxyTcp 侧需先设置 GATEWAY_AUTH_MASTER_TOKEN=MASTER0001
java -jar target/gateway-mock.jar --token=MASTER0001

# 2) 预共享密钥：走 0x69 认证请求 / 0x6A 认证响应握手，自动获取 10 字节 token
java -jar target/gateway-mock.jar --auth-secret=<网关预共享密钥>
```

`--token` 接受 10 字符 ASCII 或 20 位十六进制；也可用 `java -jar target/gateway-mock.jar --help` 查看全部参数。

| 参数 | 默认值 | 说明 |
| --- | --- | --- |
| `--host` | `127.0.0.1` | ProxyTcp 地址 |
| `--port` | `50001` | ProxyTcp TCP 端口 |
| `--device-id` | `30261203001` | 网关 ID（≤11 字符） |
| `--node-id` | `c0261203001` | 虚拟节点 ID（画像含 2 传感器 + 1 控制设备） |
| `--auth-secret` | 无 | 预共享密钥（≤32 字节），与 `--token` 二选一 |
| `--token` | 无 | master token，联调用 |
| `--heartbeat-interval` | `180000` | 心跳 `0x01` 上报周期（ms） |
| `--sensor-interval` | `300000` | 传感器数据 `0x18` 上报周期（ms） |
| `--device-status-interval` | `300000` | 设备状态 `0x1A` 上报周期（ms） |
| `--interval` | — | 已废弃；兼容旧配置，同时设置上面三个周期 |
| `--resend-interval` | `60000` | 未确认上行的重发间隔（ms） |
| `--max-resend` | `8` | 单条上行最大重发次数 |
| `--reconnect-base` / `--reconnect-max` | `1000` / `30000` | 断线重连的指数退避上下限（ms） |

Ctrl+C 触发 ShutdownHook：停止上报线程、关闭 Socket、状态迁移到 `OFFLINE` 后退出。

## 模拟了什么

- **帧与传输层**：`FF EE + 2 字节小端长度 + payload`，payload 为 `4 字节传输头 + 51 字节定长段 + serviceData + 1 字节 XOR CRC`。messageId/eventId/长度字段均为小端，token 位于定长段末尾偏移 41（与 ProxyTcp V3、固件逐字节兼容）；同时兼容旧版 41 字节无 token 的下行解析。
- **周期上行**：联网认证成功后先发一次 `0x04` 时间同步申请，再发送 `0x01 GATEWAY_HEART_BEAT`（默认 3 分钟）、`0x18 GATEWAY_SENSOR_DATA_REPORT`（默认 5 分钟，两路通道）与 `0x1A GATEWAY_DEVICE_CONTROL_RESPONSE`（默认 5 分钟，复用为设备状态，`channelResult=0` 对应本地库 `status=0`）；其它业务报文不进入周期上报。每条报文携带递增 messageId/eventId 与当前 token；心跳与时间同步申请不入重发队列，传感器数据与设备状态按 ACK 重发。
- **网关侧下行处理**：校验 CRC、解析 transport、按 schema 解码业务字段并打印摘要；对业务下行回 `SERVICE_ACK`（空 serviceData、回显下行 eventId 与 messageId）；业务去重按 eventId（eventId<=0 时按 messageId 兜底），重复下行仍回 ACK。
- **ACK/NAK**：收到普通 ACK 后按 messageId 从重发队列删除；NAK（code=1/2）记录告警并触发重新认证。ACK 自身不再回 ACK。
- **重发与状态机**：`DISCONNECTED → CONNECTING → AUTHENTICATING → ONLINE → RECONNECTING/OFFLINE`；上行按 messageId 入有界队列（512 条），超时按间隔与次数上限重发，重发保留原 eventId、换新 messageId 并按新 ID re-key 队列，超限丢弃并告警；心跳(0x01)与 ACK(0x00)不入队。断线按指数退避重连并重走认证。
- **安全性**：日志只打印 token 长度与报文摘要，不输出 token/密钥全文。

## 与 ProxyTcp / platform_java 联调

```powershell
# 1) 启动 platform_java（Liquibase 已移除，无需额外设置；8081）
java -jar ..\platform_java\target\platform-java-0.0.1-SNAPSHOT.jar

# 2) 启动 ProxyTcp（50001/8010），若用 master token 需注入同名环境变量
$env:GATEWAY_AUTH_MASTER_TOKEN = 'MASTER0001'
java -jar ..\ProxyTcp\target\proxytcp-0.0.1-SNAPSHOT.jar
Remove-Item Env:\GATEWAY_AUTH_MASTER_TOKEN

# 3) 启动网关模拟器
java -jar target\gateway-mock.jar --token=MASTER0001 --heartbeat-interval=180000 --sensor-interval=300000 --device-status-interval=300000
```

观察：ProxyTcp 日志应显示心跳/传感器/设备状态上行解码并发布 `proxy.uplink`；platform_java 日志应出现 `uplink decode: ... status=OK` 与 `ingested uplink from ...`。GatewayMock 日志会打印 `uplink schedule #... type=1 (0x01) heartbeat`、`type=24 (0x18) sensor data` 与 `type=26 (0x1A) device status`，不应再看到其它 serviceType 的周期上行；DLQ 为 0。

要验证业务下行，调用 `POST http://localhost:8081/api/devices/{id}/downlink`（需 Bearer token），随后模拟器日志会打印 `downlink messageId=... type=0x.. ...` 并回 ACK。完整报文契约见 `platform_java/docs/local-integration.md` 与 `platform_java/docs/protocol-mapping.md`。

## FAQ

- **收到 `NAK(code=2)`**：ProxyTcp 未认证/token 无效。检查 `--auth-secret` 是否与平台入库密钥一致，或 `--token` 是否与 ProxyTcp 的 `GATEWAY_AUTH_MASTER_TOKEN` 一致（master token 为 10 字符 ASCII，不是随便写的 hex）。
- **日志出现 `resend ... attempt=N`**：说明 SERVICE_ACK 未在该周期内返回；检查 ProxyTcp 是否在线、platform_java 是否消费 `proxy.uplink`，达到 `--max-resend` 后会丢弃该条并告警。
- **`schema must match platform_java` 测试失败**：`protocol-schemas.json` 是副本，只能由 `platform_java/src/main/resources/protocol-schemas.json` 同步过来，不要单边修改。
- **没有外部服务也能跑测试**：`mvn test` 中的协议/帧/状态机/重发测试均为纯Java；`ProtocolSchemaSyncTest` 在 platform_java 不在同级目录时自动跳过。
