-- ============================================================
-- 2026-12-20：视频管理业务流程打通
-- 幂等脚本，可重复执行。兼容生产 MySQL 5.6.51。
--
-- 1. iot_video_credential：按机构 + 厂商保存云平台凭证，
--    优先于 application.yml 的全局默认凭证。
-- 2. iot_video_preset：视频预置点，参考旧系统 video_camera_defense。
-- 3. 不新增菜单/权限点：写操作仍复用 iot:video:page。
-- ============================================================

CREATE TABLE IF NOT EXISTS `iot_video_credential` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(64) NOT NULL COMMENT '归属机构',
  `firm` tinyint NOT NULL COMMENT '厂商：1=萤石 2=乐橙',
  `app_key` varchar(128) NOT NULL COMMENT '开放平台 appKey/appId',
  `app_secret` varchar(256) NOT NULL COMMENT '开放平台 appSecret',
  `sort` int DEFAULT '0' COMMENT '排序',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_video_credential_org` (`org_code`),
  KEY `idx_video_credential_firm` (`firm`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频云平台机构凭证';

CREATE TABLE IF NOT EXISTS `iot_video_preset` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `video_id` varchar(36) NOT NULL COMMENT '视频设备ID',
  `org_code` varchar(64) DEFAULT NULL COMMENT '归属机构',
  `preset_index` int NOT NULL COMMENT '预置点序号',
  `preset_name` varchar(128) DEFAULT NULL COMMENT '预置点名称',
  `imageurl` varchar(512) DEFAULT NULL COMMENT '预置点抓图URL',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_video_preset_video` (`video_id`),
  KEY `idx_video_preset_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='视频预置点';

-- 验证：
-- SHOW TABLES LIKE 'iot_video_credential';
-- SHOW TABLES LIKE 'iot_video_preset';
