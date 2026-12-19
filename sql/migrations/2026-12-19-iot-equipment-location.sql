-- ============================================================
-- 2026-12-19：装备实例补位置字段（经度/纬度/地址）
-- 维护装备时通过地图选点确定经纬度，并自动反算地址（可手动修改）。
-- 说明：
--   iot_equipment 增加 longitude / latitude（varchar(15)）与 address（varchar(200)），
--   类型与 iot_gateway / iot_node / iot_device_ctrl / sys_org 的既有字段保持一致。
--   存量装备不臆造坐标与地址，保持 NULL —— 由管理员在装备维护里补录。
-- 幂等脚本，可重复执行（兼容 MySQL 5.6，不使用 JSON 函数）。
-- ============================================================

-- 1. longitude（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment' AND COLUMN_NAME = 'longitude');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_equipment` ADD COLUMN `longitude` varchar(15) DEFAULT NULL COMMENT ''经度'' AFTER `ui_page_name`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. latitude（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment' AND COLUMN_NAME = 'latitude');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_equipment` ADD COLUMN `latitude` varchar(15) DEFAULT NULL COMMENT ''纬度'' AFTER `longitude`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. address（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment' AND COLUMN_NAME = 'address');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_equipment` ADD COLUMN `address` varchar(200) DEFAULT NULL COMMENT ''安装地址'' AFTER `latitude`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 验证（可选）：
-- SELECT code, name, longitude, latitude, address FROM iot_equipment ORDER BY code;
