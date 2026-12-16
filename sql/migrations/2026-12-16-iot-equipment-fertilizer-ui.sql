-- 2026-12-16：装备详情个性化页面（水肥机）
-- 为「单通道水肥机」装备类型及其装备实例设置页面名称 ui_page_name='fertilizer'，
-- 前端装备详情页按 uiPageName 动态加载个性化界面
-- （web_vue3/src/views/iot/equipment/list/fertilizer.vue）。
-- 注：生产库（120.26.254.139）已通过界面设置生效（类型 000001 与实例均已为 fertilizer），
--     本脚本用于本地/新环境初始化。幂等：重复执行结果一致。
-- 执行前先确认命中行数：
--   SELECT code, default_name, ui_page_name FROM iot_equipment_class WHERE default_name='单通道水肥机';

UPDATE `iot_equipment_class`
SET `ui_page_name` = 'fertilizer'
WHERE `default_name` = '单通道水肥机' AND (`ui_page_name` IS NULL OR `ui_page_name` = '' OR `ui_page_name` <> 'fertilizer');

UPDATE `iot_equipment`
SET `ui_page_name` = 'fertilizer'
WHERE `class_code` = (SELECT `code` FROM `iot_equipment_class` WHERE `default_name` = '单通道水肥机' LIMIT 1)
  AND (`ui_page_name` IS NULL OR `ui_page_name` = '' OR `ui_page_name` <> 'fertilizer');

-- 验证：
-- SELECT code, default_name, ui_page_name FROM iot_equipment_class WHERE default_name='单通道水肥机';
-- SELECT code, name, ui_page_name FROM iot_equipment WHERE class_code=
--   (SELECT code FROM iot_equipment_class WHERE default_name='单通道水肥机' LIMIT 1);
