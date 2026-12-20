-- ============================================================
-- 2026-12-20：网关固件升级（固件管理 / 升级管理 / 升级历史）
-- 与 sql/sys-mysql.sql 末尾同名段落保持一致。
-- 表名严格使用用户指定的 sys_upgrade_hardware / sys_upgrade_record / sys_upgrade_record_step。
-- 菜单、产品绑定、角色 menu_ids 回填均为幂等。
-- 兼容 MySQL 5.6.51：sys_role.menu_ids 为 longtext JSON 字符串，不使用 JSON_* 函数。
-- 菜单按 perm/path 幂等复用现有 ID，避免与 admin-service DataInitializer 生成的 UUID 重复。
-- ============================================================
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `sys_upgrade_hardware` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `org_code` varchar(32) DEFAULT NULL COMMENT '归属机构编码；空=平台级固件',
  `firmware_type` tinyint NOT NULL COMMENT '固件类型：1-4G网关，2-工控网关，3-5G网关，4-其他网关',
  `app_type` tinyint NOT NULL COMMENT '协议 appType：1-4G，2-工控，3-5G，4-其他',
  `transfer_protocol` varchar(16) NOT NULL DEFAULT 'http' COMMENT '传输协议',
  `version` varchar(32) NOT NULL COMMENT '版本号',
  `differential` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否差分升级：0-否，1-是',
  `base_version` varchar(32) DEFAULT NULL COMMENT '差分升级基础版本号',
  `description` varchar(255) DEFAULT NULL COMMENT '固件描述',
  `file_path` varchar(512) DEFAULT NULL COMMENT '固件文件路径（/firmware/yyyy/MM/xxx.bin）',
  `file_url` varchar(512) DEFAULT NULL COMMENT '设备可访问的固件下载地址',
  `md5` varchar(33) DEFAULT NULL COMMENT '文件 MD5',
  `file_size` bigint DEFAULT NULL COMMENT '文件大小（字节）',
  `status` varchar(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_upgrade_hw_type_version` (`firmware_type`,`version`,`is_deleted`),
  KEY `idx_upgrade_hw_org` (`org_code`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='固件管理';

CREATE TABLE IF NOT EXISTS `sys_upgrade_record` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `org_code` varchar(32) DEFAULT NULL COMMENT '升级对象所属机构编码',
  `gateway_code` varchar(128) NOT NULL COMMENT '网关编码',
  `gateway_name` varchar(128) DEFAULT NULL COMMENT '网关名称快照',
  `firmware_id` varchar(36) NOT NULL COMMENT 'sys_upgrade_hardware.id',
  `upgrade_id` varchar(64) NOT NULL COMMENT '协议升级ID',
  `firmware_type` tinyint DEFAULT NULL COMMENT '固件类型快照',
  `app_type` tinyint DEFAULT NULL COMMENT '协议 appType 快照',
  `upgrade_type` tinyint NOT NULL DEFAULT '0' COMMENT '0-全量升级，1-差分升级',
  `source_version` varchar(32) DEFAULT NULL COMMENT '原始固件版本',
  `target_version` varchar(32) DEFAULT NULL COMMENT '目标固件版本',
  `transfer_protocol` varchar(16) DEFAULT NULL COMMENT '传输协议快照',
  `url` varchar(512) DEFAULT NULL COMMENT '下发给设备的下载地址',
  `md5` varchar(33) DEFAULT NULL COMMENT '固件 MD5 快照',
  `file_size` bigint DEFAULT NULL COMMENT '固件大小快照',
  `status` tinyint DEFAULT NULL COMMENT '原始协议状态：1-开始下载，2-下载成功，3-下载失败，4-升级开始，5-升级成功，6-升级失败',
  `status_text` varchar(32) DEFAULT NULL COMMENT '协议状态对应的中文描述',
  `percent` int DEFAULT '0' COMMENT '升级进度百分比',
  `event_id` int DEFAULT NULL COMMENT '关联 iot_gateway_command_log.event_id',
  `request_id` varchar(64) DEFAULT NULL COMMENT '幂等请求ID',
  `command_log_id` varchar(36) DEFAULT NULL COMMENT '关联 iot_gateway_command_log.id',
  `started_at` datetime(6) DEFAULT NULL COMMENT '升级开始时间',
  `finished_at` datetime(6) DEFAULT NULL COMMENT '升级结束时间（终态）',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_upgrade_record_upgrade_id` (`upgrade_id`),
  KEY `idx_upgrade_record_gateway` (`gateway_code`,`create_time`),
  KEY `idx_upgrade_record_org_status` (`org_code`,`status`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='升级记录';

CREATE TABLE IF NOT EXISTS `sys_upgrade_record_step` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `record_id` varchar(36) NOT NULL COMMENT 'sys_upgrade_record.id',
  `upgrade_id` varchar(64) DEFAULT NULL COMMENT '协议升级ID（冗余）',
  `gateway_code` varchar(128) DEFAULT NULL COMMENT '网关编码（冗余）',
  `seq` int NOT NULL DEFAULT '0' COMMENT '上报步骤序号',
  `status` tinyint NOT NULL COMMENT '原始协议状态',
  `status_text` varchar(32) DEFAULT NULL COMMENT '状态描述',
  `percent` int DEFAULT NULL COMMENT '上报进度百分比',
  `node_id` varchar(11) DEFAULT NULL COMMENT '协议 nodeId',
  `event_id` int DEFAULT NULL COMMENT '上行 eventId',
  `reported_at` datetime(6) DEFAULT NULL COMMENT '状态上报时间',
  `create_time` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_upgrade_step_record` (`record_id`,`seq`),
  KEY `idx_upgrade_step_upgrade` (`upgrade_id`,`reported_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='升级步骤';

-- 菜单：/production 下的 DIR + 三个 MENU + 按钮。
-- 按 perm/path 幂等复用现有 ID（admin-service DataInitializer 会先建菜单），不制造重复菜单。
INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f10',NULL,'2026-12-20 10:00:00.000000','Promotion','网关固件升级',NULL,'/production/gateway-firmware-upgrade',NULL,'27','ENABLED','DIR'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f11','production/gateway/firmware/firmwares','2026-12-20 10:00:00.000000','Files','固件管理',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/firmwares','production:gateway_firmware:firmware:page','10','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f12','production/gateway/firmware/upgrades','2026-12-20 10:00:00.000000','Upload','升级管理',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/upgrades','production:gateway_firmware:upgrade:page','20','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f13','production/gateway/firmware/upgrade-history','2026-12-20 10:00:00.000000','Clock','升级历史',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/upgrade-history','production:gateway_firmware:history:page','30','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f21',NULL,'2026-12-20 10:00:00.000000',NULL,'查看',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:view','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:view');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f22',NULL,'2026-12-20 10:00:00.000000',NULL,'新增',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:create','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:create');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f23',NULL,'2026-12-20 10:00:00.000000',NULL,'编辑',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:edit','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:edit');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f24',NULL,'2026-12-20 10:00:00.000000',NULL,'删除',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:delete','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:delete');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f25',NULL,'2026-12-20 10:00:00.000000',NULL,'升级下发',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:page' LIMIT 1),
       NULL,'production:gateway_firmware:upgrade:issue','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:issue');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f26',NULL,'2026-12-20 10:00:00.000000',NULL,'查看步骤',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:page' LIMIT 1),
       NULL,'production:gateway_firmware:history:view','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:view');

-- 菜单绑定 PRODUCTION 产品（整棵固件升级子树；按实际菜单 ID，兼容已存在的随机 UUID）
INSERT IGNORE INTO `sys_product_menu` (`id`,`product_id`,`menu_id`,`created_at`)
SELECT UUID(),CONVERT('83cb3b52-80ff-4f50-b116-479007b6a2b3' USING utf8mb4) COLLATE utf8mb4_unicode_ci,
       m.`id` COLLATE utf8mb4_unicode_ci,'2026-12-20 10:00:00.000000'
FROM `sys_menu` m
WHERE m.`path` = '/production/gateway-firmware-upgrade'
   OR m.`perm` IN ('production:gateway_firmware:firmware:page',
                   'production:gateway_firmware:upgrade:page',
                   'production:gateway_firmware:history:page',
                   'production:gateway_firmware:firmware:view',
                   'production:gateway_firmware:firmware:create',
                   'production:gateway_firmware:firmware:edit',
                   'production:gateway_firmware:firmware:delete',
                   'production:gateway_firmware:upgrade:issue',
                   'production:gateway_firmware:history:view');

-- 回填已分配 PRODUCTION 产品的机构管理员角色 menu_ids（MySQL 5.6 兼容，幂等）
DROP TEMPORARY TABLE IF EXISTS `tmp_upgrade_menu_ids`;
CREATE TEMPORARY TABLE `tmp_upgrade_menu_ids`
  (`id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL PRIMARY KEY);
INSERT INTO `tmp_upgrade_menu_ids` (`id`)
SELECT `id` FROM `sys_menu`
WHERE `path` = '/production/gateway-firmware-upgrade'
   OR `perm` IN ('production:gateway_firmware:firmware:page',
                 'production:gateway_firmware:upgrade:page',
                 'production:gateway_firmware:history:page',
                 'production:gateway_firmware:firmware:view',
                 'production:gateway_firmware:firmware:create',
                 'production:gateway_firmware:firmware:edit',
                 'production:gateway_firmware:firmware:delete',
                 'production:gateway_firmware:upgrade:issue',
                 'production:gateway_firmware:history:view');

DROP PROCEDURE IF EXISTS `sp_backfill_upgrade_menu_ids`;
DELIMITER $$
CREATE PROCEDURE `sp_backfill_upgrade_menu_ids`()
BEGIN
  DECLARE done INT DEFAULT 0;
  DECLARE mid VARCHAR(36);
  DECLARE cur CURSOR FOR SELECT `id` FROM `tmp_upgrade_menu_ids`;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;
  OPEN cur;
  read_loop: LOOP
    FETCH cur INTO mid;
    IF done = 1 THEN LEAVE read_loop; END IF;
    UPDATE `sys_role` r
      INNER JOIN `sys_org` o ON r.`code` = CONCAT('ORG_ADMIN_', o.`code`)
      INNER JOIN `sys_product_org` po
        ON po.`org_id` COLLATE utf8mb4_unicode_ci = o.`id` COLLATE utf8mb4_unicode_ci
       AND po.`product_id` COLLATE utf8mb4_unicode_ci =
           CONVERT('83cb3b52-80ff-4f50-b116-479007b6a2b3' USING utf8mb4) COLLATE utf8mb4_unicode_ci
    SET r.`menu_ids` = CONCAT(
      TRIM(TRAILING ']' FROM COALESCE(r.`menu_ids`, '[]')),
      IF(TRIM(TRAILING ']' FROM COALESCE(r.`menu_ids`, '[]')) IN ('[', ''), '', ','),
      '"', CONVERT(mid USING utf8mb4) COLLATE utf8mb4_general_ci, '"]'
    )
    WHERE FIND_IN_SET(
      CONVERT(mid USING utf8mb4) COLLATE utf8mb4_general_ci,
      CONVERT(REPLACE(REPLACE(REPLACE(REPLACE(COALESCE(r.`menu_ids`, '[]'), '[', ''), ']', ''), '"', ''), ' ', '')
              USING utf8mb4) COLLATE utf8mb4_general_ci) = 0;
  END LOOP;
  CLOSE cur;
END$$
DELIMITER ;
CALL `sp_backfill_upgrade_menu_ids`();
DROP PROCEDURE `sp_backfill_upgrade_menu_ids`;
DROP TEMPORARY TABLE `tmp_upgrade_menu_ids`;

-- 验证（可选）：
-- SHOW TABLES LIKE 'sys_upgrade_%';
-- SELECT COUNT(*) FROM sys_menu WHERE path='/production/gateway-firmware-upgrade'
--   OR perm LIKE 'production:gateway_firmware:%'; -- 应为 10
-- SELECT COUNT(*) FROM sys_product_menu WHERE product_id='83cb3b52-80ff-4f50-b116-479007b6a2b3'
--   AND menu_id IN (SELECT id FROM sys_menu WHERE path='/production/gateway-firmware-upgrade'
--                   OR perm LIKE 'production:gateway_firmware:%'); -- 应为 10
-- SELECT code, menu_ids FROM sys_role WHERE code LIKE 'ORG_ADMIN\_%'
--   AND FIND_IN_SET('8deae7f8-0769-413a-965d-898d21d91fac',
--       REPLACE(REPLACE(REPLACE(REPLACE(menu_ids,'[',''),']',''),'"',''),' ','')) > 0;
