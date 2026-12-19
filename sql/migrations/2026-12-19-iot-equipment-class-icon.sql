-- ============================================================
-- 2026-12-19：装备类型增加分布图图标配置字段
-- 图标按装备类型设置，分布图地图 marker 按类型使用不同图标。
-- 说明：
--   iot_equipment_class 增加 icon（varchar(64)），保存前端预设图标 key。
--   存量类型保持 NULL，前端按类型编码自动分配不同图标，无需补数据。
-- 幂等脚本，可重复执行（兼容 MySQL 5.6，不使用 JSON 函数）。
-- ============================================================

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'iot_equipment_class' AND COLUMN_NAME = 'icon');
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `iot_equipment_class` ADD COLUMN `icon` varchar(64) DEFAULT NULL COMMENT ''地图图标 key（空则按类型编码自动分配）'' AFTER `ui_page_name`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 验证（可选）：
-- SELECT code, default_name, icon FROM iot_equipment_class ORDER BY code;
