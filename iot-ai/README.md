# iot-ai

物联网管理平台的 AI 智能体服务（Python / FastAPI）。以**机构**为维度向大模型开放平台数据能力，并提供企业知识库与问答入口。

## 能力

| 目标 | 提供给大模型的工具 | 数据来源与机构兜底 |
| --- | --- | --- |
| 传感器实时 / 历史查询 | `list_sensors`、`get_sensor_realtime`、`get_sensor_history` | `/api/sensors*`（带机构过滤）；实时值取 `/api/devices/realtime` 后**按本机构网关编码集合过滤** |
| 设备状态查询与控制 | `list_device_status`、`control_device` | 网关 / 节点 / 控制设备 / 区域列表；控制前先校验设备属于本机构，且**必须经用户确认**才下发 |
| 基础信息 | `get_org_info`、`list_users_roles`、`list_areas` | admin-service 与 platform 的机构 / 用户 / 角色 / 区域接口 |
| 企业知识库（km） | 上传、分块、向量化、检索 | MySQL 存文档与分块，**Milvus** 存向量，全部按 `org_code` 过滤 |
| 大模型问答 | SSE 流式对话 | OpenAI 兼容接口（对话 + embedding），支持工具调用循环 |

新增一类可查询信息：在 `app/agents/tools/` 新增一个用 `@tool` 装饰的处理函数，并在 `registry.py` 的 `build_registry` 登记即可，运行时无需修改。

## 机构身份与安全

- `iot-ai` 不保存任何账号密码。浏览器带来的用户令牌先交给 auth-service（`POST /api/auth/verify`）校验，之后调用平台接口时原样透传，权限不会超过该用户。
- 非超管用户强制使用本人机构，传入的 `orgCode` 一律忽略；超管令牌没有机构，必须通过查询参数 `orgCode` 指定目标机构。
- 设备控制两道闸：工具内校验设备归属 + 用户在对话中确认。未确认的请求只登记 10 分钟（`AI_CONTROL_PENDING_SECONDS`），且只能由发起人本人确认一次。
- 上传限制：单文件不超过 20MB，类型限 pdf / docx / xlsx / txt / md。

## 本地开发

```bash
cd iot-ai
py -3.11 -m uv sync                     # 安装依赖（Python 3.11+）
cp .env.example .env                    # 按需修改
py -3.11 -m uv run pytest               # 单元测试（不需要大模型、Milvus、MySQL）
py -3.11 -m uv run uvicorn app.main:app --host 127.0.0.1 --port 9010
```

调试时可不接真实 Milvus：设置 `AI_MILVUS_URI=memory` 使用内存向量库（数据不持久化，仅用于本地开发）。

## 配置

环境变量前缀 `AI_`；留空的项视为未配置。数据库连接复用部署环境已有的 `MYSQL_HOST / MYSQL_PORT / MYSQL_DB / MYSQL_USER / MYSQL_PASSWORD`。

| 变量 | 说明 |
| --- | --- |
| `AI_AUTH_BASE_URL` / `AI_PLATFORM_BASE_URL` / `AI_ADMIN_BASE_URL` | auth / platform / admin 三个服务的地址 |
| `AI_LLM_BASE_URL` / `AI_LLM_MODEL` | OpenAI 兼容接口地址与对话模型 |
| `AI_EMBEDDING_MODEL` | embedding 模型 |
| `AI_LLM_API_KEY` | 密钥，**只写入服务器 `secrets.env`，不要提交到仓库** |
| `AI_MILVUS_URI` | Milvus 地址：`http://host:19530`（独立部署）或本地文件路径（Milvus Lite） |
| `AI_MILVUS_TOKEN` | Milvus 访问令牌，可空 |
| `AI_MILVUS_COLLECTION` / `AI_MILVUS_DIM` | 集合名 / 向量维度，维度必须与 embedding 模型输出一致 |

知识库功能需要大模型、embedding、Milvus 与数据库全部就绪；未配置时知识库接口返回 503，对话功能在仅配置大模型时即可使用。

## 数据表

由 `sql/migrations/2026-12-15-iot-ai.sql` 创建（基线 `sql/sys-mysql.sql` 已同步）；服务启动时也会幂等补建：

- `ai_km_document` / `ai_km_chunk`：知识库文档与分块
- `ai_chat_session` / `ai_chat_message`：对话会话与消息

## HTTP 接口

统一前缀 `/ai-api`（由 nginx 去掉前缀转发到本服务 9010 端口），响应体为 `{code, message, data, timestamp}`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | 健康检查（无需登录），汇报大模型 / 知识库 / 数据库 / Milvus 是否就绪 |
| GET / POST | `/km/documents` | 文档列表 / 上传（multipart：`file`、`title`） |
| DELETE | `/km/documents/{id}` | 删除文档及其向量 |
| POST | `/km/documents/{id}/rebuild` | 重建索引 |
| POST | `/km/search` | 检索：`{query, top_k}` |
| GET / POST | `/chat/sessions` | 会话列表 / 新建会话 |
| GET / DELETE | `/chat/sessions/{id}` | 会话消息（`/messages`）/ 删除会话 |
| POST | `/chat/stream` | 流式问答：`{content, session_id?, confirm?: {pending_id, allow}}` |

`/chat/stream` 返回 `text/event-stream`，每条消息为 `data: {...}`，`type` 取值：`session`、`status`、`km_sources`、`delta`、`tool_call`、`tool_result`、`control_request`、`done`、`error`。

## 部署

- systemd 单元：`deploy/systemd/iot-ai.service`（读取 `deploy.env` 与 `secrets.env`）
- nginx：`location /ai-api/` 转发到 `127.0.0.1:9010`（SSE 已关闭缓冲）
- 上线步骤：在 139 执行迁移 → 启动 `iot-ai` → `nginx -s reload` → 在「机构产品」为机构分配「AI 助手」
