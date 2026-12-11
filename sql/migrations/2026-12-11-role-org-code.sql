-- ============================================================
-- 2026-12：角色归属机构（sys_role.org_code）+ 去内置 ORG_ADMIN + 数据权限功能移除
-- 幂等脚本，可重复执行。data_scopes 列保留但代码已全部移除（便于未来恢复）。
-- ============================================================

-- 1. sys_role 增加 org_code 列（已存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'org_code');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_role` ADD COLUMN `org_code` varchar(32) DEFAULT NULL COMMENT ''归属机构编码；NULL=平台级角色（如 SUPER_ADMIN）'' AFTER `code`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 存量机构专属管理员角色（ORG_ADMIN_<机构编码>）回填 org_code
UPDATE `sys_role`
SET `org_code` = SUBSTRING(`code`, CHAR_LENGTH('ORG_ADMIN_') + 1)
WHERE `code` LIKE 'ORG_ADMIN\_%' AND (`org_code` IS NULL OR `org_code` = '');

-- 3. 删除历史内置 ORG_ADMIN 角色（机构管理员角色现按机构各建一个 ORG_ADMIN_<机构编码>）
DELETE FROM `sys_role` WHERE `code` = 'ORG_ADMIN' AND `built_in` = 1;

-- 4. 检查仍持有内置 ORG_ADMIN 角色的用户（如有，需在管理后台为其分配本机构的
--    ORG_ADMIN_<机构编码> 角色，否则将失去机构管理员权限）：
-- SELECT id, username, org_code FROM sys_user WHERE JSON_CONTAINS(`roles`, '"ORG_ADMIN"');
