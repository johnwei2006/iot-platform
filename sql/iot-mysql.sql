-- ================================================================
-- iot-platform 物联网基线 SQL（新库初始化）
-- 来源：基于现有 iot-platform 库导出（2026-11-30）
-- 内容：21 张 iot_* 表结构 + 基础字典数据（区域/设备分类/传感器分类）
-- 说明：
--   网关主表 iot_gateway 只存创建/管理信息；
--   0x06 信息上报（含最新值）在 iot_gateway_info；配置在 iot_gateway_config。
--   项目已移除 Liquibase，此文件即物联网库的唯一建库基线；不含网关/数据/告警等运行数据。
-- 用法：mysql -uroot -p < sql/iot-mysql.sql
-- ================================================================
CREATE DATABASE IF NOT EXISTS `iot-platform` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `iot-platform`;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `iot_area` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `area_name` varchar(128) NOT NULL COMMENT '区域名称',
  `boundary` text COMMENT '多边形边界（JSON 数组：[[lng,lat],...]）',
  `draw_area_mu` decimal(18,4) DEFAULT NULL COMMENT '绘制面积（亩，由边界自动计算）',
  `label_area_mu` decimal(18,4) DEFAULT NULL COMMENT '标注面积（亩，用户填写）',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  `owner_user_id` varchar(36) DEFAULT NULL COMMENT '属主（SELF 数据权限）',
  PRIMARY KEY (`id`),
  KEY `idx_area_org` (`org_code`),
  KEY `idx_area_owner` (`owner_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='区域管理（卫星地图地块）';
CREATE TABLE IF NOT EXISTS `iot_control_log` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `rule_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '触发规则（手动下发为空）',
  `rule_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `device_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `node_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '受控执行节点',
  `channel` int DEFAULT NULL COMMENT '受控通道（0x1A 回报匹配）',
  `event_id` int DEFAULT NULL COMMENT '平台生成的业务事件ID（网关响应回显）',
  `device_name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `source` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'MANUAL' COMMENT '来源：MANUAL / RULE / GROUP',
  `plot_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '动作：ON / OFF / OPEN / CLOSE / STOP / LEVEL',
  `action_value` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '开度等附加参数',
  `result` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / SUCCESS / TIMEOUT / FAILED / PARTIAL',
  `detail` varchar(1024) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设备反馈详情',
  `org_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `finished_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_iot_clog_event` (`event_id`),
  KEY `idx_iot_clog_device` (`device_id`,`created_at`),
  KEY `idx_iot_clog_rule` (`rule_id`),
  KEY `idx_iot_clog_result` (`result`),
  KEY `idx_iot_clog_created` (`created_at`),
  KEY `idx_iot_clog_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制执行记录';
CREATE TABLE IF NOT EXISTS `iot_control_rule` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则名称',
  `kind` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '组(GROUP) / 定时(TIMED) / 条件(CONDITION)',
  `trigger` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'MANUAL' COMMENT '触发方式：MANUAL / TIMED / CONDITION',
  `devices` json NOT NULL COMMENT '受控设备列表 [{"deviceId","deviceName","action"}]',
  `action` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '动作：ON / OFF / OPEN / CLOSE / STOP / LEVEL',
  `time` varchar(8) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '定时执行时间 HH:mm',
  `close_time` varchar(8) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '可选反向动作时间 HH:mm',
  `metric` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '条件：取数指标',
  `metric_device_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '条件规则：取数传感器设备编号（station deviceId）',
  `station` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '条件：测点位置（棚口/棚中）',
  `operator` varchar(8) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '比较符：GT / GTE / LT / LTE / EQ',
  `threshold` decimal(10,2) DEFAULT NULL COMMENT '条件：阈值',
  `start_time` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '定时规则生效日期 YYYY-MM-DD；条件规则生效时段 HH:mm',
  `end_time` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '定时规则失效日期 YYYY-MM-DD；条件规则生效时段 HH:mm',
  `effective_from` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '条件规则生效日期 YYYY-MM-DD',
  `effective_to` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '条件规则失效日期 YYYY-MM-DD',
  `use_return` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否启用恢复反向动作',
  `return_threshold` decimal(10,2) DEFAULT NULL COMMENT '恢复阈值',
  `plot_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联大棚',
  `org_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所属机构编码（数据权限前缀匹配）',
  `owner_user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人（SELF 数据权限）',
  `enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否启用（启用前须通过冲突校验）',
  `created_by` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_iot_rule_org` (`org_code`),
  KEY `idx_iot_rule_owner` (`owner_user_id`),
  KEY `idx_iot_rule_enabled` (`enabled`),
  KEY `idx_iot_rule_kind` (`kind`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制规则（组合/定时/条件）';
CREATE TABLE IF NOT EXISTS `iot_data_record` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `device_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL,
  `service_type` int NOT NULL DEFAULT '0',
  `service_version` int NOT NULL DEFAULT '0',
  `service_data` text COLLATE utf8mb4_unicode_ci COMMENT '业务数据 base64',
  `event_id` int NOT NULL DEFAULT '0',
  `created_at` datetime(6) DEFAULT NULL,
  `service_data_decoded` json DEFAULT NULL COMMENT 'dtm 解码结构化字段',
  `protocol_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `transaction_type` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decode_status` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `decode_error` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_iot_record_device_time` (`device_id`,`created_at`),
  KEY `idx_iot_record_time` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数据记录（非时序原始读数）';
CREATE TABLE IF NOT EXISTS `iot_device_class` (
  `class` varchar(5) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '大类编码',
  `class_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '大类名称',
  `switch_mode` int DEFAULT NULL COMMENT '开关模式（1-开度；2-2开设备；3-三开设备）',
  `on_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '打开名称',
  `off_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关闭名称',
  `stop_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '停止名称',
  `set_name` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设置名称',
  PRIMARY KEY (`class`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制设备大类字典';
CREATE TABLE IF NOT EXISTS `iot_device_class_type` (
  `type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '设备类型编码（四位: device_class+XX）',
  `type_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设备类型名称',
  `device_class` varchar(5) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '设备大类编码',
  `model` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '厂商/品牌名称/规格型号',
  `desc_info` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `updated_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`type`),
  KEY `iot_device_class_type_class_IDX` (`device_class`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制设备小类字典';
CREATE TABLE IF NOT EXISTS `iot_device_ctrl` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `org_code` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '机构编码',
  `device_code` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '控制设备编码',
  `device_name` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '控制设备名称',
  `device_class` varchar(5) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '控制设备大类编码',
  `device_class_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '控制设备类型编码',
  `node_code` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '节点编码',
  `status` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '状态(0关，1开，2正转，3反转，4暂停。0~100开度值,任意浮点数输出值)',
  `online` tinyint DEFAULT '1' COMMENT '是否在线（0-离线；1-在线）',
  `auto` tinyint DEFAULT '1' COMMENT '是否自动（0-手动；1-自动）',
  `address` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安装地址',
  `longitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '纬度',
  `pic` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设备图片地址',
  `create_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新人',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint DEFAULT '0' COMMENT '逻辑删除状态, 0-正常, 1-删除',
  `channel` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '端口号',
  `command_on` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '开指令（485 Hex格式）',
  `command_off` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关指令（485 Hex格式）',
  `command_set` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设置指令（485 Hex格式）',
  `connect_type` int DEFAULT NULL COMMENT '连接形式',
  `owner_user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '归属用户（SELF 数据权限）',
  `area_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联区域ID（iot_area.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `iot_device_ctrl_device_code_IDX` (`device_code`),
  KEY `iot_device_ctrl_node_code_IDX` (`node_code`),
  KEY `iot_device_ctrl_org_code_IDX` (`org_code`),
  KEY `iot_device_ctrl_owner_IDX` (`owner_user_id`),
  KEY `idx_device_ctrl_area` (`area_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制设备（挂在节点下，按通道区分）';
CREATE TABLE IF NOT EXISTS `iot_gateway` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键（迁移保留 Mongo id 或 UUID）',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码（原 device_id）',
  `node_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '接入节点',
  `name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `identifier_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'VIN / TERMINALNO / DEVICEID',
  `auth_secret` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '网关认证预共享密钥',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'ONLINE / OFFLINE',
  `org_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '所属机构编码（数据权限前缀匹配）',
  `owner_user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '归属用户（SELF 数据权限）',
  `last_seen` datetime(6) DEFAULT NULL,
  `last_time_sync_at` datetime(6) DEFAULT NULL COMMENT '最近一次时间同步申请（0x04）到达时间',
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `address` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安装地点',
  `longitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '纬度',
  `gateway_type` tinyint DEFAULT NULL COMMENT '网关类型：1-4G，2-工控网关，3-5G，4-其它',
  `firmware_version` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '固件版本号',
  `power` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '电池电压',
  `pic` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设备图片地址',
  `area_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安装区域ID（iot_area.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_iot_gateway_gateway_code` (`gateway_code`),
  KEY `idx_iot_gateway_org_code` (`org_code`),
  KEY `idx_iot_gateway_owner` (`owner_user_id`),
  KEY `idx_iot_gateway_status` (`status`),
  KEY `idx_gateway_area` (`area_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='网关（由 iot_device 迁移）';
CREATE TABLE IF NOT EXISTS `iot_gateway_online_log` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码',
  `event_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'ONLINE / OFFLINE',
  `connect_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'FIRST / RECONNECT（仅 ONLINE）',
  `ip` varchar(45) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '网关来源 IP',
  `port` int DEFAULT NULL COMMENT '网关来源端口',
  `event_time` datetime(6) NOT NULL COMMENT '事件时间（TCP 连接/断开）',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_gateway_time` (`gateway_code`, `event_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='网关 TCP 上下线历史（ProxyTcp 事件经 MQ 落库）';
CREATE TABLE IF NOT EXISTS `iot_gateway_bind_log` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `gateway_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关ID（iot_gateway.id）',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码',
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'BIND' COMMENT 'BIND（预留 UNBIND）',
  `org_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '绑定到的机构编码',
  `operator_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'USER=机构用户 / WECHAT=微信扫码开通',
  `operator_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'userId 或 openid',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_bind_gateway` (`gateway_code`),
  KEY `idx_bind_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='网关归属绑定事件（扫码绑定/自动开通）';
CREATE TABLE IF NOT EXISTS `iot_gateway_command_log` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `gateway_code` varchar(64) NOT NULL COMMENT '网关编码',
  `service_type` int NOT NULL COMMENT '下发服务类型（9/13/17/21/37/101）',
  `command_type` varchar(32) NOT NULL COMMENT 'RADIO/NODE/SENSOR/DEVICE/TASK/REBOOT',
  `request_id` varchar(64) DEFAULT NULL COMMENT '幂等键',
  `event_id` int DEFAULT NULL COMMENT '平台生成的业务事件ID（网关响应回显）',
  `message_id` int DEFAULT NULL COMMENT '历史兼容字段：ProxyTcp 生成的链路消息ID',
  `payload` json NOT NULL COMMENT '下发的解码内容',
  `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED/TIMEOUT',
  `result` varchar(16) DEFAULT NULL COMMENT '网关反馈结果',
  `reason` varchar(255) DEFAULT NULL COMMENT '失败原因摘要',
  `sent_at` datetime(6) DEFAULT NULL,
  `finished_at` datetime(6) DEFAULT NULL,
  `created_by` varchar(36) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_gw_cmd_request` (`request_id`),
  UNIQUE KEY `uk_gw_cmd_event` (`event_id`),
  KEY `idx_gw_cmd_message` (`message_id`),
  KEY `idx_gw_cmd_gateway_type_time` (`gateway_code`,`service_type`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='网关配置下发命令日志';
CREATE TABLE IF NOT EXISTS `iot_gateway_config` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `gateway_code` varchar(64) NOT NULL COMMENT '网关编码',
  `service_type` int NOT NULL COMMENT '协议服务类型（6/8/12/14/16/20/38）',
  `category` varchar(32) NOT NULL COMMENT 'INFO/CONFIG/NODE/SENSOR/DEVICE/TASK',
  `payload` json NOT NULL COMMENT '解码后的上报内容',
  `reported_at` datetime(6) DEFAULT NULL COMMENT '网关上报时间',
  `created_at` datetime(6) DEFAULT NULL,
  `config_version` int DEFAULT NULL COMMENT '版本号',
  `gateway_id` varchar(64) DEFAULT NULL COMMENT '网关编号',
  `project_id` varchar(64) DEFAULT NULL COMMENT '项目编号',
  `system_server_url` varchar(255) DEFAULT NULL COMMENT '系统服务器地址',
  `system_server_port` int DEFAULT NULL COMMENT '服务器端口',
  `heartbeat_interval` int DEFAULT NULL COMMENT '心跳间隔',
  `report_interval` int DEFAULT NULL COMMENT '上报间隔',
  `lora_freq_group` int DEFAULT NULL COMMENT 'Lora频率组',
  `lora_sf` int DEFAULT NULL COMMENT 'Lora扩频因子',
  `lora_bw` int DEFAULT NULL COMMENT 'Lora带宽',
  `lora_cr` int DEFAULT NULL COMMENT 'Lora编码率',
  `lora_tx_power` int DEFAULT NULL COMMENT 'Lora发射功率',
  `config_time` datetime(6) DEFAULT NULL COMMENT '配置时间',
  `send_time` datetime(6) DEFAULT NULL COMMENT '下发时间',
  `status` varchar(16) NOT NULL DEFAULT 'SUCCESS' COMMENT '状态：SUCCESS-已生效 / PENDING-未下发 / FAILED-下发失败',
  PRIMARY KEY (`id`),
  KEY `idx_gw_cfg_gateway_type_time` (`gateway_code`,`service_type`,`reported_at`),
  KEY `idx_gw_config_status` (`gateway_code`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='网关配置信息';
CREATE TABLE IF NOT EXISTS `iot_gateway_info` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `gateway_code` varchar(64) NOT NULL COMMENT '网关编码',
  `config_version` int DEFAULT NULL COMMENT '配置版本号',
  `gateway_id` varchar(64) DEFAULT NULL COMMENT '上报网关编号',
  `project_id` varchar(64) DEFAULT NULL COMMENT '项目编号',
  `heartbeat_interval` int DEFAULT NULL COMMENT '心跳间隔',
  `report_interval` int DEFAULT NULL COMMENT '传感器数据上报间隔',
  `rtc_time` varchar(64) DEFAULT NULL COMMENT '网关RTC时间',
  `system_server_url` varchar(255) DEFAULT NULL COMMENT '系统服务器地址',
  `system_server_port` int DEFAULT NULL COMMENT '业务服务器端口',
  `hardware_version` varchar(64) DEFAULT NULL COMMENT '硬件版本',
  `firmware_version` varchar(64) DEFAULT NULL COMMENT '固件版本',
  `gateway_mcuid` varchar(64) DEFAULT NULL COMMENT '网关MCU ID',
  `memory_total` int DEFAULT NULL COMMENT '总内存',
  `memory_used` int DEFAULT NULL COMMENT '使用内存',
  `flash_total` int DEFAULT NULL COMMENT 'Flash总空间',
  `flash_used` int DEFAULT NULL COMMENT '已用Flash',
  `uplink_message_size` int DEFAULT NULL COMMENT '积压上行数据包',
  `downlink_message_size` int DEFAULT NULL COMMENT '积压下行数据包',
  `battery` varchar(64) DEFAULT NULL COMMENT '电池电压',
  `adapter_exists` tinyint DEFAULT NULL COMMENT '是否有适配器',
  `charging_enabled` tinyint DEFAULT NULL COMMENT '是否充电',
  `latest_reboot_time` varchar(64) DEFAULT NULL COMMENT '最近启动时间',
  `payload` json DEFAULT NULL COMMENT '解码后的完整上报内容',
  `reported_at` datetime(6) NOT NULL COMMENT '网关上报时间',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_gw_info_gateway_time` (`gateway_code`,`reported_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='网关心跳上报记录';
CREATE TABLE IF NOT EXISTS `iot_gateway_task` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `gateway_code` varchar(64) NOT NULL COMMENT '网关编码',
  `task_name` varchar(128) NOT NULL COMMENT '任务名称',
  `task_no` int NOT NULL COMMENT '网关任务编号',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `trigger_type` varchar(16) NOT NULL DEFAULT 'TIME' COMMENT '触发类型：TIME/CONDITION',
  `trigger_time` varchar(16) DEFAULT NULL COMMENT '触发时间 HH:mm:ss',
  `triggers` json DEFAULT NULL COMMENT '触发条件数组',
  `actions` json NOT NULL COMMENT '动作数组',
  `deploy_status` varchar(16) DEFAULT NULL COMMENT '下发状态：PENDING/SUCCESS/FAILED',
  `feedback_msg` varchar(255) DEFAULT NULL COMMENT '0x26 反馈摘要',
  `org_code` varchar(32) DEFAULT NULL,
  `owner_user_id` varchar(36) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_gw_task_gateway` (`gateway_code`,`task_no`),
  KEY `idx_gw_task_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='网关本地任务定义';
CREATE TABLE IF NOT EXISTS `sys_message` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `user_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '接收用户',
  `type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'TASK / ALARM / SYSTEM',
  `ref_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联对象（任务/告警/控制记录 id）',
  `device_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '告警设备编号',
  `rule` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '告警规则',
  `level` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '告警级别：INFO / WARN / ERROR',
  `title` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `content` varchar(2048) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `read_at` datetime(6) DEFAULT NULL COMMENT '已读时间（未读角标），与告警恢复无关',
  `resolved_at` datetime(6) DEFAULT NULL COMMENT '告警恢复时间；为空表示 OPEN',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_sys_msg_user` (`user_id`,`created_at`),
  KEY `idx_sys_msg_read` (`user_id`,`read_at`),
  KEY `idx_sys_msg_alarm` (`type`(8),`device_id`(64),`rule`(64),`resolved_at`),
  KEY `idx_sys_msg_alarm_status` (`type`,`resolved_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='站内消息与告警统一表（Web 收件箱）';
CREATE TABLE IF NOT EXISTS `iot_metric_threshold` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `device_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '传感器设备编号',
  `metric` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '指标（温度/湿度/CO2 等）',
  `station` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '测点位置（棚口/棚中），空表设备级',
  `min_value` decimal(10,2) DEFAULT NULL COMMENT '下限',
  `max_value` decimal(10,2) DEFAULT NULL COMMENT '上限',
  `org_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `updated_by` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_iot_threshold` (`device_id`,`metric`,`station`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='测点阈值（超限联动告警）';
CREATE TABLE IF NOT EXISTS `iot_node` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `org_code` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '机构编码',
  `node_code` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '节点编码',
  `node_name` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '节点名称',
  `gateway_code` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '网关编码（挂靠 iot_gateway.gateway_code）',
  `status` tinyint DEFAULT '0' COMMENT '状态（无用）',
  `address` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安装地点',
  `longitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '纬度',
  `node_type` tinyint DEFAULT NULL COMMENT '节点类型：1-采集，2-控制，3-虚拟，4-第三方',
  `firmware_version` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '固件版本号',
  `rssi` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '信号质量',
  `snr` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '信噪比',
  `speed` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '速率',
  `battery_voltage` varchar(10) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '电池电压',
  `report_interval` int DEFAULT NULL COMMENT '上报频率',
  `sensor_count` tinyint DEFAULT NULL COMMENT '上报传感器数量（0x0C）',
  `device_count` tinyint DEFAULT NULL COMMENT '上报控制设备数量（0x0C）',
  `config_time` datetime(6) DEFAULT NULL COMMENT '节点配置时间（0x0C）',
  `last_report_time` datetime DEFAULT NULL COMMENT '最后上报时间',
  `online` tinyint DEFAULT '1' COMMENT '是否在线',
  `pic` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设备图片地址',
  `create_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新人',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint DEFAULT '0' COMMENT '逻辑删除状态, 0-正常, 1-删除',
  `owner_user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '归属用户（SELF 数据权限）',
  `area_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '安装区域ID（iot_area.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `iot_node_node_code_IDX` (`node_code`),
  KEY `iot_node_gateway_code_IDX` (`gateway_code`),
  KEY `iot_node_org_code_IDX` (`org_code`),
  KEY `iot_node_owner_IDX` (`owner_user_id`),
  KEY `idx_node_area` (`area_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='节点（挂在网关下）';
CREATE TABLE IF NOT EXISTS `iot_sensor` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `org_code` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '机构编码',
  `sensor_code` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '传感器编码',
  `sensor_name` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器名称',
  `node_code` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '节点编码',
  `sensor_class` varchar(6) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器大类编码',
  `sensor_class_type` varchar(8) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器类型编码',
  `status` tinyint DEFAULT '0' COMMENT '状态，0-正常，1-异常',
  `unit` varchar(15) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '单位',
  `warn_min` double DEFAULT NULL COMMENT '最小预警值（传感器级阈值，优先于网关级 MetricThreshold）',
  `warn_max` double DEFAULT NULL COMMENT '最大预警值',
  `scale` int DEFAULT '2' COMMENT '小数位',
  `report_interval` int DEFAULT NULL COMMENT '上报频率',
  `last_report_time` datetime DEFAULT NULL COMMENT '最后上报时间',
  `create_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建人',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新人',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint DEFAULT '0' COMMENT '逻辑删除状态, 0-正常, 1-删除',
  `pic` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '图片地址',
  `channel` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '端口号---Data节点是实际端口号；4G网关上是虚拟端口号',
  `command_read` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '读数指令（485 Hex格式，直接发送给modbus）---可空，接入虚拟节点下485传感器时非空',
  `owner_user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '归属用户（SELF 数据权限）',
  `area_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联区域ID（iot_area.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `iot_sensor_sensor_code_IDX` (`sensor_code`),
  KEY `iot_sensor_node_code_IDX` (`node_code`),
  KEY `iot_sensor_org_code_IDX` (`org_code`),
  KEY `iot_sensor_owner_IDX` (`owner_user_id`),
  KEY `idx_sensor_area` (`area_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='传感器（挂在节点下，按通道区分）';
CREATE TABLE IF NOT EXISTS `iot_sensor_class` (
  `class` varchar(5) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '大类编码',
  `class_name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '大类名称',
  `class_name_en` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '大类英文名',
  `unit` varchar(30) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '单位',
  `scale` int DEFAULT NULL COMMENT '小数位',
  `data_type` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '数据类型',
  PRIMARY KEY (`class`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='传感器大类字典';
CREATE TABLE IF NOT EXISTS `iot_sensor_class_type` (
  `class_type` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '传感器类型编码',
  `class` varchar(50) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器大类编码',
  `class_type_name` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器类型名称',
  `model` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '规格型号',
  `description` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '描述',
  PRIMARY KEY (`class_type`),
  KEY `iot_sensor_class_type_class_IDX` (`class`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='传感器小类字典';
CREATE TABLE IF NOT EXISTS `iot_sensor_group` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `group_name` varchar(128) NOT NULL COMMENT '传感器组合名称',
  `sensor_codes` text COMMENT '传感器编码列表（JSON 数组）',
  `description` varchar(255) DEFAULT NULL COMMENT '说明',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  `owner_user_id` varchar(36) DEFAULT NULL COMMENT '属主（SELF 数据权限）',
  PRIMARY KEY (`id`),
  KEY `idx_group_org` (`org_code`),
  KEY `idx_group_owner` (`owner_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='传感器组合';

CREATE TABLE IF NOT EXISTS `iot_video` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `area_id` varchar(36) DEFAULT NULL COMMENT '关联区域ID（iot_area.id）',
  `camera_id` varchar(64) DEFAULT NULL COMMENT '厂商侧摄像头ID',
  `camera_name` varchar(128) NOT NULL COMMENT '设备名称',
  `source_code` varchar(64) DEFAULT NULL COMMENT '来源编码',
  `firm` tinyint NOT NULL DEFAULT 1 COMMENT '厂商：1=萤石(海康系) 2=乐橙(大华系)',
  `deviceserial` varchar(128) NOT NULL COMMENT '设备序列号',
  `channel` varchar(16) DEFAULT NULL COMMENT '通道号',
  `iscameratask` tinyint DEFAULT '0' COMMENT '是否为摄像头任务设备',
  `imageurl` varchar(512) DEFAULT NULL COMMENT '缩略图URL',
  `ishide` tinyint DEFAULT '0' COMMENT '是否隐藏',
  `longitude` varchar(15) DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) DEFAULT NULL COMMENT '纬度',
  `appkey` varchar(128) DEFAULT NULL COMMENT '厂商appKey（留档）',
  `sort` int DEFAULT '0' COMMENT '排序',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  `owner_user_id` varchar(36) DEFAULT NULL COMMENT '属主（SELF 数据权限）',
  PRIMARY KEY (`id`),
  KEY `idx_video_org` (`org_code`),
  KEY `idx_video_area` (`area_id`),
  KEY `idx_video_serial` (`deviceserial`),
  KEY `idx_video_owner` (`owner_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频设备';

CREATE TABLE IF NOT EXISTS `iot_video_credential` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) NOT NULL COMMENT '归属机构',
  `firm` tinyint NOT NULL COMMENT '厂商：1=萤石 2=乐橙',
  `app_key` varchar(128) NOT NULL COMMENT '开放平台 appKey/appId',
  `app_secret` varchar(256) NOT NULL COMMENT '开放平台 appSecret',
  `sort` int DEFAULT '0' COMMENT '排序',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_video_credential_org` (`org_code`),
  KEY `idx_video_credential_firm` (`firm`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频云平台机构凭证';

CREATE TABLE IF NOT EXISTS `iot_video_preset` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `video_id` varchar(36) NOT NULL COMMENT '视频设备ID',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `preset_index` int NOT NULL COMMENT '预置点序号',
  `preset_name` varchar(128) DEFAULT NULL COMMENT '预置点名称',
  `imageurl` varchar(512) DEFAULT NULL COMMENT '预置点抓图URL',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_video_preset_video` (`video_id`),
  KEY `idx_video_preset_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频预置点';

-- ---------- 基础字典数据 ----------
INSERT IGNORE INTO `iot_area` VALUES ('1','000001','测试区域1',NULL,12.0000,12.0000,NULL,NULL,NULL,NULL,0,NULL);
INSERT IGNORE INTO `iot_device_class` VALUES ('10','外遮阳',3,'展开','收拢','停止',''),('11','内遮荫',3,'展开','收拢','停止',''),('12','侧遮阳',3,'展开','收拢','停止',''),('13','内保温',3,'展开','收拢','停止',''),('14','侧保温',3,'展开','收拢','停止',''),('15','上通风',3,'开窗','关窗','停止',''),('16','前通风',3,'开窗','关窗','停止',''),('17','天窗(顶开窗)',3,'开窗','关窗','停止',''),('18','侧窗(外翻窗)',3,'开窗','关窗','停止',''),('19','侧卷膜',3,'卷起','关闭','停止',''),('20','内膜',3,'展开','收拢','停止',''),('21','风机',2,'启动','停止','',''),('22','湿帘',2,'启动','停止','',''),('23','保温被',3,'卷被','放被','停止',''),('40','电磁阀',2,'启动','停止','',''),('41','电动阀',3,'打开','关闭','停止',''),('42','水流状态阀',2,'启动','停止','',''),('43','蝶阀',3,'开闸','关闸','停止',''),('44','阀门',3,'开闸','关闸','停止',''),('45','闸门',3,'开闸','关闸','停止',''),('60','水泵',2,'启动','停止','',''),('61','变频器',2,'启动','停止','',''),('62','水肥一体机(电源)',2,'启动','停止','',''),('63','加水阀',2,'启动','停止','',''),('64','搅拌电机',2,'启动','停止','',''),('65','施肥泵',2,'启动','停止','',''),('80','灯',2,'启动','停止','',''),('81','空调',2,'启动','停止','',''),('90','开度设备',1,'','','','设置'),('99','开关',2,'打开','关闭','','');
INSERT IGNORE INTO `iot_device_class_type` VALUES ('1001','外遮阳','10','','默认类型','2026-11-27 14:18:39'),('1101','内遮荫','11','','默认类型','2026-11-27 14:18:39'),('1201','侧遮阳','12','','默认类型','2026-11-27 14:18:39'),('1301','内保温','13','','默认类型','2026-11-27 14:18:39'),('1401','侧保温','14','','默认类型','2026-11-27 14:18:39'),('1501','上通风','15','','默认类型','2026-11-27 14:18:39'),('1601','前通风','16','','默认类型','2026-11-27 14:18:39'),('1701','天窗(顶开窗)','17','','默认类型','2026-11-27 14:18:39'),('1801','侧窗(外翻窗)','18','','默认类型','2026-11-27 14:18:39'),('1901','侧卷膜','19','','默认类型','2026-11-27 14:18:39'),('2001','内膜','20','','默认类型','2026-11-27 14:18:39'),('2101','风机','21','','默认类型','2026-11-27 14:18:39'),('2201','湿帘','22','','默认类型','2026-11-27 14:18:39'),('2301','保温被','23','','默认类型','2026-11-27 14:18:39'),('4001','滴灌电磁阀','40','','默认类型','2026-11-27 14:18:39'),('4002','微喷电磁阀','40','','默认类型','2026-11-27 14:18:39'),('4101','电动阀','41','','默认类型','2026-11-27 14:18:39'),('4201','水流状态阀','42','','默认类型','2026-11-27 14:18:39'),('4301','蝶阀','43','','默认类型','2026-11-27 14:18:39'),('4401','阀门','44','','默认类型','2026-11-27 14:18:39'),('4501','闸门','45','','默认类型','2026-11-27 14:18:39'),('6001','水泵','60','','默认类型','2026-11-27 14:18:39'),('6101','变频器','61','','默认类型','2026-11-27 14:18:39'),('6201','水肥一体机(电源)','62','','默认类型','2026-11-27 14:18:39'),('6301','加水阀','63','','默认类型','2026-11-27 14:18:39'),('6401','搅拌电机','64','','默认类型','2026-11-27 14:18:39'),('6501','施肥泵','65','','默认类型','2026-11-27 14:18:39'),('8001','灯','80','','默认类型','2026-11-27 14:18:39'),('8002','报警灯','80','','默认类型','2026-11-27 14:18:39'),('8101','空调','81','','默认类型','2026-11-27 14:18:39'),('9001','开度设备','90','','默认类型','2026-11-27 14:18:39'),('9002','施肥阀门开度','90','','与施肥阀门开度设备公用一个寄存器','2026-11-27 14:18:39');
INSERT IGNORE INTO `iot_sensor_class` VALUES ('10','土壤温度','Soil temperature','℃',NULL,NULL),('11','土壤水分','Soil moisture','%',NULL,NULL),('12','土壤EC','Soil EC','uS/cm',NULL,NULL),('13','土壤PH','Soil PH','pH',NULL,NULL),('14','液体EC','Liquid EC','uS/cm',NULL,NULL),('15','液体PH','Liquid PH','pH',NULL,NULL),('16','叶面温度','Leaf temperature','℃',NULL,NULL),('17','叶面湿度','Leaf wetness','%RH',NULL,NULL),('18','氨氮','NH₃-N','mg/L',NULL,NULL),('20','空气温度','Air temperature','℃',NULL,NULL),('21','空气湿度','Air relative humidity','%RH',NULL,NULL),('22','大气压','Air pressure','Kpa',NULL,NULL),('23','光照强度','Illuminance','Lux',NULL,NULL),('24','风速','Wind speed','m/s',NULL,NULL),('25','风向','Wind direction','°',NULL,NULL),('26','降雨量','Precipitation','mm',NULL,NULL),('27','太阳全辐射','Solar radiation','W/㎡',NULL,NULL),('28','紫外线','Ultraviolet','mW/cm2',NULL,NULL),('30','总氮',NULL,'mg/L',NULL,NULL),('31','总磷',NULL,'mg/L',NULL,NULL),('40','浊度','Turbidity','NTU',NULL,NULL),('41','液位','Water level','mm',NULL,NULL),('42','流速','Current speed','m/s',NULL,NULL),('43','瞬时流量','Instant flow','m³/h',NULL,NULL),('44','累计流量','Accumulate flow','m³',NULL,NULL),('45','水压','Water pressure','Kpa',NULL,NULL),('50','化学需氧量COD','COD','mg/L',NULL,NULL),('51','溶解氧RDO','RDO','mg/L',NULL,NULL),('52','肥液体积','Liquid volume','L',NULL,NULL),('53','臭氧','O3','ppm',NULL,NULL),('54','一氧化二氮','N2O','ppm',NULL,NULL),('55','二氧化碳','CO2','ppm',NULL,NULL),('56','甲烷','CH4','ppm',NULL,NULL),('57','氧气','O2','%Vol',NULL,NULL),('58','氨气','NH3','ppm',NULL,NULL),('59','噪声','Noise','dB',NULL,NULL),('60','PM2.5','PM2.5','ug/m3',NULL,NULL),('61','PM10','PM10','ug/m3',NULL,NULL),('70','土壤含氮量','Soil N','mg/kg',NULL,NULL),('71','土壤含磷量','Soil P','mg/kg',NULL,NULL),('72','土壤含钾量','Soil K','mg/kg',NULL,NULL),('73','土壤水势','Soil water potential','%',NULL,NULL),('75','土壤盐分','Soil salt','mg/L',NULL,NULL),('80','果实直径','Fruit growth','mm',NULL,NULL),('81','茎杆微变','Stem diameter','mm',NULL,NULL),('82','植物有效光合','Plant available radiation','μmol/(m²*s)',NULL,NULL),('83','蒸发量','Evaporation','cm',NULL,NULL),('84','热通量','Heat flux','W/㎡',NULL,NULL),('85','光学透明度','Optical transparency','cm',NULL,NULL),('86','称重仪','Weigh','Kg',NULL,NULL),('87','日照时数','Sunshine duration','min',NULL,NULL),('88','荧光蓝藻','Fluorescent','ug/L',NULL,NULL),('89','路表温度','Road Temperature','℃',NULL,NULL),('90','设备开度','Percentage','%',NULL,NULL),('91','手自动状态','Auto state',NULL,NULL,NULL),('92','面积','Area','㎡',NULL,NULL),('97','限位','Limit switch',NULL,NULL,NULL),('98','时长','Time','min',NULL,NULL),('99','电压','Voltage','mV',NULL,NULL);
INSERT IGNORE INTO `iot_sensor_class_type` VALUES ('1001','10','土壤温度','','默认类型'),('1101','11','土壤水分','','默认类型'),('1102','11','土壤水分-C200A','C200A',''),('1103','11','土壤水分-C300','C300',''),('1201','12','土壤EC','','默认类'),('1301','13','土壤PH','','默认类'),('1401','14','液体EC','','默认类型'),('1501','15','液体PH','','默认类型'),('1601','16','叶面温度','','默认类型'),('1701','17','叶面湿度','','默认类型'),('1801','18','氨氮','','默认类型'),('2001','20','空气温度','','默认类型'),('2101','21','空气湿度','','默认类型'),('2201','22','大气压','','默认类型'),('2301','23','光照强度','','默认类型'),('2401','24','风速','','默认类型'),('2501','25','风向','','默认类型'),('2601','26','降雨量','','默认类型'),('2701','27','太阳全辐射','','默认类型'),('2801','28','紫外线','','默认类型'),('3001','30','总氮','',''),('3101','31','总磷','',''),('4001','40','浊度','','默认类型'),('4101','41','液位','','默认类型'),('4102','41','小盲区','',''),('4201','42','流速','','默认类型'),('4301','43','瞬时流量','','默认类型'),('4401','44','累计流量','','默认类型'),('4501','45','水压','','默认类型'),('5001','50','化学需氧量COD','','默认类型'),('5101','51','溶解氧RDO','','默认类型'),('5201','52','肥液体积','','默认类型'),('5301','53','臭氧','','默认类型'),('5401','54','一氧化二氮','','默认类型'),('5501','55','二氧化碳','','默认类型'),('5601','56','甲烷','','默认类型'),('5701','57','氧气','','默认类型'),('5801','58','氨气','','默认类型'),('5901','59','噪声','','默认类型'),('6001','60','PM2.5','','默认类型'),('6101','61','PM10','','默认类型'),('7001','70','土壤含氮量','','默认类型'),('7101','71','土壤含磷量','','默认类型'),('7201','72','土壤含钾量','','默认类型'),('7301','73','土壤水势','','默认类型'),('7401','75','土壤盐分','','默认类型'),('8001','80','果实直径','','默认类型'),('8101','81','茎杆微变','','默认类型'),('8201','82','植物有效光合','','默认类型'),('8301','83','蒸发量','','默认类型'),('8401','84','热通量','','默认类型'),('8501','85','光学透明度','','默认类型'),('8601','86','称重仪','','默认类型'),('8701','87','日照时数','','默认类型'),('8801','88','荧光蓝藻','','默认类型'),('8901','89','路表温度','','默认类型'),('9001','90','设备开度','','默认类型'),('9002','90','施肥阀门开度','','与施肥阀门开度设备公用一个寄存器'),('9101','91','手自动状态','','默认类型'),('9201','92','面积','','默认类型'),('9701','97','上限位','',''),('9702','97','下限位','',''),('9801','98','时长','','默认类型'),('9901','99','电压','','默认类型');

-- ---------- 装备管理 ----------
CREATE TABLE IF NOT EXISTS `iot_equipment_class` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `code` varchar(6) NOT NULL COMMENT '装备类型编码（6位，全局唯一）',
  `default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  `ui_page_name` varchar(128) DEFAULT NULL COMMENT '页面名称',
  `icon` varchar(64) DEFAULT NULL COMMENT '地图图标 key（空则按类型编码自动分配）',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_class_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备类型字典（全局）';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_class` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `equipment_class_code` varchar(6) NOT NULL COMMENT '所属装备类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码（2-8位，全局唯一）',
  `part_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_part_class_code` (`part_class_code`),
  KEY `idx_eq_part_class` (`equipment_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型字典（全局）';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_class_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_class_type` varchar(50) DEFAULT NULL COMMENT '传感器小类编码',
  `sensor_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_eq_part_class_sensor` (`part_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型传感器定义';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_class_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_class_type` varchar(50) DEFAULT NULL COMMENT '控制设备小类编码',
  `device_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_eq_part_class_device` (`part_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型控制设备定义';

CREATE TABLE IF NOT EXISTS `iot_equipment` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `class_code` varchar(6) NOT NULL COMMENT '装备类型编码',
  `code` varchar(50) NOT NULL COMMENT '装备编码',
  `name` varchar(128) DEFAULT NULL COMMENT '装备名称',
  `ui_page_name` varchar(128) DEFAULT NULL COMMENT '页面名称',
  `longitude` varchar(15) DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) DEFAULT NULL COMMENT '纬度',
  `address` varchar(200) DEFAULT NULL COMMENT '安装地址',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新人',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_code` (`code`),
  KEY `idx_equipment_org` (`org_code`),
  KEY `idx_equipment_class` (`class_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备实例';

CREATE TABLE IF NOT EXISTS `iot_equipment_part` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `equipment_class_code` varchar(6) NOT NULL COMMENT '装备类型编码（冗余，便于回查）',
  `equipment_id` varchar(36) NOT NULL COMMENT '装备ID',
  `seq` int DEFAULT '0' COMMENT '排序',
  `part_name` varchar(128) DEFAULT NULL COMMENT '部件名称（支持修改）',
  PRIMARY KEY (`id`),
  KEY `idx_equipment_part_equipment` (`equipment_id`,`seq`),
  KEY `idx_equipment_part_class` (`part_class_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件实例';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_id` varchar(36) NOT NULL COMMENT '部件实例ID',
  `part_class_code` varchar(8) DEFAULT NULL COMMENT '部件类型编码（冗余，便于回查）',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_id` varchar(36) DEFAULT NULL COMMENT '传感器ID',
  `sensor_code` varchar(50) DEFAULT NULL COMMENT '传感器编码（复制自 iot_sensor.sensor_code）',
  `sensor_name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_part_sensor` (`part_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件传感器成员';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_id` varchar(36) NOT NULL COMMENT '部件实例ID',
  `part_class_code` varchar(8) DEFAULT NULL COMMENT '部件类型编码（冗余，便于回查）',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_id` varchar(36) DEFAULT NULL COMMENT '控制设备ID',
  `device_code` varchar(50) DEFAULT NULL COMMENT '设备编码（复制自 iot_device_ctrl.device_code）',
  `device_name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_part_device` (`part_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件控制设备成员';

-- ===================== 消息管理 message_manager =====================
CREATE TABLE IF NOT EXISTS `msg_message` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `product_code` varchar(64) NOT NULL COMMENT '产品模块编码',
  `biz_type` varchar(64) NOT NULL COMMENT '业务类型',
  `biz_id` varchar(64) NOT NULL COMMENT '业务Id',
  `title` varchar(255) NOT NULL COMMENT '消息标题',
  `content` varchar(4000) DEFAULT NULL COMMENT '消息正文',
  `template_code` varchar(64) DEFAULT NULL COMMENT '模板编码',
  `template_params` text COMMENT '模板参数（JSON 字符串，兼容 MySQL 5.6）',
  `send_time` datetime(6) DEFAULT NULL COMMENT '定时推送时间，空=立即',
  `status` varchar(16) NOT NULL COMMENT 'CREATED/SCHEDULED/SENDING/SENT/PARTIAL/FAILED/CANCELLED',
  `org_code` varchar(32) DEFAULT NULL COMMENT '归属机构',
  `creator` varchar(36) DEFAULT NULL COMMENT '创建人',
  `idempotency_key` varchar(128) NOT NULL COMMENT '业务幂等键',
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_idem` (`idempotency_key`),
  KEY `idx_msg_biz` (`product_code`,`biz_type`,`biz_id`),
  KEY `idx_msg_status_send` (`status`,`send_time`),
  KEY `idx_msg_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息主记录';

CREATE TABLE IF NOT EXISTS `msg_receiver` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `message_id` varchar(36) NOT NULL COMMENT '消息Id',
  `user_id` varchar(36) DEFAULT NULL COMMENT '平台用户Id',
  `openid` varchar(128) DEFAULT NULL COMMENT '微信 openid（调用方可直接传）',
  `phone` varchar(64) DEFAULT NULL COMMENT '手机号（调用方可直接传）',
  `ding_talk_user_id` varchar(128) DEFAULT NULL COMMENT '钉钉 userid（调用方可直接传）',
  `channels` text COMMENT '该接收人覆盖的渠道（JSON 数组字符串，兼容 MySQL 5.6），空=使用消息级渠道',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_recv_message` (`message_id`),
  KEY `idx_recv_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息接收人快照';

CREATE TABLE IF NOT EXISTS `msg_delivery` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `message_id` varchar(36) NOT NULL COMMENT '消息Id',
  `receiver_id` varchar(36) NOT NULL COMMENT '接收人Id',
  `channel` varchar(16) NOT NULL COMMENT 'WEB/MINI_APP/WECHAT_MP/DINGTALK/SMS/PHONE',
  `template_id` varchar(128) DEFAULT NULL COMMENT '渠道侧模板Id',
  `payload` text COMMENT '投递快照（JSON 字符串，兼容 MySQL 5.6）',
  `status` varchar(16) NOT NULL COMMENT 'PENDING/QUEUED/SENT/DELIVERED/READ/FAILED/EXPIRED',
  `attempts` int DEFAULT '0' COMMENT '已尝试次数',
  `provider_msg_id` varchar(128) DEFAULT NULL COMMENT '渠道返回的消息Id',
  `sent_at` datetime(6) DEFAULT NULL COMMENT '提交渠道时间',
  `delivered_at` datetime(6) DEFAULT NULL COMMENT '渠道送达回执时间',
  `read_at` datetime(6) DEFAULT NULL COMMENT '阅读时间',
  `fail_reason` varchar(1000) DEFAULT NULL COMMENT '失败原因',
  `next_retry_at` datetime(6) DEFAULT NULL COMMENT '下次重试时间',
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_del_message` (`message_id`),
  KEY `idx_del_receiver` (`receiver_id`),
  KEY `idx_del_retry` (`status`,`next_retry_at`),
  KEY `idx_del_provider` (`provider_msg_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='渠道投递记录（状态与阅读回执落点）';

CREATE TABLE IF NOT EXISTS `msg_template` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `code` varchar(64) NOT NULL COMMENT '模板编码',
  `channel` varchar(16) NOT NULL COMMENT '适用渠道',
  `provider_template_id` varchar(128) DEFAULT NULL COMMENT '渠道侧模板Id',
  `content_template` varchar(4000) DEFAULT NULL COMMENT '内容模板',
  `param_schema` text COMMENT '参数定义（JSON 字符串，兼容 MySQL 5.6）',
  `enabled` tinyint DEFAULT '1' COMMENT '是否启用',
  `org_code` varchar(32) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_tpl` (`code`,`channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息模板';

CREATE TABLE IF NOT EXISTS `msg_channel_config` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `channel` varchar(16) NOT NULL COMMENT '渠道编码',
  `app_id` varchar(128) DEFAULT NULL COMMENT '应用Id',
  `secret_ref` varchar(255) DEFAULT NULL COMMENT '凭证引用（不存明文）',
  `enabled` tinyint DEFAULT '1' COMMENT '是否启用',
  `rate_limit` int DEFAULT NULL COMMENT '每分钟限流',
  `retry_policy` varchar(255) DEFAULT NULL COMMENT '重试策略',
  `org_code` varchar(32) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_channel` (`channel`,`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='渠道配置';

CREATE TABLE IF NOT EXISTS `msg_message_event` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `message_id` varchar(36) DEFAULT NULL COMMENT '消息Id',
  `delivery_id` varchar(36) DEFAULT NULL COMMENT '投递Id',
  `from_status` varchar(16) DEFAULT NULL COMMENT '原状态',
  `to_status` varchar(16) DEFAULT NULL COMMENT '新状态',
  `operator` varchar(64) DEFAULT NULL COMMENT '操作者',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_event_message` (`message_id`),
  KEY `idx_event_delivery` (`delivery_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息状态变更流水';
-- 4) 渠道配置种子（短信/电话暂未接供应商，默认禁用）
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WEB',NULL,NULL,1,NULL,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='WEB' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WECHAT_MP',NULL,'env:WX_MP_APP_SECRET',1,200,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='WECHAT_MP' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'MINI_APP',NULL,'env:WX_MINI_APP_SECRET',1,200,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='MINI_APP' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'DINGTALK',NULL,'env:DINGTALK_SECRET',1,60,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='DINGTALK' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'SMS',NULL,NULL,0,NULL,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='SMS' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'PHONE',NULL,NULL,0,NULL,NULL,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='PHONE' AND `org_code` IS NULL);

-- 5) 模板种子（迁移自历史硬编码模板 ID）
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','WECHAT_MP','imfdx35QkWA3KK_ETmtQ_p0Kv-S_f8xyjSkYtSTjgXo',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM_LEVEL','WECHAT_MP','imfdx35QkWA3KK_ETmtQ_p0Kv-S_f8xyjSkYtSTjgXo',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM_LEVEL' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'BINDING_SUCCESS','WECHAT_MP','MMxgHozfBRWEapH3qhirtS7_I6cGWIBbRw7XQP3Sw2s',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='BINDING_SUCCESS' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WEATHER_WARN','WECHAT_MP','7oML5L5OUR4xnkkAYEsX_JOygrwA7xb-0WEFyoVMqGk',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='WEATHER_WARN' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'REPEAT_REMIND','WECHAT_MP','MRC945-dH8WSItqT0OJfG3fed58teRpuXqDIMGKrrsE',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='REPEAT_REMIND' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'BCH_WARN','WECHAT_MP','7oML5L5OUR4xnkkAYEsX_JOygrwA7xb-0WEFyoVMqGk',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='BCH_WARN' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','MINI_APP','','','{"page":"pages/index/index"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='MINI_APP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','DINGTALK','','','{"titlePrefix":"钉钉消息推送"}',1,NULL,NOW(),NOW()
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='DINGTALK');

-- 上行配置类协议业务落库（与 sql/migrations/2026-12-21-uplink-config-business.sql 保持一致）
CREATE TABLE IF NOT EXISTS `iot_sensor_config` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键(UUID)',
  `gateway_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码',
  `node_id` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '节点编码',
  `channel` int NOT NULL COMMENT '通道号',
  `sensor_code` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器编码',
  `sensor_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '传感器类型编码',
  `read_hex` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '读数指令 Hex',
  `result` int DEFAULT NULL COMMENT '0x10 上报结果码',
  `config_time` datetime(6) DEFAULT NULL COMMENT '网关配置时间',
  `reported_at` datetime(6) DEFAULT NULL COMMENT '平台上报接收时间',
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `payload` text COLLATE utf8mb4_unicode_ci COMMENT '解码后的完整上报内容',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sensor_cfg_gw_node_channel` (`gateway_code`,`node_id`,`channel`),
  KEY `idx_sensor_cfg_gateway` (`gateway_code`,`reported_at`),
  KEY `idx_sensor_cfg_sensor` (`sensor_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='传感器配置当前态（0x10）';

CREATE TABLE IF NOT EXISTS `iot_device_config` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键(UUID)',
  `gateway_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码',
  `node_id` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '节点编码',
  `channel` int NOT NULL COMMENT '通道号',
  `device_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '控制设备编码',
  `switch_type` int DEFAULT NULL COMMENT '开关类型',
  `device_type` int DEFAULT NULL COMMENT '控制设备类型编码',
  `on_hex` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '开指令 Hex',
  `off_hex` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关指令 Hex',
  `set_hex` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '设置指令 Hex',
  `result` int DEFAULT NULL COMMENT '0x14 上报结果码',
  `config_time` datetime(6) DEFAULT NULL COMMENT '网关配置时间',
  `reported_at` datetime(6) DEFAULT NULL COMMENT '平台上报接收时间',
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `payload` text COLLATE utf8mb4_unicode_ci COMMENT '解码后的完整上报内容',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_device_cfg_gw_node_channel` (`gateway_code`,`node_id`,`channel`),
  KEY `idx_device_cfg_gateway` (`gateway_code`,`reported_at`),
  KEY `idx_device_cfg_code` (`device_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='控制设备配置当前态（0x14）';
