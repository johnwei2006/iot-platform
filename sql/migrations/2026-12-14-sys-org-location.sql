-- ============================================================
-- 2026-12：机构表补位置字段（经度/纬度），供「新增机构时地图选点」与
--          「所有地图默认定位到所属机构」使用。
-- 说明：
--   sys_org 增加 longitude / latitude（varchar(15)，与 iot_gateway /
--   iot_node / iot_device_ctrl 的经纬度字段保持一致）。
--   存量机构不臆造坐标，保持 NULL —— 地图会回退到默认中心并提示
--   「当前机构未设置位置」，由管理员在机构编辑里补录。
-- 幂等脚本，可重复执行。
-- ============================================================

-- 1. sys_org 增加 longitude（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_org' AND COLUMN_NAME = 'longitude');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_org` ADD COLUMN `longitude` varchar(15) DEFAULT NULL COMMENT ''经度'' AFTER `phone`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. sys_org 增加 latitude（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_org' AND COLUMN_NAME = 'latitude');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_org` ADD COLUMN `latitude` varchar(15) DEFAULT NULL COMMENT ''纬度'' AFTER `longitude`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 验证（可选）：
-- SELECT code, name, longitude, latitude FROM sys_org ORDER BY code;
