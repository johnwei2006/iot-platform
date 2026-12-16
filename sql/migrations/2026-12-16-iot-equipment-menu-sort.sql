-- 2026-12-16：装备管理一级菜单排序调整
-- 将「装备管理」DIR（/production/equipment-manage）移到「设备控制」（sort=60）之后。
-- 注意：sys_menu.sort 为字符串且按字典序比较，必须使用两位数值（70），
--       不能用三位数（如 100 会排在 25 之前）。
UPDATE `sys_menu` SET `sort` = '70'
WHERE `id` = 'd9a1f000-0000-4000-8000-000000000e10' AND `path` = '/production/equipment-manage';
