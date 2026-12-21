-- ============================================================
-- 2026-12-21：上行配置类协议业务落库
-- 与 sql/iot-mysql.sql 末尾同名段落保持一致。
-- 0x08 生效配置补齐 lora 扩展字段；0x0C 节点配置扩展 iot_node；
-- 0x10 传感器配置落 iot_sensor_config；0x14 控制设备配置落 iot_device_config。
-- 幂等脚本，可重复执行（兼容 MySQL 5.6，不使用 JSON 类型/函数）。
-- 新表不回填历史数据，后续上行自然写入。
-- ============================================================
SET NAMES utf8mb4;

-- 1) iot_gateway_config：0x08 配置上报缺失的 lora 字段
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway_config' AND COLUMN_NAME = 'lora_sf');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_gateway_config` ADD COLUMN `lora_sf` int DEFAULT NULL COMMENT ''Lora扩频因子'' AFTER `lora_freq_group`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway_config' AND COLUMN_NAME = 'lora_bw');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_gateway_config` ADD COLUMN `lora_bw` int DEFAULT NULL COMMENT ''Lora带宽'' AFTER `lora_sf`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway_config' AND COLUMN_NAME = 'lora_cr');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_gateway_config` ADD COLUMN `lora_cr` int DEFAULT NULL COMMENT ''Lora编码率'' AFTER `lora_bw`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_gateway_config' AND COLUMN_NAME = 'lora_tx_power');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_gateway_config` ADD COLUMN `lora_tx_power` int DEFAULT NULL COMMENT ''Lora发射功率'' AFTER `lora_cr`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) iot_node：0x0C 节点配置上报扩展字段
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_node' AND COLUMN_NAME = 'sensor_count');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_node` ADD COLUMN `sensor_count` tinyint DEFAULT NULL COMMENT ''上报传感器数量（0x0C）'' AFTER `report_interval`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_node' AND COLUMN_NAME = 'device_count');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_node` ADD COLUMN `device_count` tinyint DEFAULT NULL COMMENT ''上报控制设备数量（0x0C）'' AFTER `sensor_count`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_node' AND COLUMN_NAME = 'config_time');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_node` ADD COLUMN `config_time` datetime(6) DEFAULT NULL COMMENT ''节点配置时间（0x0C）'' AFTER `device_count`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) 0x10 传感器配置当前态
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

-- 4) 0x14 控制设备配置当前态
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
