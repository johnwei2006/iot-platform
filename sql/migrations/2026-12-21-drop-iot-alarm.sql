-- 告警统一到 sys_message 并彻底删除 iot_alarm（幂等，可重复执行）
-- 说明：read_at 仍表示站内信已读；resolved_at 独立表示告警恢复，不复用 read_at。
-- 1) 扩展 sys_message 告警字段
SET @db_name = DATABASE();

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND column_name = 'device_id');
SET @ddl = IF(@col_exists = 0,
              'ALTER TABLE `sys_message` ADD COLUMN `device_id` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''告警设备编号'' AFTER `ref_id`',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND column_name = 'rule');
SET @ddl = IF(@col_exists = 0,
              'ALTER TABLE `sys_message` ADD COLUMN `rule` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''告警规则'' AFTER `device_id`',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND column_name = 'level');
SET @ddl = IF(@col_exists = 0,
              'ALTER TABLE `sys_message` ADD COLUMN `level` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''告警级别：INFO / WARN / ERROR'' AFTER `rule`',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND column_name = 'resolved_at');
SET @ddl = IF(@col_exists = 0,
              'ALTER TABLE `sys_message` ADD COLUMN `resolved_at` datetime(6) DEFAULT NULL COMMENT ''告警恢复时间；为空表示 OPEN'' AFTER `read_at`',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.statistics
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND index_name = 'idx_sys_msg_alarm');
SET @ddl = IF(@idx_exists = 0,
              'CREATE INDEX `idx_sys_msg_alarm` ON `sys_message` (`type`(8),`device_id`(64),`rule`(64),`resolved_at`)',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.statistics
                   WHERE table_schema = @db_name AND table_name = 'sys_message'
                     AND index_name = 'idx_sys_msg_alarm_status');
SET @ddl = IF(@idx_exists = 0,
              'CREATE INDEX `idx_sys_msg_alarm_status` ON `sys_message` (`type`,`resolved_at`)',
              'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) 迁移历史告警：优先归给 sysadmin，找不到则取任一用户，最后使用 system 占位。
SET @alarm_table_exists = (SELECT COUNT(*) FROM information_schema.tables
                           WHERE table_schema = @db_name AND table_name = 'iot_alarm');
SET @fallback_user = COALESCE(
        (SELECT `id` FROM `sys_user` WHERE `username` = 'sysadmin' LIMIT 1),
        (SELECT `id` FROM `sys_user` ORDER BY `created_at` LIMIT 1),
        'system');
SET @fallback_user = REPLACE(@fallback_user, '''', '''''');

-- 2a) 已存在的 ALARM 收件箱行回填告警列（历史行可能只有 ref_id），避免被 INSERT 去重跳过
SET @update_sql = IF(@alarm_table_exists > 0,
    'UPDATE `sys_message` s JOIN `iot_alarm` a '
    'ON s.`type` = ''ALARM'' AND (s.`id` = a.`id` OR s.`ref_id` = a.`id`) '
    'SET s.`device_id` = COALESCE(s.`device_id`, a.`device_id`), '
    's.`rule` = COALESCE(s.`rule`, a.`rule`), '
    's.`level` = COALESCE(s.`level`, a.`level`), '
    's.`content` = COALESCE(s.`content`, a.`message`), '
    's.`resolved_at` = COALESCE(s.`resolved_at`, a.`resolved_at`)',
    'SELECT 1');
PREPARE stmt FROM @update_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2b) 没有对应收件箱行的告警补插为 sys_message
SET @insert_sql = IF(@alarm_table_exists > 0,
    CONCAT(
        'INSERT IGNORE INTO `sys_message` ',
        '(`id`,`user_id`,`type`,`ref_id`,`device_id`,`rule`,`level`,`title`,`content`,`resolved_at`,`created_at`) ',
        'SELECT a.`id`, ''', @fallback_user, ''', ''ALARM'', a.`id`, a.`device_id`, a.`rule`, a.`level`, ',
        '''告警'', a.`message`, a.`resolved_at`, a.`created_at` ',
        'FROM `iot_alarm` a ',
        'WHERE NOT EXISTS (SELECT 1 FROM `sys_message` s ',
        'WHERE s.`id` = a.`id` OR (s.`type` = ''ALARM'' AND s.`ref_id` = a.`id`))'),
    'SELECT 1');
PREPARE stmt FROM @insert_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) 彻底删除旧表（不可逆；历史数据已迁移到 sys_message）
SET @drop_sql = IF(@alarm_table_exists > 0, 'DROP TABLE `iot_alarm`', 'SELECT 1');
PREPARE stmt FROM @drop_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
