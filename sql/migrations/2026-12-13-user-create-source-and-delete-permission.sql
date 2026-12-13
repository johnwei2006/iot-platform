-- ============================================================
-- 2026-12-13：用户来源字段、用户删除权限点
-- 幂等脚本，可重复执行。
-- create_source: SUPER_ADMIN / ORG_ADMIN / WECHAT / SYSTEM / UNKNOWN
-- 历史数据按当前角色回填：ORG_ADMIN_* 视为超管创建，SUPER_ADMIN 视为系统创建。
-- ============================================================

-- 1. sys_user 增加 create_by / create_source（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'create_by');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_user` ADD COLUMN `create_by` varchar(64) DEFAULT NULL COMMENT ''创建人账号/subject'' AFTER `username`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'create_source');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_user` ADD COLUMN `create_source` varchar(32) DEFAULT ''UNKNOWN'' COMMENT ''创建来源: SUPER_ADMIN/ORG_ADMIN/WECHAT/SYSTEM/UNKNOWN'' AFTER `create_by`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 历史回填（仅处理仍为 UNKNOWN 的账号）
UPDATE `sys_user`
SET `create_source` = 'SUPER_ADMIN', `create_by` = 'migration'
WHERE (`create_source` IS NULL OR `create_source` = 'UNKNOWN')
  AND `roles` LIKE '%ORG_ADMIN%';

UPDATE `sys_user`
SET `create_source` = 'SYSTEM', `create_by` = 'system'
WHERE (`create_source` IS NULL OR `create_source` = 'UNKNOWN')
  AND `roles` LIKE '%SUPER_ADMIN%';

-- 3. 用户管理页删除按钮权限点（挂在“用户管理”菜单下）
INSERT IGNORE INTO `sys_menu` VALUES
('d9a1f000-0000-4000-8000-000000000001',NULL,'2026-12-13 18:30:00.000000',NULL,'删除用户','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:delete','0','ENABLED','BUTTON');

-- 4. 删除按钮绑定 SYS 产品
INSERT IGNORE INTO `sys_product_menu` VALUES
('d9a1f000-0000-4000-8000-000000000002','00000000-0000-0000-0000-000000000001','d9a1f000-0000-4000-8000-000000000001','2026-12-13 18:30:00.000000');
