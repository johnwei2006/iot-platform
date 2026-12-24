-- ============================================================
-- 2026-12-24：臭氧机（IA100G）增加 4 个部件类型并迁移存量成员
--   制氧机 OXYGEN   ：传感器 氧气浓度/氧气流量/氧气压力；控制设备 制氧机
--   冷水机 CHILLER  ：传感器 冷却水压力/冷水进水温度/冷水出水温度/冷却水流量；
--                      控制设备 冷水机、冷水温度设定
--   臭氧发生器 OZONE：传感器 臭氧浓度/臭氧产量；控制设备 臭氧浓度设定
--   电源   POWER   ：传感器 电源电压/电源电流/电源频率；控制设备 臭氧发生器电源
-- 其余成员（水流开关/环境温湿度/功率/运行状态/累计运行/工作电流；
--   风扇/工作模式/PID/工作电流设定/消音/清除报警/单机调试）留在主机 IA100G01。
-- 兼容 MySQL 5.6；幂等，可重复执行。仅面向 IA100G 类型与现存实例
-- （成员按 sensor_code/device_code 精确匹配，本脚本为一次性数据迁移）。
-- ============================================================
SET NAMES utf8mb4;

-- 1) 部件类型（part_class_code 全局唯一）
INSERT IGNORE INTO `iot_equipment_part_class`
  (`id`, `equipment_class_code`, `seq`, `part_class_code`, `part_default_name`, `create_by`, `create_time`)
SELECT UUID(), 'IA100G', 2, 'OXYGEN', '制氧机', NULL, NOW(6)
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_class` WHERE `part_class_code` = 'OXYGEN');
INSERT IGNORE INTO `iot_equipment_part_class`
  (`id`, `equipment_class_code`, `seq`, `part_class_code`, `part_default_name`, `create_by`, `create_time`)
SELECT UUID(), 'IA100G', 3, 'CHILLER', '冷水机', NULL, NOW(6)
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_class` WHERE `part_class_code` = 'CHILLER');
INSERT IGNORE INTO `iot_equipment_part_class`
  (`id`, `equipment_class_code`, `seq`, `part_class_code`, `part_default_name`, `create_by`, `create_time`)
SELECT UUID(), 'IA100G', 4, 'OZONE', '臭氧发生器', NULL, NOW(6)
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_class` WHERE `part_class_code` = 'OZONE');
INSERT IGNORE INTO `iot_equipment_part_class`
  (`id`, `equipment_class_code`, `seq`, `part_class_code`, `part_default_name`, `create_by`, `create_time`)
SELECT UUID(), 'IA100G', 5, 'POWER', '电源', NULL, NOW(6)
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `iot_equipment_part_class` WHERE `part_class_code` = 'POWER');

-- 2) 部件类型传感器规格
INSERT IGNORE INTO `iot_equipment_part_class_sensor`
  (`id`, `part_class_code`, `seq`, `sensor_class_type`, `sensor_default_name`)
VALUES
  ('pcsen-oxy-1', 'OXYGEN', 1, '5701', '氧气浓度'),
  ('pcsen-oxy-2', 'OXYGEN', 2, '4301', '氧气流量'),
  ('pcsen-oxy-3', 'OXYGEN', 3, '4501', '氧气压力'),
  ('pcsen-chl-1', 'CHILLER', 1, '4501', '冷却水压力'),
  ('pcsen-chl-2', 'CHILLER', 2, '2001', '冷水进水温度'),
  ('pcsen-chl-3', 'CHILLER', 3, '2001', '冷水出水温度'),
  ('pcsen-chl-4', 'CHILLER', 4, '4301', '冷却水流量'),
  ('pcsen-ozn-1', 'OZONE', 1, '5301', '臭氧浓度'),
  ('pcsen-ozn-2', 'OZONE', 2, '5311', '臭氧产量'),
  ('pcsen-pwr-1', 'POWER', 1, '9901', '电源电压'),
  ('pcsen-pwr-2', 'POWER', 2, '9911', '电源电流'),
  ('pcsen-pwr-3', 'POWER', 3, '9931', '电源频率');

-- 3) 部件类型控制设备规格
INSERT IGNORE INTO `iot_equipment_part_class_device`
  (`id`, `part_class_code`, `seq`, `device_class_type`, `device_default_name`)
VALUES
  ('pcdev-oxy-1', 'OXYGEN', 1, '9901', '制氧机'),
  ('pcdev-chl-1', 'CHILLER', 1, '9901', '冷水机'),
  ('pcdev-chl-2', 'CHILLER', 2, '9305', '冷水温度设定'),
  ('pcdev-ozn-1', 'OZONE', 1, '9303', '臭氧浓度设定'),
  ('pcdev-pwr-1', 'POWER', 1, '9901', '臭氧发生器电源');

-- 4) 每台 IA100G 装备生成 4 个部件实例
INSERT INTO `iot_equipment_part`
  (`id`, `part_class_code`, `equipment_class_code`, `equipment_id`, `seq`, `part_name`)
SELECT UUID(), pc.`part_class_code`, 'IA100G', e.`id`, pc.`seq`, pc.`part_default_name`
FROM `iot_equipment` e
JOIN `iot_equipment_part_class` pc ON pc.`equipment_class_code` = 'IA100G'
  AND pc.`part_class_code` IN ('OXYGEN', 'CHILLER', 'OZONE', 'POWER')
WHERE e.`class_code` = 'IA100G'
  AND NOT EXISTS (
    SELECT 1 FROM `iot_equipment_part` p
    WHERE p.`equipment_id` = e.`id` AND p.`part_class_code` = pc.`part_class_code`);

-- 5) 迁移传感器成员到对应部件（精确编码 + FIELD() 定新序）
UPDATE `iot_equipment_part_sensor` ps
JOIN `iot_equipment_part` src ON src.`id` = ps.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'OXYGEN'
SET ps.`part_id` = dst.`id`,
    ps.`seq` = FIELD(ps.`sensor_code`,
      's_TPP1031_IA100G001_oxygenConcentration',
      's_TPP1031_IA100G001_oxygenFlow',
      's_TPP1031_IA100G001_oxygenPressure')
WHERE src.`part_class_code` = 'IA100G01'
  AND ps.`sensor_code` IN (
    's_TPP1031_IA100G001_oxygenConcentration',
    's_TPP1031_IA100G001_oxygenFlow',
    's_TPP1031_IA100G001_oxygenPressure');

UPDATE `iot_equipment_part_sensor` ps
JOIN `iot_equipment_part` src ON src.`id` = ps.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'CHILLER'
SET ps.`part_id` = dst.`id`,
    ps.`seq` = FIELD(ps.`sensor_code`,
      's_TPP1031_IA100G001_coolPressure',
      's_TPP1031_IA100G001_coolInTemp',
      's_TPP1031_IA100G001_coolOutTemp',
      's_TPP1031_IA100G001_coolFlow')
WHERE src.`part_class_code` = 'IA100G01'
  AND ps.`sensor_code` IN (
    's_TPP1031_IA100G001_coolPressure',
    's_TPP1031_IA100G001_coolInTemp',
    's_TPP1031_IA100G001_coolOutTemp',
    's_TPP1031_IA100G001_coolFlow');

UPDATE `iot_equipment_part_sensor` ps
JOIN `iot_equipment_part` src ON src.`id` = ps.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'OZONE'
SET ps.`part_id` = dst.`id`,
    ps.`seq` = FIELD(ps.`sensor_code`,
      's_TPP1031_IA100G001_ozoneConcentration',
      's_TPP1031_IA100G001_ozoneOutput')
WHERE src.`part_class_code` = 'IA100G01'
  AND ps.`sensor_code` IN (
    's_TPP1031_IA100G001_ozoneConcentration',
    's_TPP1031_IA100G001_ozoneOutput');

UPDATE `iot_equipment_part_sensor` ps
JOIN `iot_equipment_part` src ON src.`id` = ps.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'POWER'
SET ps.`part_id` = dst.`id`,
    ps.`seq` = FIELD(ps.`sensor_code`,
      's_TPP1031_IA100G001_powerVoltage',
      's_TPP1031_IA100G001_powerCurrent',
      's_TPP1031_IA100G001_powerFrequency')
WHERE src.`part_class_code` = 'IA100G01'
  AND ps.`sensor_code` IN (
    's_TPP1031_IA100G001_powerVoltage',
    's_TPP1031_IA100G001_powerCurrent',
    's_TPP1031_IA100G001_powerFrequency');

-- 6) 迁移控制设备成员到对应部件
UPDATE `iot_equipment_part_device` pd
JOIN `iot_equipment_part` src ON src.`id` = pd.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'OXYGEN'
SET pd.`part_id` = dst.`id`, pd.`seq` = 1
WHERE src.`part_class_code` = 'IA100G01'
  AND pd.`device_code` = 'c_TPP1031_IA100G001_oxygenGen';

UPDATE `iot_equipment_part_device` pd
JOIN `iot_equipment_part` src ON src.`id` = pd.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'CHILLER'
SET pd.`part_id` = dst.`id`,
    pd.`seq` = FIELD(pd.`device_code`,
      'c_TPP1031_IA100G001_cooler',
      'c_TPP1031_IA100G001_coolTempSetpoint')
WHERE src.`part_class_code` = 'IA100G01'
  AND pd.`device_code` IN (
    'c_TPP1031_IA100G001_cooler',
    'c_TPP1031_IA100G001_coolTempSetpoint');

UPDATE `iot_equipment_part_device` pd
JOIN `iot_equipment_part` src ON src.`id` = pd.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'OZONE'
SET pd.`part_id` = dst.`id`, pd.`seq` = 1
WHERE src.`part_class_code` = 'IA100G01'
  AND pd.`device_code` = 'c_TPP1031_IA100G001_ozoneSetpoint';

UPDATE `iot_equipment_part_device` pd
JOIN `iot_equipment_part` src ON src.`id` = pd.`part_id`
JOIN `iot_equipment` e ON e.`id` = src.`equipment_id` AND e.`class_code` = 'IA100G'
JOIN `iot_equipment_part` dst ON dst.`equipment_id` = src.`equipment_id` AND dst.`part_class_code` = 'POWER'
SET pd.`part_id` = dst.`id`, pd.`seq` = 1
WHERE src.`part_class_code` = 'IA100G01'
  AND pd.`device_code` = 'c_TPP1031_IA100G001_ozonePower';

-- 7) 主机剩余成员重排序（按当前 seq 顺序 1..n）
UPDATE `iot_equipment_part_sensor` ps JOIN (
  SELECT id, @r1 := @r1 + 1 AS rn
  FROM `iot_equipment_part_sensor`, (SELECT @r1 := 0) v
  WHERE `part_id` = (
    SELECT p.`id` FROM `iot_equipment_part` p
    JOIN `iot_equipment` e ON e.`id` = p.`equipment_id`
    WHERE e.`class_code` = 'IA100G' AND p.`part_class_code` = 'IA100G01')
  ORDER BY `seq`) t ON ps.`id` = t.`id`
SET ps.`seq` = t.`rn`;

UPDATE `iot_equipment_part_device` pd JOIN (
  SELECT id, @r2 := @r2 + 1 AS rn
  FROM `iot_equipment_part_device`, (SELECT @r2 := 0) v
  WHERE `part_id` = (
    SELECT p.`id` FROM `iot_equipment_part` p
    JOIN `iot_equipment` e ON e.`id` = p.`equipment_id`
    WHERE e.`class_code` = 'IA100G' AND p.`part_class_code` = 'IA100G01')
  ORDER BY `seq`) t ON pd.`id` = t.`id`
SET pd.`seq` = t.`rn`;

-- 8) 主机规格裁剪：挪走的成员不再作为主机槽位
DELETE FROM `iot_equipment_part_class_sensor`
WHERE `part_class_code` = 'IA100G01'
  AND `sensor_default_name` IN (
    '氧气浓度', '氧气流量', '氧气压力', '冷却水压力',
    '冷水进水温度', '冷水出水温度', '冷却水流量',
    '臭氧浓度', '臭氧产量', '电源电压', '电源电流', '电源频率');

DELETE FROM `iot_equipment_part_class_device`
WHERE `part_class_code` = 'IA100G01'
  AND `device_default_name` IN (
    '臭氧发生器电源', '制氧机', '冷水机', '冷水温度设定', '臭氧浓度设定');

-- 9) 主机规格重排序
UPDATE `iot_equipment_part_class_sensor` pcs JOIN (
  SELECT id, @r3 := @r3 + 1 AS rn
  FROM `iot_equipment_part_class_sensor`, (SELECT @r3 := 0) v
  WHERE `part_class_code` = 'IA100G01'
  ORDER BY `seq`) t ON pcs.`id` = t.`id`
SET pcs.`seq` = t.`rn`;

UPDATE `iot_equipment_part_class_device` pcd JOIN (
  SELECT id, @r4 := @r4 + 1 AS rn
  FROM `iot_equipment_part_class_device`, (SELECT @r4 := 0) v
  WHERE `part_class_code` = 'IA100G01'
  ORDER BY `seq`) t ON pcd.`id` = t.`id`
SET pcd.`seq` = t.`rn`;

-- 验证（可选）：
-- SELECT part_class_code, seq, part_name FROM iot_equipment_part p JOIN iot_equipment e
--   ON e.id=p.equipment_id WHERE e.class_code='IA100G' ORDER BY p.seq;
-- 每部件成员数应为：主机 7/7、制氧机 3/1、冷水机 4/2、臭氧发生器 2/1、电源 3/1。
