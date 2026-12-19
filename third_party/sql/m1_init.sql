-- =====================================================================
-- third_party M1 初始化脚本（幂等）
-- 目标库：MySQL 5.6（139），iot-platform，utf8mb4_unicode_ci，InnoDB
-- 说明：
--   * iot_gateway 已有整型 gateway_type（1-4G/2-工控/3-5G/4-其它），
--     第三方来源标识使用新列 gateway_kind（BUILTIN/THIRD_MQTT/THIRD_REST）；
--   * MySQL 5.6 无 ADD COLUMN IF NOT EXISTS / JSON 函数，列全部拆平；
--   * 重复执行安全：列通过 information_schema 判断，表用 IF NOT EXISTS。
-- =====================================================================

-- ---------- 1. iot_gateway 扩展列（gateway_kind / vendor_code） ----------
SET @has_kind := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway' AND COLUMN_NAME = 'gateway_kind');
SET @ddl := IF(@has_kind = 0,
  'ALTER TABLE `iot_gateway` ADD COLUMN `gateway_kind` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ''BUILTIN'' COMMENT ''网关来源：BUILTIN-内置/THIRD_MQTT-第三方MQTT/THIRD_REST-第三方REST'' AFTER `gateway_type`',
  'SELECT ''gateway_kind exists'' AS note');
PREPARE s1 FROM @ddl; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @has_vendor := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway' AND COLUMN_NAME = 'vendor_code');
SET @ddl := IF(@has_vendor = 0,
  'ALTER TABLE `iot_gateway` ADD COLUMN `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''所属第三方厂商编码（iot_third_vendor.vendor_code，内置网关为 NULL）'' AFTER `gateway_kind`',
  'SELECT ''vendor_code exists'' AS note');
PREPARE s2 FROM @ddl; EXECUTE s2; DEALLOCATE PREPARE s2;

SET @has_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway' AND INDEX_NAME = 'idx_gateway_kind');
SET @ddl := IF(@has_idx = 0,
  'ALTER TABLE `iot_gateway` ADD INDEX `idx_gateway_kind` (`gateway_kind`)',
  'SELECT ''idx_gateway_kind exists'' AS note');
PREPARE s3 FROM @ddl; EXECUTE s3; DEALLOCATE PREPARE s3;

-- ---------- 2. iot_third_vendor 厂商信息 ----------
CREATE TABLE IF NOT EXISTS `iot_third_vendor` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码（唯一）',
  `vendor_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '厂商名称',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `contact` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '联系人',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-正常 1-删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_vendor_code` (`vendor_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方厂商信息';

-- ---------- 3. iot_third_endpoint 接入方式配置 ----------
CREATE TABLE IF NOT EXISTS `iot_third_endpoint` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `channel_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '接入方式：MQTT / REST',
  `direction` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PULL' COMMENT '方向：MQTT-PULL/PUSH，REST-PULL/OUT/IN',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联虚拟网关编码（iot_gateway.gateway_code）',
  `mqtt_broker_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT broker 地址（tcp://host:port）',
  `mqtt_username` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT 用户名',
  `mqtt_password_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MQTT 密码（AES-GCM 密文）',
  `mqtt_topics` text COLLATE utf8mb4_unicode_ci COMMENT '订阅 topic，多个用换行分隔（支持通配符）',
  `mqtt_qos` tinyint(4) NOT NULL DEFAULT '1' COMMENT 'MQTT QoS 0/1',
  `mqtt_client_id_prefix` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'clientId 前缀',
  `keepalive_seconds` int(11) NOT NULL DEFAULT '60' COMMENT 'MQTT keepalive 秒',
  `rest_base_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'REST 基地址',
  `auth_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'REST 鉴权：API_KEY/BASIC/BEARER/HMAC',
  `api_key_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'API Key（AES-GCM 密文）',
  `secret_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'REST/HMAC 密钥（AES-GCM 密文）',
  `rest_timeout_ms` int(11) NOT NULL DEFAULT '10000' COMMENT 'REST 超时毫秒',
  `poll_interval_seconds` int(11) NOT NULL DEFAULT '60' COMMENT 'REST 拉取间隔秒',
  `webhook_token_enc` varchar(512) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '回调验签密钥（AES-GCM 密文）',
  `webhook_callback_path` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '回调路径（/thirdparty/webhook/{vendorCode} 固定）',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-正常 1-删除',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_third_endpoint_vendor` (`vendor_code`) USING BTREE,
  KEY `idx_third_endpoint_gateway` (`gateway_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方厂商接入方式配置';

-- ---------- 4. iot_third_device_mapping 设备对照（核心表） ----------
CREATE TABLE IF NOT EXISTS `iot_third_device_mapping` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '虚拟网关编码（iot_gateway.gateway_code）',
  `node_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '平台节点编码（iot_node.node_code）',
  `data_kind` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '数据种类：SENSOR / CONTROL',
  `sensor_code` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台传感器编码（data_kind=SENSOR 必填）',
  `device_code` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '平台控制设备编码（data_kind=CONTROL 必填）',
  `external_device_id` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商设备标识',
  `external_channel` int(11) NOT NULL DEFAULT '0' COMMENT '厂商设备通道号',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-启用 1-停用',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-正常 1-删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_device_mapping` (`vendor_code`, `external_device_id`, `external_channel`) USING BTREE,
  KEY `idx_third_dm_gateway` (`gateway_code`) USING BTREE,
  KEY `idx_third_dm_node` (`node_code`) USING BTREE,
  KEY `idx_third_dm_sensor` (`sensor_code`) USING BTREE,
  KEY `idx_third_dm_device` (`device_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方设备与平台设备对照';

-- ---------- 5. iot_third_type_mapping 型号/类型对照 ----------
-- 注：offset 为 MySQL 保留字，列名使用 offset_value。
CREATE TABLE IF NOT EXISTS `iot_third_type_mapping` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键 UUID',
  `vendor_code` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商编码',
  `external_model` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '厂商型号或类型码',
  `data_kind` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SENSOR' COMMENT '数据种类：SENSOR / CONTROL',
  `sensor_class_type` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内置传感器类型码（data_kind=SENSOR）',
  `unit` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内置单位（覆盖默认）',
  `scale` decimal(10,4) NOT NULL DEFAULT '1.0000' COMMENT '数值变换：内置值 = 原始值 × scale + offset_value',
  `offset_value` decimal(10,4) NOT NULL DEFAULT '0.0000' COMMENT '数值偏移量',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  `is_deleted` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0-正常 1-删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_third_type_mapping` (`vendor_code`, `external_model`, `data_kind`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='第三方型号/类型与内置类型对照';
