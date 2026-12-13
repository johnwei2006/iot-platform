-- ============================================================
-- 2026-12：带机构 id 的表在 org_id 后补机构编码列（org_code，创建时随 org_id 带出）
-- 盘点结论：
--   sys_user            已有 org_code（无需处理）
--   sys_product_org     有 org_id 无 org_code → 本次新增
--   sys_parameter_org   有 org_id 无 org_code → 本次新增
--   iot_* 各表          均只存 org_code（无 org_id，无需处理）
-- 幂等脚本，可重复执行。
-- ============================================================

-- 1. sys_product_org 增加 org_code（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_product_org' AND COLUMN_NAME = 'org_code');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_product_org` ADD COLUMN `org_code` varchar(32) DEFAULT NULL COMMENT ''机构编码（创建时随 org_id 带出）'' AFTER `org_id`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. sys_product_org 存量回填（JOIN sys_org；表排序规则不同，显式 COLLATE 避免 mix 错误）
UPDATE `sys_product_org` p
JOIN `sys_org` o ON o.`id` = p.`org_id` COLLATE utf8mb4_general_ci
SET p.`org_code` = o.`code`
WHERE p.`org_code` IS NULL OR p.`org_code` = '';

-- 3. sys_parameter_org 增加 org_code（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_parameter_org' AND COLUMN_NAME = 'org_code');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_parameter_org` ADD COLUMN `org_code` varchar(32) DEFAULT NULL COMMENT ''机构编码（创建时随 org_id 带出）'' AFTER `org_id`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4. sys_parameter_org 存量回填（JOIN sys_org）
UPDATE `sys_parameter_org` p
JOIN `sys_org` o ON o.`id` = p.`org_id`
SET p.`org_code` = o.`code`
WHERE p.`org_code` IS NULL OR p.`org_code` = '';

-- 验证（可选）：
-- SELECT COUNT(*) FROM sys_product_org WHERE org_code IS NULL AND org_id IS NOT NULL;
-- SELECT COUNT(*) FROM sys_parameter_org WHERE org_code IS NULL;
