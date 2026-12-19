-- 2026-12-19：物联网「装备详情」菜单改为「装备分布」。
-- 菜单路径与权限点保持不变，仅更新显示名与组件；原装备详情已迁到前端静态路由 /iot/equipment-view/:id。
SET NAMES utf8mb4;
UPDATE sys_menu
SET name = '装备分布',
    component = 'iot/equipment/equipment-distribution'
WHERE id = 'e3a1f000-0000-4000-8000-000000000112';
