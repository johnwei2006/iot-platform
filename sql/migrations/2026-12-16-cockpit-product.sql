-- 2026-12-16：新增独立产品「驾驶舱」
-- 产品编码 COCKPIT，根路径 /cockpit；菜单 /cockpit/map 指向 cockpit/index。
-- 说明：
--   1. 平台超管执行后即可在顶部产品导航看到「驾驶舱」。
--   2. 机构用户仍需在「系统管理 > 机构产品」中分配该产品；分配后由
--      syncOrgAdminRole 同步机构管理员角色的 menu_ids（与 AI 助手产品一致）。
--   3. INSERT IGNORE + 固定 UUID，可重复执行。

INSERT IGNORE INTO `sys_product` (`id`,`code`,`name`,`description`,`sort`,`status`,`built_in`,`created_at`) VALUES
('d9a1f000-0000-4000-8000-00000000c001','COCKPIT','驾驶舱','以卫星地图展示区域、装备、网关、节点及传感器数据曲线','6','ENABLED',1,'2026-12-16 18:00:00.000000');

INSERT IGNORE INTO `sys_menu` (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`) VALUES
('d9a1f000-0000-4000-8000-00000000c010',NULL,'2026-12-16 18:00:00.000000','Monitor','驾驶舱',NULL,'/cockpit',NULL,'6','ENABLED','DIR'),
('d9a1f000-0000-4000-8000-00000000c011','cockpit/index','2026-12-16 18:00:00.000000','DataAnalysis','中心运营驾驶舱','d9a1f000-0000-4000-8000-00000000c010','/cockpit/map','cockpit:map:page','10','ENABLED','MENU');

INSERT IGNORE INTO `sys_product_menu` (`id`,`product_id`,`menu_id`,`created_at`) VALUES
('d9a1f000-0000-4000-8000-00000000c021','d9a1f000-0000-4000-8000-00000000c001','d9a1f000-0000-4000-8000-00000000c010','2026-12-16 18:00:00.000000'),
('d9a1f000-0000-4000-8000-00000000c022','d9a1f000-0000-4000-8000-00000000c001','d9a1f000-0000-4000-8000-00000000c011','2026-12-16 18:00:00.000000');

-- 验证：
-- SELECT id, code, name, sort FROM sys_product WHERE code = 'COCKPIT';
-- SELECT id, name, path, component, perm FROM sys_menu WHERE id LIKE 'd9a1f000-0000-4000-8000-00000000c01%';
-- SELECT COUNT(*) FROM sys_product_menu WHERE product_id = 'd9a1f000-0000-4000-8000-00000000c001'; -- 应为 2
