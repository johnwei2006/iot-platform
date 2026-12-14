-- ============================================================
-- 2026-12-15：视频管理（视频设备列表 / 视频监控）
-- 幂等脚本，可重复执行。
--
-- 说明：
--   1. 新建 iot_video 表（视频设备）。area_id 用 varchar(36) 对齐
--      iot_area.id 的 UUID，与 iot_gateway / iot_node / iot_sensor /
--      iot_device_ctrl 保持一致，才能复用区域筛选与关联查询。
--   2. 新增「视频管理」菜单（挂在「物联网」/iot 下），component 指向
--      iot/video/index（前端 views/iot/video/index.vue），单页双 Tab：
--      视频设备列表 / 视频监控。侧栏只渲染两级，故不再建 DIR 子菜单。
--   3. 菜单绑定 IOT 产品，存量机构管理员需在「机构产品」页重存一次，
--      由 syncOrgAdminRole 同步角色 menu_ids。
-- ============================================================

-- 1. 视频设备表
CREATE TABLE IF NOT EXISTS `iot_video` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `area_id` varchar(36) DEFAULT NULL COMMENT '关联区域ID（iot_area.id）',
  `camera_id` varchar(64) DEFAULT NULL COMMENT '厂商侧摄像头ID',
  `camera_name` varchar(128) NOT NULL COMMENT '设备名称',
  `source_code` varchar(64) DEFAULT NULL COMMENT '来源编码',
  `firm` tinyint NOT NULL DEFAULT 1 COMMENT '厂商：1=萤石(海康系) 2=乐橙(大华系)',
  `deviceserial` varchar(128) NOT NULL COMMENT '设备序列号',
  `channel` varchar(16) DEFAULT NULL COMMENT '通道号',
  `iscameratask` tinyint DEFAULT '0' COMMENT '是否为摄像头任务设备',
  `imageurl` varchar(512) DEFAULT NULL COMMENT '缩略图URL',
  `ishide` tinyint DEFAULT '0' COMMENT '是否隐藏',
  `longitude` varchar(15) DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) DEFAULT NULL COMMENT '纬度',
  `appkey` varchar(128) DEFAULT NULL COMMENT '厂商appKey（留档）',
  `sort` int DEFAULT '0' COMMENT '排序',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  `owner_user_id` varchar(36) DEFAULT NULL COMMENT '属主（SELF 数据权限）',
  PRIMARY KEY (`id`),
  KEY `idx_video_org` (`org_code`),
  KEY `idx_video_area` (`area_id`),
  KEY `idx_video_serial` (`deviceserial`),
  KEY `idx_video_owner` (`owner_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频设备';

-- 2. 「视频管理」菜单（父节点为 /iot 物联网目录）
INSERT IGNORE INTO `sys_menu` VALUES
('d9a1f000-0000-4000-8000-000000000010','iot/video/index','2026-12-15 10:00:00.000000','VideoCamera','视频管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/video','iot:video:page','78','ENABLED','MENU');

-- 3. 菜单绑定 IOT 产品
INSERT IGNORE INTO `sys_product_menu` VALUES
('d9a1f000-0000-4000-8000-000000000011','00000000-0000-0000-0000-000000000003','d9a1f000-0000-4000-8000-000000000010','2026-12-15 10:00:00.000000');

-- 4. 样例视频设备（缩略图用占位图；生产可由运维按真实设备替换）
INSERT IGNORE INTO `iot_video` VALUES
('d9a1f000-0000-4000-8000-000000000101','000001',NULL,NULL,'东门摄像头','demo-ys-01',1,'G10890880','1',0,NULL,0,'116.399145','39.909921',NULL,1,NULL,'2026-12-15 10:00:00.000000',NULL,NULL,0,NULL),
('d9a1f000-0000-4000-8000-000000000102','000001',NULL,NULL,'西侧大棚摄像头','demo-ys-02',1,'G10890965','1',0,NULL,0,'116.398000','39.910500',NULL,2,NULL,'2026-12-15 10:00:00.000000',NULL,NULL,0,NULL),
('d9a1f000-0000-4000-8000-000000000103','000002',NULL,NULL,'北门摄像头','demo-lc-01',2,'LC2024DEMO01','1',0,NULL,0,'116.400000','39.909000',NULL,3,NULL,'2026-12-15 10:00:00.000000',NULL,NULL,0,NULL),
('d9a1f000-0000-4000-8000-000000000104','000002',NULL,NULL,'育苗区摄像头','demo-lc-02',2,'LC2024DEMO02','2',0,NULL,0,'116.401000','39.908000',NULL,4,NULL,'2026-12-15 10:00:00.000000',NULL,NULL,0,NULL);

-- 验证（可选）：
-- SELECT id, camera_name, firm, deviceserial, channel FROM iot_video ORDER BY sort;
-- SELECT id, name, path, component, perm FROM sys_menu WHERE path = '/iot/video';
