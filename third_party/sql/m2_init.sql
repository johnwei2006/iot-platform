-- =====================================================================
-- third_party M2 重构初始化脚本（MySQL 5.6 / 139 / iot-platform）
-- 注意：本脚本会 DROP 并重建 5 张 iot_third_* 配置表！
--       执行前必须先确认旧表数据为空（M1 建表后未上线写入）。
-- 字符集/引擎与库内一致：utf8mb4_unicode_ci / InnoDB / ROW_FORMAT=DYNAMIC / datetime(6)
-- 建模：一厂商=一虚拟网关；一厂商设备=采集节点+控制节点各一；
--       设备映射为设备级，指标映射为 (设备×字段) 级，控制映射为动作级。
-- 5.6 索引键长限制 767 字节：external_device_id 用 varchar(80)、external_metric varchar(64)。
-- =====================================================================

DROP TABLE IF EXISTS `iot_third_control_mapping`;
DROP TABLE IF EXISTS `iot_third_metric_mapping`;
DROP TABLE IF EXISTS `iot_third_type_mapping`;
DROP TABLE IF EXISTS `iot_third_device_mapping`;
DROP TABLE IF EXISTS `iot_third_endpoint`;
DROP TABLE IF EXISTS `iot_third_vendor`;

-- ---------- 1. iot_third_vendor 厂商信息 ----------
CREATE TABLE `iot_third_vendor` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码（唯一）',
  `vendor_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '厂商名称',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `contact` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '联系人',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_time` datetime(6) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-正常 1-删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_vendor_code` (`vendor_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方厂商信息';

-- ---------- 2. iot_third_endpoint 接入点配置 ----------
-- channel_type: MQTT / REST；direction: PULL / PUSH / OUT / IN
-- auth_type: NONE / API_KEY / BASIC / BEARER / HMAC / PASSWORD_LOGIN
--   PASSWORD_LOGIN：用 username_enc/password_enc 调 login_path 获取 token（及时雨 Bearer / 慧尔 X-Access-Token + X-Tenant-Id）
-- extra_params: JSON 字符串，账号级参数（及时雨 companyId/landId/userId 等）
CREATE TABLE `iot_third_endpoint` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `channel_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'MQTT / REST',
  `direction` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PULL' COMMENT 'PULL/PUSH/OUT/IN',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联虚拟网关编码',
  `auth_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '鉴权方式',
  `login_path` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '登录换 token 路径（PASSWORD_LOGIN）',
  `tenant_id` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '租户ID（慧尔 X-Tenant-Id）',
  `username_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '登录用户名（AES-GCM 密文）',
  `password_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '登录密码（AES-GCM 密文）',
  `extra_params` text COLLATE utf8mb4_unicode_ci COMMENT '账号级参数 JSON（companyId/landId/userId 等）',
  `mqtt_broker_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT broker 地址',
  `mqtt_username` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT 用户名',
  `mqtt_password_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT 密码（AES-GCM 密文）',
  `mqtt_topics` text COLLATE utf8mb4_unicode_ci COMMENT 'MQTT 订阅 topic',
  `mqtt_qos` tinyint(4) NOT NULL DEFAULT '1' COMMENT 'MQTT QoS',
  `mqtt_client_id_prefix` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'clientId 前缀',
  `keepalive_seconds` int(11) NOT NULL DEFAULT '60' COMMENT 'MQTT keepalive 秒',
  `rest_base_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'REST 基地址',
  `api_key_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API Key（AES-GCM 密文）',
  `secret_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'HMAC/BASIC 密钥（AES-GCM 密文）',
  `rest_timeout_ms` int(11) NOT NULL DEFAULT '10000' COMMENT 'REST 超时毫秒',
  `poll_interval_seconds` int(11) NOT NULL DEFAULT '60' COMMENT 'PULL 轮询间隔秒',
  `webhook_token_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '回调 URL token（AES-GCM 密文）',
  `webhook_callback_path` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '回调路径',
  `create_time` datetime(6) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_third_endpoint_vendor` (`vendor_code`) USING BTREE,
  KEY `idx_third_endpoint_gateway` (`gateway_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方厂商接入方式配置';

-- ---------- 3. iot_third_device_mapping 设备级映射 ----------
-- 一台厂商设备 ──► 采集节点（挂全部传感器）+ 控制节点（挂全部控制设备）
CREATE TABLE `iot_third_device_mapping` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '虚拟网关编码',
  `external_device_id` varchar(80) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商设备编码/编号',
  `device_category` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GENERIC' COMMENT '设备大类：VALVE/FERTIGATOR/HEAD/WEATHER/INSECT/SPOR/HUIER_VALVE/HUIER_FERT',
  `collect_node_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '采集节点编码（iot_node）',
  `control_node_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '控制节点编码（iot_node）',
  `extra_params` text COLLATE utf8mb4_unicode_ci COMMENT '设备级参数 JSON（如五通阀序号、地块ID等）',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_device_mapping` (`vendor_code`, `external_device_id`) USING BTREE,
  KEY `idx_third_dm_collect` (`collect_node_code`) USING BTREE,
  KEY `idx_third_dm_control` (`control_node_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方设备与平台节点对照（设备级）';

-- ---------- 4. iot_third_metric_mapping 指标级映射 ----------
-- external_metric: 厂商字段名/类型码（press1、ph、ec、instantFlow、valveSwitchState 等）
-- 内置值 = 原始值 × scale + offset_value；channel 为采集节点下传感器通道号（自动分配）
CREATE TABLE `iot_third_metric_mapping` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `external_device_id` varchar(80) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商设备编码',
  `external_metric` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商字段名/类型码',
  `data_kind` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SENSOR' COMMENT 'SENSOR / STATUS',
  `sensor_code` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台传感器编码（iot_sensor）',
  `channel` int(11) NOT NULL DEFAULT '0' COMMENT '采集节点下通道号',
  `sensor_class_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内置传感器类型码',
  `unit` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内置单位（覆盖默认）',
  `scale` decimal(10,4) NOT NULL DEFAULT '1.0000' COMMENT '数值变换系数',
  `offset_value` decimal(10,4) NOT NULL DEFAULT '0.0000' COMMENT '数值偏移（offset 为保留字）',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_metric_mapping` (`vendor_code`, `external_device_id`, `external_metric`) USING BTREE,
  KEY `idx_third_mm_sensor` (`sensor_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方设备指标与平台传感器对照';

-- ---------- 5. iot_third_control_mapping 控制动作模板 ----------
-- body_template 占位符：{externalId} {channel} {value} {value:默认值} {param:xxx}（endpoint/device extra_params）
-- success_condition: 简单判定表达式（如 code=200 / success=true），实现时定稿
-- feedback_mode: SYNC_RESULT / VENDOR_CALLBACK / POLL_STATUS
CREATE TABLE `iot_third_control_mapping` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `device_category` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '设备大类',
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'ON/OFF/STOP/LEVEL',
  `http_path` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商控制接口路径',
  `body_template` text COLLATE utf8mb4_unicode_ci COMMENT '请求体模板（占位符见注释）',
  `success_condition` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '同步成功判定（如 code=200）',
  `feedback_mode` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SYNC_RESULT' COMMENT 'SYNC_RESULT/VENDOR_CALLBACK/POLL_STATUS',
  `extra_params` text COLLATE utf8mb4_unicode_ci COMMENT '动作级附加参数 JSON',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_control_mapping` (`vendor_code`, `device_category`, `action`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方控制动作与厂商接口模板';
