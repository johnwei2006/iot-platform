-- ============================================================
-- 2026-12-16：装备管理（装备类型字典 + 装备实例 + 成员明细）
-- 幂等脚本，可重复执行。
--
-- 说明：
--   1. 六张 iot_equipment* 表与 sql/iot-mysql.sql 保持一致；
--      子表补充父表关联列 class_code / equipment_id。
--   2. 时间列统一使用 update_time（需求中的 udpate_time 为笔误）。
--   3. 不增加 is_deleted，删除采用物理删除；装备类型表不记录更新审计。
--   4. 菜单挂在「生产管理」/production 下，DIR + 两个 MENU + 按钮权限，
--      并绑定 PRODUCTION 产品；兼容 MySQL 5.6，不使用 JSON 函数。
-- ============================================================

-- 1. 装备类型字典
CREATE TABLE IF NOT EXISTS `iot_equipment_class` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `code` varchar(6) NOT NULL COMMENT '装备类型编码（6位，全局唯一）',
  `default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  `ui_page_name` varchar(128) DEFAULT NULL COMMENT '页面名称',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_class_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备类型字典（全局）';

CREATE TABLE IF NOT EXISTS `iot_equipment_class_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `class_code` varchar(6) NOT NULL COMMENT '装备类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_class_type` varchar(50) DEFAULT NULL COMMENT '传感器小类编码',
  `default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_class_sensor` (`class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备类型传感器定义';

CREATE TABLE IF NOT EXISTS `iot_equipment_class_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `class_code` varchar(6) NOT NULL COMMENT '装备类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_class_type` varchar(50) DEFAULT NULL COMMENT '控制设备小类编码',
  `default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_class_device` (`class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备类型控制设备定义';

-- 2. 装备实例与成员
CREATE TABLE IF NOT EXISTS `iot_equipment` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `class_code` varchar(6) NOT NULL COMMENT '装备类型编码',
  `code` varchar(50) NOT NULL COMMENT '装备编码',
  `name` varchar(128) DEFAULT NULL COMMENT '装备名称',
  `ui_page_name` varchar(128) DEFAULT NULL COMMENT '页面名称',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新人',
  `update_time` datetime(6) DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_code` (`code`),
  KEY `idx_equipment_org` (`org_code`),
  KEY `idx_equipment_class` (`class_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备实例';

CREATE TABLE IF NOT EXISTS `iot_equipment_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `equipment_id` varchar(36) NOT NULL COMMENT '装备ID',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_id` varchar(36) DEFAULT NULL COMMENT '传感器ID',
  `sensor_code` varchar(50) DEFAULT NULL COMMENT '传感器编码（复制自 iot_sensor.sensor_code）',
  `name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_sensor_equipment` (`equipment_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备传感器成员';

CREATE TABLE IF NOT EXISTS `iot_equipment_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `equipment_id` varchar(36) NOT NULL COMMENT '装备ID',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_id` varchar(36) DEFAULT NULL COMMENT '控制设备ID',
  `device_code` varchar(50) DEFAULT NULL COMMENT '设备编码（复制自 iot_device_ctrl.device_code）',
  `name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_device_equipment` (`equipment_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备控制设备成员';

-- 3. 装备管理菜单：/production 下的 DIR + 两个 MENU + 按钮
INSERT IGNORE INTO `sys_menu` VALUES
('d9a1f000-0000-4000-8000-000000000e10',NULL,'2026-12-16 10:00:00.000000','Tools','装备管理','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/equipment-manage',NULL,'70','ENABLED','DIR'),
('d9a1f000-0000-4000-8000-000000000e11','production/equipment/equipment-types','2026-12-16 10:00:00.000000','Files','装备类型管理','d9a1f000-0000-4000-8000-000000000e10','/production/equipment-types','production:equipment_type:page','10','ENABLED','MENU'),
('d9a1f000-0000-4000-8000-000000000e12','production/equipment/equipments','2026-12-16 10:00:00.000000','Box','装备管理','d9a1f000-0000-4000-8000-000000000e10','/production/equipments','production:equipment:page','20','ENABLED','MENU'),
('d9a1f000-0000-4000-8000-000000000e21',NULL,'2026-12-16 10:00:00.000000',NULL,'查看','d9a1f000-0000-4000-8000-000000000e11',NULL,'production:equipment_type:view','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e22',NULL,'2026-12-16 10:00:00.000000',NULL,'新增','d9a1f000-0000-4000-8000-000000000e11',NULL,'production:equipment_type:create','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e23',NULL,'2026-12-16 10:00:00.000000',NULL,'编辑','d9a1f000-0000-4000-8000-000000000e11',NULL,'production:equipment_type:edit','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e24',NULL,'2026-12-16 10:00:00.000000',NULL,'删除','d9a1f000-0000-4000-8000-000000000e11',NULL,'production:equipment_type:delete','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e31',NULL,'2026-12-16 10:00:00.000000',NULL,'查看','d9a1f000-0000-4000-8000-000000000e12',NULL,'production:equipment:view','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e32',NULL,'2026-12-16 10:00:00.000000',NULL,'新增','d9a1f000-0000-4000-8000-000000000e12',NULL,'production:equipment:create','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e33',NULL,'2026-12-16 10:00:00.000000',NULL,'编辑','d9a1f000-0000-4000-8000-000000000e12',NULL,'production:equipment:edit','0','ENABLED','BUTTON'),
('d9a1f000-0000-4000-8000-000000000e34',NULL,'2026-12-16 10:00:00.000000',NULL,'删除','d9a1f000-0000-4000-8000-000000000e12',NULL,'production:equipment:delete','0','ENABLED','BUTTON');

-- 4. 菜单绑定 PRODUCTION 产品（整棵装备子树）
INSERT IGNORE INTO `sys_product_menu` VALUES
('d9a1f000-0000-4000-8000-000000000f01','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e10','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f02','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e11','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f03','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e12','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f04','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e21','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f05','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e22','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f06','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e23','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f07','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e24','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f08','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e31','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f09','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e32','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f0a','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e33','2026-12-16 10:00:00.000000'),
('d9a1f000-0000-4000-8000-000000000f0b','83cb3b52-80ff-4f50-b116-479007b6a2b3','d9a1f000-0000-4000-8000-000000000e34','2026-12-16 10:00:00.000000');

-- 验证（可选）：
-- SELECT id, code, default_name FROM iot_equipment_class ORDER BY code;
-- SELECT id, name, path, component, perm, parent_id FROM sys_menu WHERE path LIKE '/production/equipment%';
-- SELECT COUNT(*) FROM sys_product_menu WHERE product_id = '83cb3b52-80ff-4f50-b116-479007b6a2b3' AND menu_id LIKE 'd9a1f000-0000-4000-8000-000000000e%';  -- 应为 11
