-- ============================================================
-- 2026-12-24：装备管理引入「装备部件」层级
-- 类型侧：装备类型 → 部件类型(iot_equipment_part_class) → 部件类型下的传感器/控制设备规格
-- 实例侧：装备 → 部件实例(iot_equipment_part) → 部件下的传感器/控制设备成员
-- 说明：
--   1. 四张新表 + 两张重建表（老表 iot_equipment_class_sensor/device、
--      iot_equipment_sensor/device 数据迁入后重命名备份，不删除，可回滚）。
--   2. 成员表同时存 part_id（部件实例 id）与 part_class_code（部件类型编码）。
--   3. 存量迁移：每个装备类型自动生成默认部件类型 CONCAT(code,'01')（默认名「主机」），
--      每个装备自动生成默认部件实例，原规格/成员整体挂到默认部件下。
--   4. 菜单与权限点不变。
--   5. 幂等脚本，可重复执行（兼容 MySQL 5.6，不使用 JSON 函数）。
-- ============================================================

-- 1. 新建部件类型字典与规格表
CREATE TABLE IF NOT EXISTS `iot_equipment_part_class` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `equipment_class_code` varchar(6) NOT NULL COMMENT '所属装备类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码（2-8位，全局唯一）',
  `part_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `create_time` datetime(6) DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_equipment_part_class_code` (`part_class_code`),
  KEY `idx_eq_part_class` (`equipment_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型字典（全局）';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_class_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_class_type` varchar(50) DEFAULT NULL COMMENT '传感器小类编码',
  `sensor_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_eq_part_class_sensor` (`part_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型传感器定义';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_class_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_class_type` varchar(50) DEFAULT NULL COMMENT '控制设备小类编码',
  `device_default_name` varchar(128) DEFAULT NULL COMMENT '默认名称',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_eq_part_class_device` (`part_class_code`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件类型控制设备定义';

-- 2. 新建部件实例与成员表
CREATE TABLE IF NOT EXISTS `iot_equipment_part` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_class_code` varchar(8) NOT NULL COMMENT '部件类型编码',
  `equipment_class_code` varchar(6) NOT NULL COMMENT '装备类型编码（冗余，便于回查）',
  `equipment_id` varchar(36) NOT NULL COMMENT '装备ID',
  `seq` int DEFAULT '0' COMMENT '排序',
  `part_name` varchar(128) DEFAULT NULL COMMENT '部件名称（支持修改）',
  PRIMARY KEY (`id`),
  KEY `idx_equipment_part_equipment` (`equipment_id`,`seq`),
  KEY `idx_equipment_part_class` (`part_class_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件实例';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_sensor` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_id` varchar(36) NOT NULL COMMENT '部件实例ID',
  `part_class_code` varchar(8) DEFAULT NULL COMMENT '部件类型编码（冗余，便于回查）',
  `seq` int DEFAULT '0' COMMENT '排序',
  `sensor_id` varchar(36) DEFAULT NULL COMMENT '传感器ID',
  `sensor_code` varchar(50) DEFAULT NULL COMMENT '传感器编码（复制自 iot_sensor.sensor_code）',
  `sensor_name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_part_sensor` (`part_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件传感器成员';

CREATE TABLE IF NOT EXISTS `iot_equipment_part_device` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `part_id` varchar(36) NOT NULL COMMENT '部件实例ID',
  `part_class_code` varchar(8) DEFAULT NULL COMMENT '部件类型编码（冗余，便于回查）',
  `seq` int DEFAULT '0' COMMENT '排序',
  `device_id` varchar(36) DEFAULT NULL COMMENT '控制设备ID',
  `device_code` varchar(50) DEFAULT NULL COMMENT '设备编码（复制自 iot_device_ctrl.device_code）',
  `device_name` varchar(128) DEFAULT NULL COMMENT '成员名称',
  PRIMARY KEY (`id`),
  KEY `idx_eq_part_device` (`part_id`,`seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='装备部件控制设备成员';

-- 3. 存量迁移：每个装备类型生成默认部件类型（part_class_code = CONCAT(code,'01)）
INSERT IGNORE INTO `iot_equipment_part_class`
  (`id`, `equipment_class_code`, `seq`, `part_class_code`, `part_default_name`, `create_by`, `create_time`)
SELECT UUID(), c.`code`, 1, CONCAT(c.`code`, '01'), '主机', NULL, NOW(6)
FROM `iot_equipment_class` c;

-- 4. 存量迁移：装备类型传感器规格 → 默认部件类型规格（老表存在才执行）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_sensor');
SET @sql = IF(@old_exists > 0,
  'INSERT IGNORE INTO `iot_equipment_part_class_sensor` (`id`, `part_class_code`, `seq`, `sensor_class_type`, `sensor_default_name`) '
  'SELECT UUID(), CONCAT(s.`class_code`, ''01''), s.`seq`, s.`sensor_class_type`, s.`default_name` FROM `iot_equipment_class_sensor` s',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 5. 存量迁移：装备类型控制设备规格 → 默认部件类型规格（老表存在才执行）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_device');
SET @sql = IF(@old_exists > 0,
  'INSERT IGNORE INTO `iot_equipment_part_class_device` (`id`, `part_class_code`, `seq`, `device_class_type`, `device_default_name`) '
  'SELECT UUID(), CONCAT(d.`class_code`, ''01''), d.`seq`, d.`device_class_type`, d.`default_name` FROM `iot_equipment_class_device` d',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 6. 存量迁移：每个装备生成默认部件实例
INSERT INTO `iot_equipment_part`
  (`id`, `part_class_code`, `equipment_class_code`, `equipment_id`, `seq`, `part_name`)
SELECT UUID(), CONCAT(e.`class_code`, '01'), e.`class_code`, e.`id`, 1, '主机'
FROM `iot_equipment` e
WHERE NOT EXISTS (
  SELECT 1 FROM `iot_equipment_part` p
  WHERE p.`equipment_id` = e.`id` AND p.`part_class_code` = CONCAT(e.`class_code`, '01'));

-- 7. 存量迁移：装备传感器成员 → 默认部件下的传感器成员（老表存在才执行）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_sensor');
SET @sql = IF(@old_exists > 0,
  'INSERT INTO `iot_equipment_part_sensor` (`id`, `part_id`, `part_class_code`, `seq`, `sensor_id`, `sensor_code`, `sensor_name`) '
  'SELECT UUID(), p.`id`, p.`part_class_code`, s.`seq`, s.`sensor_id`, s.`sensor_code`, s.`name` '
  'FROM `iot_equipment_sensor` s '
  'JOIN `iot_equipment` e ON e.`id` = s.`equipment_id` '
  'JOIN `iot_equipment_part` p ON p.`equipment_id` = e.`id` AND p.`part_class_code` = CONCAT(e.`class_code`, ''01'') '
  'WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_sensor` ps '
  '  WHERE ps.`part_id` = p.`id` AND ps.`seq` = s.`seq` AND ps.`sensor_code` <=> s.`sensor_code`)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 8. 存量迁移：装备控制设备成员 → 默认部件下的控制设备成员（老表存在才执行）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_device');
SET @sql = IF(@old_exists > 0,
  'INSERT INTO `iot_equipment_part_device` (`id`, `part_id`, `part_class_code`, `seq`, `device_id`, `device_code`, `device_name`) '
  'SELECT UUID(), p.`id`, p.`part_class_code`, d.`seq`, d.`device_id`, d.`device_code`, d.`name` '
  'FROM `iot_equipment_device` d '
  'JOIN `iot_equipment` e ON e.`id` = d.`equipment_id` '
  'JOIN `iot_equipment_part` p ON p.`equipment_id` = e.`id` AND p.`part_class_code` = CONCAT(e.`class_code`, ''01'') '
  'WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_device` pd '
  '  WHERE pd.`part_id` = p.`id` AND pd.`seq` = d.`seq` AND pd.`device_code` <=> d.`device_code`)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 9. 老表重命名备份（老表存在且备份表不存在才执行；iot_equipment_class / iot_equipment 不动）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_sensor');
SET @bak_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_sensor_bak_20261224');
SET @sql = IF(@old_exists > 0 AND @bak_exists = 0,
  'RENAME TABLE `iot_equipment_class_sensor` TO `iot_equipment_class_sensor_bak_20261224`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_device');
SET @bak_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class_device_bak_20261224');
SET @sql = IF(@old_exists > 0 AND @bak_exists = 0,
  'RENAME TABLE `iot_equipment_class_device` TO `iot_equipment_class_device_bak_20261224`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_sensor');
SET @bak_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_sensor_bak_20261224');
SET @sql = IF(@old_exists > 0 AND @bak_exists = 0,
  'RENAME TABLE `iot_equipment_sensor` TO `iot_equipment_sensor_bak_20261224`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_device');
SET @bak_exists = (SELECT COUNT(*) FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_device_bak_20261224');
SET @sql = IF(@old_exists > 0 AND @bak_exists = 0,
  'RENAME TABLE `iot_equipment_device` TO `iot_equipment_device_bak_20261224`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 验证（可选）：
-- SELECT COUNT(*) FROM iot_equipment_part_class;                          -- 应等于 iot_equipment_class 行数
-- SELECT COUNT(*) FROM iot_equipment_part;                                -- 应等于 iot_equipment 行数
-- SELECT COUNT(*) FROM iot_equipment_part_sensor;                         -- 应等于备份表 iot_equipment_sensor_bak_20261224 行数
-- SELECT COUNT(*) FROM iot_equipment_part_device;                         -- 应等于备份表 iot_equipment_device_bak_20261224 行数
