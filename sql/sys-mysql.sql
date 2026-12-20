-- ================================================================
-- iot-platform 系统管理基线 SQL（新库初始化）
-- 来源：基于现有 iot-platform 库导出（2026-11-30），替代旧的 platform-mysql.sql
-- 内容：8 张 sys_* 表结构 + 基础种子数据（机构/角色/菜单/用户/产品/产品菜单/产品机构）
-- 说明：项目已移除 Liquibase，此文件即系统管理库的唯一建库基线；不含运行数据与审计事件。
-- 用法：mysql -uroot -p < sql/sys-mysql.sql
-- ================================================================
CREATE DATABASE IF NOT EXISTS `iot-platform` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE `iot-platform`;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `sys_auth_event` (
  `id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键(UUID)',
  `type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '事件类型：LOGIN_SUCCESS/LOGIN_FAILED/LOGOUT/REVOKE_ALL/REFRESH_REUSE/SSO_EXCHANGE',
  `user_id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `username` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `client_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `ip` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `detail` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `at` datetime(6) NOT NULL COMMENT '事件时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_auth_event_type` (`type`) USING BTREE,
  KEY `idx_auth_event_at` (`at`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='认证审计事件';
CREATE TABLE IF NOT EXISTS `sys_menu` (
  `id` varchar(36) NOT NULL,
  `component` varchar(255) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `icon` varchar(255) DEFAULT NULL,
  `name` varchar(255) DEFAULT NULL,
  `parent_id` varchar(36) DEFAULT NULL,
  `path` varchar(255) DEFAULT NULL,
  `perm` varchar(128) DEFAULT NULL,
  `sort` varchar(16) DEFAULT NULL,
  `status` varchar(16) DEFAULT NULL,
  `type` varchar(16) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKsi9um5tb4b5nfx4a9lj6xv84n` (`perm`),
  KEY `idx_sys_menu_parent_id` (`parent_id`),
  KEY `idx_sys_menu_path` (`path`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
CREATE TABLE IF NOT EXISTS `sys_org` (
  `id` varchar(36) NOT NULL,
  `code` varchar(32) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `leader` varchar(255) DEFAULT NULL,
  `name` varchar(255) DEFAULT NULL,
  `parent_code` varchar(32) DEFAULT NULL,
  `phone` varchar(255) DEFAULT NULL,
  `longitude` varchar(15) DEFAULT NULL COMMENT '经度',
  `latitude` varchar(15) DEFAULT NULL COMMENT '纬度',
  `sort` varchar(16) DEFAULT NULL,
  `status` varchar(16) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKd0hdxpm4xb96ylkkjhkbk7ntv` (`code`),
  KEY `idx_sys_org_parent_code` (`parent_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
CREATE TABLE IF NOT EXISTS `sys_product` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '产品编码（SYS/SCREEN/IOT/FARM，可扩展）',
  `name` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '产品名称',
  `description` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '产品说明',
  `sort` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT '0' COMMENT '排序',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
  `built_in` tinyint(1) NOT NULL DEFAULT '0' COMMENT '预置产品不可删除',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_product_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='产品主数据';
CREATE TABLE IF NOT EXISTS `sys_product_menu` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `product_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'sys_product.id',
  `menu_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'sys_menu.id',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_product_menu` (`product_id`,`menu_id`),
  KEY `idx_sys_product_menu_menu` (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='产品包含的菜单范围';
CREATE TABLE IF NOT EXISTS `sys_product_org` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `product_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'sys_product.id',
  `org_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'sys_org.id',
  `org_code` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '机构编码（创建时随 org_id 带出）',
  `sso_nav_name` varchar(128) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'SSO导航名称',
  `valid_from` datetime(6) DEFAULT NULL COMMENT '生效开始时间',
  `valid_to` datetime(6) DEFAULT NULL COMMENT '生效结束时间',
  `sso_nav_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'SSO导航URL',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT '正式' COMMENT '正式/停用',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_product_org` (`product_id`,`org_id`),
  KEY `idx_sys_product_org_org` (`org_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='机构已分配产品';
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id` varchar(36) NOT NULL,
  `built_in` bit(1) NOT NULL,
  `code` varchar(64) NOT NULL,
  `org_code` varchar(32) DEFAULT NULL COMMENT '归属机构编码；NULL=平台级角色（如 SUPER_ADMIN）',
  `created_at` datetime(6) DEFAULT NULL,
  `data_scopes` json DEFAULT NULL,
  `menu_ids` json DEFAULT NULL,
  `name` varchar(255) DEFAULT NULL,
  `status` varchar(16) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKplpigyqwsqfn7mn66npgf9ftp` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` varchar(36) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `data_scopes` json DEFAULT NULL,
  `last_login_at` datetime(6) DEFAULT NULL,
  `openid` varchar(128) DEFAULT NULL,
  `org_code` varchar(32) DEFAULT NULL,
  `org_id` varchar(36) DEFAULT NULL,
  `password_hash` varchar(255) DEFAULT NULL,
  `phone` varchar(64) DEFAULT NULL,
  `roles` json DEFAULT NULL,
  `status` varchar(16) DEFAULT NULL,
  `token_version` bigint NOT NULL,
  `unionid` varchar(128) DEFAULT NULL,
  `username` varchar(128) DEFAULT NULL,
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人账号/subject',
  `create_source` varchar(32) DEFAULT 'UNKNOWN' COMMENT '创建来源: SUPER_ADMIN/ORG_ADMIN/WECHAT/SYSTEM/UNKNOWN',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKhyqrs1xsho32oa9lq1ux86s62` (`openid`),
  UNIQUE KEY `UKpulp17fvich5aby4m0kc820h6` (`phone`),
  UNIQUE KEY `UK7eklfwvu8k4o0f56u71wixs2c` (`unionid`),
  UNIQUE KEY `UK51bvuyvihefoh4kp5syh2jpi4` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- Web 访问记录：末级菜单维度的用户访问流水
CREATE TABLE IF NOT EXISTS `sys_user_access` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL,
  `org_code` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '机构编码',
  `user_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '访问用户Id',
  `menu_id` varchar(36) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '末级菜单Id',
  `user_ip` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '用户设备IP',
  `address` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '访问地址',
  `updated_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 有效 JWT 会话注册表：一行一个 access token（jti），用于强制退出列表与校验
CREATE TABLE IF NOT EXISTS `sys_user_token_session` (
  `id` varchar(36) COLLATE utf8mb4_general_ci NOT NULL COMMENT 'access token jti',
  `user_id` varchar(36) COLLATE utf8mb4_general_ci NOT NULL COMMENT '用户Id',
  `username` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '账号',
  `org_code` varchar(20) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '机构编码',
  `client_id` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '客户端',
  `device_id` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '设备Id',
  `token_version` bigint NOT NULL DEFAULT 0 COMMENT '签发时用户tokenVersion',
  `user_ip` varchar(255) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '登录IP',
  `issued_at` datetime NOT NULL COMMENT '签发时间',
  `expires_at` datetime NOT NULL COMMENT '过期时间',
  `last_seen_at` datetime NOT NULL COMMENT '最近操作时间',
  `status` varchar(16) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/REVOKED/EXPIRED',
  `revoke_reason` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '撤销原因',
  `revoke_at` datetime DEFAULT NULL COMMENT '撤销时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_status` (`user_id`, `status`),
  KEY `idx_org_code` (`org_code`),
  KEY `idx_expires_at` (`expires_at`),
  KEY `idx_last_seen_at` (`last_seen_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- 参数模板：定义可配置项目
CREATE TABLE IF NOT EXISTS `sys_parameter` (
  `id` varchar(36) COLLATE utf8mb4_general_ci NOT NULL COMMENT '主键',
  `module` varchar(32) COLLATE utf8mb4_general_ci DEFAULT '1' COMMENT '参数所属产品模块编码（sys_product.code）',
  `code` varchar(20) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '参数编码',
  `name` varchar(50) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '参数名称',
  `type` tinyint(4) DEFAULT '0' COMMENT '0-布尔 1-数字 2-字符串 3-下拉选项 4-图片替换 5-地图缩放级别',
  `default_value` varchar(50) COLLATE utf8mb4_general_ci NOT NULL COMMENT '默认值',
  `is_system` tinyint(4) DEFAULT '0' COMMENT '1-系统级(机构锁定) 0-可配置 2-不展示给用户',
  PRIMARY KEY (`id`),
  UNIQUE KEY `parameter_code_IDX` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='参数模板';

-- 机构参数：新建机构时从模板复制；is_system=1 的参数锁定不可改
CREATE TABLE IF NOT EXISTS `sys_parameter_org` (
  `id` varchar(36) COLLATE utf8mb4_general_ci NOT NULL COMMENT '主键',
  `org_id` varchar(36) COLLATE utf8mb4_general_ci NOT NULL COMMENT 'sys_org.id',
  `org_code` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '机构编码（创建时随 org_id 带出）',
  `parameter_code` varchar(20) COLLATE utf8mb4_general_ci NOT NULL COMMENT 'sys_parameter.code',
  `module` varchar(32) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '产品模块编码',
  `value` varchar(200) COLLATE utf8mb4_general_ci NOT NULL DEFAULT '' COMMENT '机构参数值',
  `updated_by` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '最后修改人',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_parameter_org` (`org_id`, `parameter_code`),
  KEY `idx_parameter_org_code` (`parameter_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='机构参数';

INSERT IGNORE INTO `sys_parameter` (`id`, `module`, `code`, `name`, `type`, `default_value`, `is_system`) VALUES
('param-010001','SYS','010001','是否支持创建下级机构',0,'是',1),
('param-010002','SYS','010002','是否可切换下级机构',0,'是',1),
('param-010005','SYS','010005','传感器数据显示精度',1,'2',0),
('param-010006','SYS','010006','平台名称',2,'数字化农业产业园区信物融合综合管控平台',0),
('param-010007','SYS','010007','系统图标',4,'defaultLogo.png',0),
('param-010009','SYS','010009','是否支持下级机构修改参数',0,'是',1),
('param-010010','SYS','010010','定制页面-种植一张图',2,'/page-plant',0),
('param-010011','SYS','010011','定制页面-遥感一张图',2,'/standard-page',0),
('param-010012','SCREEN','010012','气象详情地址',2,'/weather',0),
('param-010013','SCREEN','010013','是否支持手机号注册',0,'是',0),
('param-010014','SCREEN','010014','是否必须使用邀请码',0,'是',0),
('param-010015','SCREEN','010015','是否显示传感器告警',0,'是',0),
('param-020001','PRODUCTION','020001','地图缩放级别',5,'16',0);

-- ---------- 管理端审计 ----------
CREATE TABLE IF NOT EXISTS `sys_admin_audit_log` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `actor` varchar(128) DEFAULT NULL COMMENT '操作者 userId 或 wechat:<脱敏openid>',
  `action` varchar(64) NOT NULL COMMENT '动作，如 org.create / gateway.scanBind',
  `target` varchar(128) DEFAULT NULL COMMENT '目标对象 id/编码',
  `detail` varchar(512) DEFAULT NULL COMMENT '安全摘要（不含密码/令牌）',
  `method` varchar(16) DEFAULT NULL,
  `path` varchar(255) DEFAULT NULL,
  `result` varchar(16) DEFAULT NULL COMMENT 'SUCCESS/FAIL',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_admin_audit_action` (`action`),
  KEY `idx_admin_audit_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='管理端写操作审计日志';

-- ---------- 基础种子数据 ----------
INSERT IGNORE INTO `sys_org` VALUES ('7439df84-ac9f-48a5-89f1-5f5a056270c3','000001','2026-11-22 10:33:45.329000',NULL,'总部',NULL,NULL,NULL,NULL,'0','ENABLED'),('e7eb612e-393b-4822-8be8-0f6f9e802686','000002','2026-11-22 18:00:44.237000','','测试一级机构',NULL,'',NULL,NULL,'0','ENABLED');
INSERT IGNORE INTO `sys_menu` VALUES ('0346ed85-49ba-4c35-9de0-1e4445207366',NULL,'2026-11-27 11:16:42.371000',NULL,'生产新增','461edb07-7b4c-4672-b2db-97ed3e25a5d1',NULL,'production:sensor:create','0','ENABLED','BUTTON'),('0703b1b8-9f3e-4b58-b6be-84aa9d273ceb',NULL,'2026-11-27 23:07:17.808000',NULL,'下发配置','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:config','0','ENABLED','BUTTON'),('11183964-ad99-4904-8911-b37bf69a11f2','iot/sensor/sensors','2026-11-26 15:06:06.841000',NULL,'传感器管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/sensors','iot:sensor:page','73','ENABLED','MENU'),('20a207a0-176e-4dbf-8eac-973c6a2dc61f',NULL,'2026-11-22 10:33:45.480000',NULL,'角色编辑','7c9c8936-f305-415a-8bc4-d48ece4707d5',NULL,'system:role:edit','0','ENABLED','BUTTON'),('20ce5f7e-37d5-4cda-8100-df2103ffe89a','system/org/index','2026-11-22 10:33:45.429000','OfficeBuilding','机构管理','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','/system/org','system:org:page','10','ENABLED','MENU'),('266a57b7-d50e-4dea-9bf2-3940268cad6c',NULL,'2026-11-22 10:33:45.475000',NULL,'角色新增','7c9c8936-f305-415a-8bc4-d48ece4707d5',NULL,'system:role:create','0','ENABLED','BUTTON'),('293c4977-4939-49d8-a330-c81e2c63121f',NULL,'2026-11-22 10:33:45.439000',NULL,'机构编辑','20ce5f7e-37d5-4cda-8100-df2103ffe89a',NULL,'system:org:edit','0','ENABLED','BUTTON'),('2acb5344-718e-41aa-972e-2519b3545901',NULL,'2026-11-26 22:11:57.424000',NULL,'组合管理','67c53ed4-120a-4108-a381-aa4091d82db2',NULL,'iot:sensor_data:group','0','ENABLED','BUTTON'),('2f78832a-9e9c-4266-8113-c587a6122406',NULL,'2026-11-22 17:46:04.925000',NULL,'产品删除','30bc74a1-340b-429c-88f7-9afb41ec14f8',NULL,'system:product:delete','0','ENABLED','BUTTON'),('30bc74a1-340b-429c-88f7-9afb41ec14f8','system/product/list/index','2026-11-22 17:46:04.854000','Grid','产品管理','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','/system/product','system:product:page','50','ENABLED','MENU'),('33b320a3-d120-4c77-935c-3d074b4cf6d1',NULL,'2026-11-27 23:07:17.755000',NULL,'查看','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:view','0','ENABLED','BUTTON'),('358ce3cc-f856-4253-8868-345e8c831425',NULL,'2026-11-27 11:16:42.275000',NULL,'分配机构','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:assign','0','ENABLED','BUTTON'),('35b8243c-37e1-4fe1-80b9-34152e2521e3',NULL,'2026-11-27 11:16:42.434000',NULL,'生产新增','6273aa12-d908-409f-b284-231f98331a49',NULL,'production:ctrldev:create','0','ENABLED','BUTTON'),('402f2c08-eb05-40ef-9e1b-a3425aa32631',NULL,'2026-11-22 10:33:45.443000',NULL,'机构删除','20ce5f7e-37d5-4cda-8100-df2103ffe89a',NULL,'system:org:delete','0','ENABLED','BUTTON'),('42416818-4b19-4b2f-8073-6556ae45e5d4',NULL,'2026-11-22 13:03:35.787000',NULL,'规则新增','475cbbb2-2608-4ae4-afd4-0ac8af71f92e',NULL,'iot:rule:create','0','ENABLED','BUTTON'),('42b3d096-6e25-4fe2-b3d4-22a21b549049',NULL,'2026-11-22 13:03:35.596000','Monitor','物联网',NULL,'/iot',NULL,'10','ENABLED','DIR'),('44ffaa5c-6fad-4903-b6dd-fbb3ced746ca',NULL,'2026-11-22 10:33:45.494000',NULL,'菜单新增','e3092d47-b2c2-4657-aaf6-da6691453ec8',NULL,'system:menu:create','0','ENABLED','BUTTON'),('461edb07-7b4c-4672-b2db-97ed3e25a5d1','production/sensor/sensors','2026-11-27 11:16:42.358000','Odometer','生产传感器','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/sensors','production:sensor:page','30','ENABLED','MENU'),('475cbbb2-2608-4ae4-afd4-0ac8af71f92e','iot/control/index','2026-11-22 13:03:35.728000','Cpu','设备控制','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/control','iot:control:page','76','ENABLED','MENU'),('510ad8b8-5b4d-4fb7-9a86-a6348e10af58',NULL,'2026-11-22 13:03:35.796000',NULL,'规则编辑','475cbbb2-2608-4ae4-afd4-0ac8af71f92e',NULL,'iot:rule:edit','0','ENABLED','BUTTON'),('53826fd6-3786-45dc-8514-814e18cb3611',NULL,'2026-11-22 17:18:12.829000','Monitor','大屏',NULL,'/screen',NULL,'5','ENABLED','DIR'),('544b816b-10ce-4ffa-afa8-c492dc0d330f','iot/area/index','2026-11-26 22:49:38.732000','Location','区域管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/area','iot:area:page','77','ENABLED','MENU'),('5494eccf-2aa1-4503-8d4f-f1feeb7c10fb',NULL,'2026-11-27 11:16:42.162000','Box','生产管理',NULL,'/production',NULL,'30','ENABLED','DIR'),('56e638b5-a318-4930-88ee-564f1651128b',NULL,'2026-11-22 17:18:12.869000','Sunny','农事管理',NULL,'/farm',NULL,'20','ENABLED','DIR'),('57614d59-fa73-40f8-ba15-674a32f8ef45',NULL,'2026-11-27 23:07:17.914000',NULL,'远程重启','7721c33d-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:node:reboot','0','ENABLED','BUTTON'),('596ec29e-1a48-4969-a679-0f9a6aff9683',NULL,'2026-11-27 11:16:42.403000',NULL,'生产删除','461edb07-7b4c-4672-b2db-97ed3e25a5d1',NULL,'production:sensor:delete','0','ENABLED','BUTTON'),('5adabdb0-3801-4e61-ae22-6daa5834c8b1',NULL,'2026-11-22 10:33:45.468000',NULL,'重置密码','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:reset-password','0','ENABLED','BUTTON'),('5ef703f6-3ebc-4bc4-8da8-257811d4cbbf',NULL,'2026-11-27 11:16:42.387000',NULL,'生产编辑','461edb07-7b4c-4672-b2db-97ed3e25a5d1',NULL,'production:sensor:edit','0','ENABLED','BUTTON'),('6273aa12-d908-409f-b284-231f98331a49','production/device/control-devices','2026-11-27 11:16:42.415000','SwitchButton','生产控制设备','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/control-devices','production:ctrldev:page','40','ENABLED','MENU'),('637ec295-9063-4544-8ed2-cd4bc4cfc347','iot/device/devices','2026-11-26 15:06:06.873000',NULL,'控制设备管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/control-devices','iot:device_ctrl:page','74','ENABLED','MENU'),('647e0d24-6401-4ec5-a18f-ec39da0342f2',NULL,'2026-11-22 10:33:45.463000',NULL,'分配机构角色','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:assign','0','ENABLED','BUTTON'),('67c53ed4-120a-4108-a381-aa4091d82db2','iot/sensor-data/index','2026-11-26 22:11:57.365000','DataLine','传感器数据','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/sensor-data','iot:sensor_data:page','75','ENABLED','MENU'),('69884c58-0678-49c9-88b4-328545b508bc','iot/node/nodes','2026-11-26 15:06:06.795000',NULL,'节点管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/nodes','iot:node:page','72','ENABLED','MENU'),('69ea68e8-5b23-482b-be05-1a541b82439e',NULL,'2026-11-26 22:11:57.410000',NULL,'导出数据','67c53ed4-120a-4108-a381-aa4091d82db2',NULL,'iot:sensor_data:export','0','ENABLED','BUTTON'),('6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8',NULL,'2026-11-22 10:33:45.422000','Setting','系统管理',NULL,'/system',NULL,'99','ENABLED','DIR'),('76496c8e-f111-4a3f-a8f8-efb873590eb4',NULL,'2026-11-22 13:03:35.817000',NULL,'冲突校验','475cbbb2-2608-4ae4-afd4-0ac8af71f92e',NULL,'iot:rule:check','0','ENABLED','BUTTON'),('771d4a2f-ea71-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 22:47:27.581349','Cpu','网关管理','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/gateway-manage',NULL,'25','ENABLED','DIR'),('7721c16b-ea71-11f1-ad3a-00155de0c7fd','production/gateway/info-config','2026-11-27 22:47:27.599204','Setting','网关信息及配置','771d4a2f-ea71-11f1-ad3a-00155de0c7fd','/production/gateway/info-config','gateway:info:page','20','ENABLED','MENU'),('7721c33d-ea71-11f1-ad3a-00155de0c7fd','production/gateway/nodes','2026-11-27 22:47:27.599204','Grid','网关节点','771d4a2f-ea71-11f1-ad3a-00155de0c7fd','/production/gateway/nodes','gateway:node:page','30','ENABLED','MENU'),('7721c49a-ea71-11f1-ad3a-00155de0c7fd','production/gateway/tasks','2026-11-27 22:47:27.599204','List','网关任务','771d4a2f-ea71-11f1-ad3a-00155de0c7fd','/production/gateway/tasks','gateway:task:page','60','ENABLED','MENU'),('791bfd41-4674-4acd-b3ee-00ab7cf477d3',NULL,'2026-11-27 11:16:42.328000',NULL,'生产编辑','d34d2bad-4004-4177-a597-e3da5ce89fcf',NULL,'production:node:edit','0','ENABLED','BUTTON'),('7c9c8936-f305-415a-8bc4-d48ece4707d5','system/role/index','2026-11-22 10:33:45.472000','Avatar','角色管理','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','/system/role','system:role:page','30','ENABLED','MENU'),('8913adee-5dfc-46a7-a723-8308311ab1cd',NULL,'2026-11-27 11:16:42.342000',NULL,'生产删除','d34d2bad-4004-4177-a597-e3da5ce89fcf',NULL,'production:node:delete','0','ENABLED','BUTTON'),('89ea5381-e0b3-4ec8-9fd7-44393c77e831',NULL,'2026-11-22 13:03:35.808000',NULL,'规则启停','475cbbb2-2608-4ae4-afd4-0ac8af71f92e',NULL,'iot:rule:toggle','0','ENABLED','BUTTON'),('95832669-8435-4c21-aa76-00804cd148ba',NULL,'2026-11-27 11:16:42.259000',NULL,'生产删除','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:delete','0','ENABLED','BUTTON'),('98118128-e6b3-4d7f-82cb-61aa87d0d30a',NULL,'2026-11-22 17:46:04.904000',NULL,'产品新增','30bc74a1-340b-429c-88f7-9afb41ec14f8',NULL,'system:product:create','0','ENABLED','BUTTON'),('a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb','production/gateway/gateways','2026-11-27 11:16:42.191000','Connection','生产网关','771d4a2f-ea71-11f1-ad3a-00155de0c7fd','/production/gateways','production:gateway:page','10','ENABLED','MENU'),('b54eae27-ec9d-43f1-beed-fa1ff7349160',NULL,'2026-11-27 11:16:42.446000',NULL,'生产编辑','6273aa12-d908-409f-b284-231f98331a49',NULL,'production:ctrldev:edit','0','ENABLED','BUTTON'),('ba8feb68-16b9-4c3d-976c-cda51aaba052',NULL,'2026-11-23 11:26:59.281000','House','首页','42b3d096-6e25-4fe2-b3d4-22a21b549049','/home',NULL,'5','ENABLED','MENU'),('c0a014da-7ab0-42d0-8a7b-d7c7b2fd7535','iot/messages/index','2026-11-22 13:03:35.842000','ChatDotRound','消息中心','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/messages','iot:message:page','90','ENABLED','MENU'),('c40c9940-18ef-4546-ae29-3c5d31905731',NULL,'2026-11-27 11:16:42.314000',NULL,'生产新增','d34d2bad-4004-4177-a597-e3da5ce89fcf',NULL,'production:node:create','0','ENABLED','BUTTON'),('c46b290d-2770-47de-8c81-d561741deb92',NULL,'2026-11-22 10:33:45.457000',NULL,'用户编辑','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:edit','0','ENABLED','BUTTON'),('c524412e-cac7-48e0-ad27-3ed2e32782aa',NULL,'2026-11-22 10:33:45.499000',NULL,'菜单编辑','e3092d47-b2c2-4657-aaf6-da6691453ec8',NULL,'system:menu:edit','0','ENABLED','BUTTON'),('c6641948-d796-424b-b63d-56b9ae7ffa8d',NULL,'2026-11-22 17:46:04.942000',NULL,'产品菜单配置','30bc74a1-340b-429c-88f7-9afb41ec14f8',NULL,'system:product:bind-menu','0','ENABLED','BUTTON'),('c6da5903-5d37-4be9-974b-e5492ff3fc69',NULL,'2026-11-22 10:33:45.434000',NULL,'机构新增','20ce5f7e-37d5-4cda-8100-df2103ffe89a',NULL,'system:org:create','0','ENABLED','BUTTON'),('cbca1c09-ed4c-40b7-b1cb-4185854fb03b',NULL,'2026-11-22 10:33:45.453000',NULL,'用户新增','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:create','0','ENABLED','BUTTON'),('ceba690a-4e56-4af9-8294-fa5e70680ed8',NULL,'2026-11-22 13:03:35.754000',NULL,'手动下发','475cbbb2-2608-4ae4-afd4-0ac8af71f92e',NULL,'iot:control:issue','0','ENABLED','BUTTON'),('d34d2bad-4004-4177-a597-e3da5ce89fcf','production/node/nodes','2026-11-27 11:16:42.297000','Cpu','节点生产','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f601','/production/nodes','production:node:page','10','ENABLED','MENU'),('d4a6962d-1f39-419b-b5b7-9851266b5909',NULL,'2026-11-27 11:16:42.458000',NULL,'生产删除','6273aa12-d908-409f-b284-231f98331a49',NULL,'production:ctrldev:delete','0','ENABLED','BUTTON'),('df0fccbc-1fab-4fe1-9897-db8ebc8eef2f',NULL,'2026-11-27 11:16:42.214000',NULL,'生产新增','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:create','0','ENABLED','BUTTON'),('df986c7f-a36d-4046-8e22-4b340b94aeac',NULL,'2026-11-22 10:33:45.484000',NULL,'角色删除','7c9c8936-f305-415a-8bc4-d48ece4707d5',NULL,'system:role:delete','0','ENABLED','BUTTON'),('e074ea86-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关信息及配置远程重启','7721c16b-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:info:reboot','0','ENABLED','BUTTON'),('e074eb5d-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关信息及配置下发配置','7721c16b-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:info:config','0','ENABLED','BUTTON'),('e074eb7f-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关信息及配置查看','7721c16b-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:info:view','0','ENABLED','BUTTON'),('e074ebd6-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关节点下发配置','7721c33d-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:node:config','0','ENABLED','BUTTON'),('e074ebed-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关节点查看','7721c33d-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:node:view','0','ENABLED','BUTTON'),('e074eca3-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关任务远程重启','7721c49a-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:task:reboot','0','ENABLED','BUTTON'),('e074ecb6-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关任务下发配置','7721c49a-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:task:config','0','ENABLED','BUTTON'),('e074ecc4-ea73-11f1-ad3a-00155de0c7fd',NULL,'2026-11-27 23:04:43.304098',NULL,'网关任务查看','7721c49a-ea71-11f1-ad3a-00155de0c7fd',NULL,'gateway:task:view','0','ENABLED','BUTTON'),('e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f601',NULL,'2026-11-28 11:57:11.000000',NULL,'节点管理','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/node-manage',NULL,'26','ENABLED','DIR'),('e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f602','production/node/node-config','2026-11-28 12:01:12.000000',NULL,'节点配置','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f601','/production/node-config',NULL,'20','ENABLED','MENU'),('e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f603','production/sensor/sensor-data','2026-11-28 18:23:05.000000',NULL,'传感器数据','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/sensor-data','production:sensor_data:page','50','ENABLED','MENU'),('e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f604','production/device/device-control','2026-11-28 22:34:22.000000','SwitchButton','设备控制','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','/production/device-control','production:device_control:page','60','ENABLED','MENU'),('e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f605',NULL,'2026-11-28 22:34:22.000000',NULL,'一键控制','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f604',NULL,'production:device_control:issue','0','ENABLED','BUTTON'),('e3092d47-b2c2-4657-aaf6-da6691453ec8','system/menu/index','2026-11-22 10:33:45.488000','Menu','菜单管理','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','/system/menu','system:menu:page','40','ENABLED','MENU'),('e78c5bae-4b05-41e8-8daa-e935d9c10722',NULL,'2026-11-27 23:07:17.830000',NULL,'远程重启','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:reboot','0','ENABLED','BUTTON'),('eafbc804-8340-4d51-a43e-5f93a70419c8','iot/gateway/gateways','2026-11-26 20:27:30.302000','Connection','网关管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/gateways','iot:gateway:page','71','ENABLED','MENU'),('eea4bdf0-6d28-4b9e-b8b2-fa3b7e1d2ca8',NULL,'2026-11-22 17:46:04.914000',NULL,'产品编辑','30bc74a1-340b-429c-88f7-9afb41ec14f8',NULL,'system:product:edit','0','ENABLED','BUTTON'),('f3a661cb-b4ad-41ef-84b0-90a39ff3440f',NULL,'2026-11-22 10:33:45.504000',NULL,'菜单删除','e3092d47-b2c2-4657-aaf6-da6691453ec8',NULL,'system:menu:delete','0','ENABLED','BUTTON'),('f6fa8470-14a9-487f-99bf-f474a9b39a71','system/user/index','2026-11-22 10:33:45.448000','User','用户管理','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','/system/user','system:user:page','20','ENABLED','MENU'),('fd20baff-e0b1-4ee0-b4ce-0e3521ea864a',NULL,'2026-11-27 11:16:42.240000',NULL,'生产编辑','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb',NULL,'production:gateway:edit','0','ENABLED','BUTTON'),('d9a1f000-0000-4000-8000-000000000001',NULL,'2026-12-13 18:30:00.000000',NULL,'删除用户','f6fa8470-14a9-487f-99bf-f474a9b39a71',NULL,'system:user:delete','0','ENABLED','BUTTON');('d9a1f000-0000-4000-8000-000000000010','iot/video/index','2026-12-15 10:00:00.000000','VideoCamera','视频管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/video','iot:video:page','78','ENABLED','MENU');
INSERT IGNORE INTO `sys_user` VALUES ('28fd7001-ee42-4fea-acc9-2d7e89fe80ed','2026-11-22 18:00:44.332000','{\"node\": \"ALL\", \"sensor\": \"ALL\", \"device_ctrl\": \"ALL\"}','2026-11-22 18:30:53.620000',NULL,'000002','e7eb612e-393b-4822-8be8-0f6f9e802686','$2a$10$T.k4WeDeS1.z1EGvzARxJO.I72is6EbhwCNw4hsTPfnBB.BKrUNCm',NULL,'[\"ORG_ADMIN\"]','ENABLED',2,NULL,'orgadmin002','system','SUPER_ADMIN'),('b9adfec9-6b46-4ae8-a885-75111f78c401','2026-11-22 10:33:46.162000','{\"node\": \"ALL\", \"task\": \"ALL\", \"alarm\": \"ALL\", \"device\": \"ALL\", \"sensor\": \"ALL\", \"message\": \"ALL\", \"control_log\": \"ALL\", \"device_ctrl\": \"ALL\", \"control_rule\": \"ALL\", \"metric_threshold\": \"ALL\"}','2026-11-29 15:10:04.670000',NULL,'000001','7439df84-ac9f-48a5-89f1-5f5a056270c3','$2a$10$0hAUwjNpSjTzbk61SGdYrelaO9fgxeZ8liCapMDFyTpBkoW5zrRFe',NULL,'[\"SUPER_ADMIN\"]','ENABLED',6,NULL,'sysadmin','system','SYSTEM');
INSERT IGNORE INTO `sys_product` VALUES ('00000000-0000-0000-0000-000000000001','SYS','系统管理','平台与机构管理功能','5','ENABLED',1,'2026-11-22 17:46:02.000000'),('00000000-0000-0000-0000-000000000002','SCREEN','大屏','数据大屏展示','10','ENABLED',1,'2026-11-22 17:46:02.000000'),('00000000-0000-0000-0000-000000000003','IOT','物联网','看数据、设备控制与消息任务','20','ENABLED',1,'2026-11-22 17:46:02.000000'),('00000000-0000-0000-0000-000000000004','FARM','农事管理','农事记录与地块档案','30','ENABLED',1,'2026-11-22 17:46:02.000000'),('83cb3b52-80ff-4f50-b116-479007b6a2b3','PRODUCTION','生产管理','设备生产入库、归属绑定与机构分配','30','ENABLED',1,'2026-11-27 11:16:42.122000');
INSERT IGNORE INTO `sys_product_menu` VALUES ('00d5555a-e267-40c1-820e-6f98e3117ccf','83cb3b52-80ff-4f50-b116-479007b6a2b3','95832669-8435-4c21-aa76-00804cd148ba','2026-11-27 11:16:43.096000'),('0245c998-db05-4947-8513-813f83e356d8','83cb3b52-80ff-4f50-b116-479007b6a2b3','771d4a2f-ea71-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.705000'),('0443bc89-aed8-4a34-80bd-4eaca967e377','83cb3b52-80ff-4f50-b116-479007b6a2b3','7721c49a-ea71-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.977000'),('0485982a-ff2b-4220-bcd0-525fc9c04f6d','00000000-0000-0000-0000-000000000003','ceba690a-4e56-4af9-8294-fa5e70680ed8','2026-11-22 17:46:05.077000'),('08389c6f-2784-461f-bd20-92d011467ecb','83cb3b52-80ff-4f50-b116-479007b6a2b3','0703b1b8-9f3e-4b58-b6be-84aa9d273ceb','2026-11-27 23:07:19.046000'),('0a212cab-0097-4715-8815-06385901078d','83cb3b52-80ff-4f50-b116-479007b6a2b3','791bfd41-4674-4acd-b3ee-00ab7cf477d3','2026-11-27 11:16:43.161000'),('0a906c3a-aa1a-4dc1-b7fd-5b48c2aabca4','00000000-0000-0000-0000-000000000001','30bc74a1-340b-429c-88f7-9afb41ec14f8','2026-11-22 17:46:05.274000'),('0b646e44-d831-41a9-8490-09ca5f3c73b6','00000000-0000-0000-0000-000000000003','69884c58-0678-49c9-88b4-328545b508bc','2026-11-26 15:06:07.183000'),('0d64d1d6eae111f1ad3a00155de0c7fd','83cb3b52-80ff-4f50-b116-479007b6a2b3','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f601',NULL),('193f2162-cf42-46df-a4c4-9c010485e522','83cb3b52-80ff-4f50-b116-479007b6a2b3','d34d2bad-4004-4177-a597-e3da5ce89fcf','2026-11-27 11:16:43.144000'),('1ac7402c-68b8-44e5-9362-29855367a774','83cb3b52-80ff-4f50-b116-479007b6a2b3','33b320a3-d120-4c77-935c-3d074b4cf6d1','2026-11-27 23:07:19.061000'),('1f9d8719-c1f2-4051-849b-0f5382ab030f','00000000-0000-0000-0000-000000000003','510ad8b8-5b4d-4fb7-9a86-a6348e10af58','2026-11-22 17:46:05.184000'),('1fda6e21-453c-4489-b080-f52f537a921d','00000000-0000-0000-0000-000000000001','6cd03ae1-7a90-4e89-8f69-e8d1516c5aa8','2026-11-22 17:46:05.219000'),('21833635-6549-4fdf-be25-e37af7e0f2ad','00000000-0000-0000-0000-000000000003','69ea68e8-5b23-482b-be05-1a541b82439e','2026-11-26 22:11:57.765000'),('24add80a-8581-4c77-8440-09f6bb463db1','00000000-0000-0000-0000-000000000001','647e0d24-6401-4ec5-a18f-ec39da0342f2','2026-11-22 17:46:05.405000'),('29cf6714-4c42-4828-8662-58eea92c3e43','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074ebed-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.838000'),('32f61834-46ce-4b3d-a47a-3d5b225f9363','00000000-0000-0000-0000-000000000001','293c4977-4939-49d8-a330-c81e2c63121f','2026-11-22 17:46:05.244000'),('40e09cda-6982-4f2f-8c6b-b26f02b37bf0','00000000-0000-0000-0000-000000000001','5adabdb0-3801-4e61-ae22-6daa5834c8b1','2026-11-22 17:46:05.395000'),('418710f0-4e74-4154-9fb1-9626a202195a','00000000-0000-0000-0000-000000000003','ba8feb68-16b9-4c3d-976c-cda51aaba052','2026-11-23 11:26:59.584000'),('43723ab6-ba81-4dee-88a8-079e891462d3','00000000-0000-0000-0000-000000000003','76496c8e-f111-4a3f-a8f8-efb873590eb4','2026-11-22 17:46:05.194000'),('4545aa14-c300-41a7-9581-21b3e1459459','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074ebd6-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.824000'),('4e02d3b5-c534-45e3-9788-c388cf864e00','83cb3b52-80ff-4f50-b116-479007b6a2b3','df0fccbc-1fab-4fe1-9897-db8ebc8eef2f','2026-11-27 11:16:43.112000'),('4e4288ef-f3e1-40ff-bf83-707f21982ed1','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074ea86-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.740000'),('4e6e8b65-4eac-4e4a-a0ff-229c1187f775','00000000-0000-0000-0000-000000000001','eea4bdf0-6d28-4b9e-b8b2-fa3b7e1d2ca8','2026-11-22 17:46:05.309000'),('50d7d25d-d479-4f3f-8793-087b4ca92460','00000000-0000-0000-0000-000000000001','20ce5f7e-37d5-4cda-8100-df2103ffe89a','2026-11-22 17:46:05.233000'),('5315e574-d17e-4d5c-aaa4-812997690e9e','83cb3b52-80ff-4f50-b116-479007b6a2b3','0346ed85-49ba-4c35-9de0-1e4445207366','2026-11-27 11:16:42.959000'),('5a0e5de9-cf99-4081-938b-413a73072323','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074eca3-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.990000'),('5e4d6c79-636f-4041-8f44-93110d57a697','83cb3b52-80ff-4f50-b116-479007b6a2b3','fd20baff-e0b1-4ee0-b4ce-0e3521ea864a','2026-11-27 11:16:43.128000'),('5ec2d2c8-5884-4fe2-88ad-8e2c86d72ef7','00000000-0000-0000-0000-000000000001','2f78832a-9e9c-4266-8113-c587a6122406','2026-11-22 17:46:05.283000'),('6167c5c4-2b48-4b7a-849d-70040473bd1e','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074eb5d-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.755000'),('63fe9d32-ae6a-4774-b722-2e7517d0244e','83cb3b52-80ff-4f50-b116-479007b6a2b3','5494eccf-2aa1-4503-8d4f-f1feeb7c10fb','2026-11-27 11:16:42.914000'),('64bed485-8ba2-49c1-b832-993913d18bef','00000000-0000-0000-0000-000000000003','42b3d096-6e25-4fe2-b3d4-22a21b549049','2026-11-22 17:46:04.991000'),('6894e14a-3e48-4785-bdbc-59737053a922','83cb3b52-80ff-4f50-b116-479007b6a2b3','d4a6962d-1f39-419b-b5b7-9851266b5909','2026-11-27 11:16:43.047000'),('7175769f-fe6d-46cb-be44-ee02bd17b413','83cb3b52-80ff-4f50-b116-479007b6a2b3','596ec29e-1a48-4969-a679-0f9a6aff9683','2026-11-27 11:16:42.970000'),('73f54fe8-5d87-411c-82a5-0a73ad008682','00000000-0000-0000-0000-000000000001','7c9c8936-f305-415a-8bc4-d48ece4707d5','2026-11-22 17:46:05.316000'),('7b69faa5-4c49-4c25-8274-99d5b88698fe','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074ecb6-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:19.003000'),('7d44b4f9-875d-4f3b-a2a5-0744c7bab44f','00000000-0000-0000-0000-000000000001','c524412e-cac7-48e0-ad27-3ed2e32782aa','2026-11-22 17:46:05.366000'),('7eecf1de-924d-49bb-b4e2-f7e745d23925','00000000-0000-0000-0000-000000000001','e3092d47-b2c2-4657-aaf6-da6691453ec8','2026-11-22 17:46:05.349000'),('7f985288-1471-4dc3-ada7-0a821a1b19b4','00000000-0000-0000-0000-000000000003','67c53ed4-120a-4108-a381-aa4091d82db2','2026-11-26 22:11:57.729000'),('8011ea33-61c2-4458-82fe-e6c968c70cb1','00000000-0000-0000-0000-000000000001','44ffaa5c-6fad-4903-b6dd-fbb3ced746ca','2026-11-22 17:46:05.358000'),('8b782eab-9758-40b0-9666-7e2eaba4117d','00000000-0000-0000-0000-000000000003','11183964-ad99-4904-8911-b37bf69a11f2','2026-11-26 15:06:07.078000'),('967320ba-f811-49bd-8a6d-67478458a3f8','83cb3b52-80ff-4f50-b116-479007b6a2b3','461edb07-7b4c-4672-b2db-97ed3e25a5d1','2026-11-27 11:16:42.944000'),('9af55d2a-2ecd-4267-8e1c-1825a4864c88','83cb3b52-80ff-4f50-b116-479007b6a2b3','358ce3cc-f856-4253-8868-345e8c831425','2026-11-27 11:16:43.079000'),('9e679ab2-d315-49c2-97f7-7c486ff12219','83cb3b52-80ff-4f50-b116-479007b6a2b3','5ef703f6-3ebc-4bc4-8da8-257811d4cbbf','2026-11-27 11:16:42.982000'),('9e764631-f5f3-41cc-b718-fec0919d2813','00000000-0000-0000-0000-000000000003','89ea5381-e0b3-4ec8-9fd7-44393c77e831','2026-11-22 17:46:05.206000'),('a0e28d7c-6c9f-4347-98ff-849862c15078','00000000-0000-0000-0000-000000000001','f3a661cb-b4ad-41ef-84b0-90a39ff3440f','2026-11-22 17:46:05.375000'),('a4dfd3f3-330a-4bfc-8584-9221d9f9a1d5','00000000-0000-0000-0000-000000000001','f6fa8470-14a9-487f-99bf-f474a9b39a71','2026-11-22 17:46:05.384000'),('adf9630a-1cd5-4057-8bc1-526c58262c95','83cb3b52-80ff-4f50-b116-479007b6a2b3','c40c9940-18ef-4546-ae29-3c5d31905731','2026-11-27 11:16:43.193000'),('b0dff2b9-f0a7-4566-99f0-d17edf2ef976','00000000-0000-0000-0000-000000000003','eafbc804-8340-4d51-a43e-5f93a70419c8','2026-11-26 20:27:31.448000'),('b1e492fd-305b-493e-b38a-cce3fcea9142','83cb3b52-80ff-4f50-b116-479007b6a2b3','7721c16b-ea71-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.725000'),('b2b9fa07-dbe6-4484-8bec-926658e8b388','00000000-0000-0000-0000-000000000001','c46b290d-2770-47de-8c81-d561741deb92','2026-11-22 17:46:05.416000'),('b322676feb1511f1ad3a00155de0c7fd','83cb3b52-80ff-4f50-b116-479007b6a2b3','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f603','2026-11-28 18:23:05.000000'),('b3be98c0-3848-409a-a580-d55309bbfc52','00000000-0000-0000-0000-000000000003','475cbbb2-2608-4ae4-afd4-0ac8af71f92e','2026-11-22 17:46:05.066000'),('b442dd15-d68f-42b9-bade-09678f8c54a2','00000000-0000-0000-0000-000000000003','b12fa748-1a94-497b-a003-f97ad07ca18d','2026-11-22 17:46:05.114000'),('b5985f54-a490-4dc6-8d85-a3b3ece2770d','83cb3b52-80ff-4f50-b116-479007b6a2b3','7721c33d-ea71-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.791000'),('be3795df-92c3-41aa-ab0a-080f9090ff88','83cb3b52-80ff-4f50-b116-479007b6a2b3','a1d1dd57-4f61-49a7-ae6c-f5aba0c406eb','2026-11-27 11:16:43.061000'),('be8f3ae9-7fc2-4475-9266-c35d668c0a34','00000000-0000-0000-0000-000000000001','402f2c08-eb05-40ef-9e1b-a3425aa32631','2026-11-22 17:46:05.254000'),('c0571d52-0931-4f60-8ab5-39cb26a36cf1','83cb3b52-80ff-4f50-b116-479007b6a2b3','6273aa12-d908-409f-b284-231f98331a49','2026-11-27 11:16:42.997000'),('c15b580b-e455-4122-a576-1edf4fca381c','00000000-0000-0000-0000-000000000001','98118128-e6b3-4d7f-82cb-61aa87d0d30a','2026-11-22 17:46:05.292000'),('c4d1d1e5-c497-41a8-a71d-862bf0e940d3','83cb3b52-80ff-4f50-b116-479007b6a2b3','b54eae27-ec9d-43f1-beed-fa1ff7349160','2026-11-27 11:16:43.032000'),('c50f9ea6-28d2-4c79-ac1a-c0b642f4dd6a','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074ecc4-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:19.021000'),('c7a8a078-59bd-4b8f-80f2-2cf4c1339e8d','00000000-0000-0000-0000-000000000003','544b816b-10ce-4ffa-afa8-c492dc0d330f','2026-11-26 22:49:38.934000'),('ca1adf76-05c8-4bda-af48-c7bea00d788a','83cb3b52-80ff-4f50-b116-479007b6a2b3','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f605','2026-11-28 22:35:04.960000'),('cb181e0a-2191-4229-98d2-e622211eb2d8','00000000-0000-0000-0000-000000000003','2acb5344-718e-41aa-972e-2519b3545901','2026-11-26 22:11:57.751000'),('cc6b4684-4d7f-45a4-bf4e-34aa961274a0','00000000-0000-0000-0000-000000000001','df986c7f-a36d-4046-8e22-4b340b94aeac','2026-11-22 17:46:05.343000'),('cd97b63eeb3811f1ad3a00155de0c7fd','83cb3b52-80ff-4f50-b116-479007b6a2b3','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f604','2026-11-28 22:34:22.000000'),('d64d2d17-5501-49a7-8366-bc1dee81db88','00000000-0000-0000-0000-000000000001','266a57b7-d50e-4dea-9bf2-3940268cad6c','2026-11-22 17:46:05.334000'),('d8193134eae011f1ad3a00155de0c7fd','83cb3b52-80ff-4f50-b116-479007b6a2b3','e1a2b3c4-d5e6-4f70-8a91-b2c3d4e5f602','2026-11-28 12:04:44.000000'),('dd233764-ce0a-42e0-be24-284c8d08aae2','83cb3b52-80ff-4f50-b116-479007b6a2b3','8913adee-5dfc-46a7-a723-8308311ab1cd','2026-11-27 11:16:43.177000'),('dddab212-037a-4941-9ab2-169accc8fe55','00000000-0000-0000-0000-000000000003','42416818-4b19-4b2f-8073-6556ae45e5d4','2026-11-22 17:46:05.174000'),('dfc5af43-00dc-4d13-b512-9434b6b40372','00000000-0000-0000-0000-000000000001','c6641948-d796-424b-b63d-56b9ae7ffa8d','2026-11-22 17:46:05.299000'),('e08204b5-caa9-49f1-be26-45bb22f26f63','83cb3b52-80ff-4f50-b116-479007b6a2b3','57614d59-fa73-40f8-ba15-674a32f8ef45','2026-11-27 23:07:18.808000'),('e0de9678-958e-405f-8689-dab92fe2aff9','00000000-0000-0000-0000-000000000003','c0a014da-7ab0-42d0-8a7b-d7c7b2fd7535','2026-11-22 17:46:05.128000'),('e29600c5-f443-4095-bb63-65495098e9b5','00000000-0000-0000-0000-000000000001','cbca1c09-ed4c-40b7-b1cb-4185854fb03b','2026-11-22 17:46:05.427000'),('e9bbda5a-de2d-4e14-8811-7d787f2b9054','00000000-0000-0000-0000-000000000003','637ec295-9063-4544-8ed2-cd4bc4cfc347','2026-11-26 15:06:07.135000'),('ed9821b6-e1ed-4ab1-9136-d415dfb6e1d5','00000000-0000-0000-0000-000000000001','c6da5903-5d37-4be9-974b-e5492ff3fc69','2026-11-22 17:46:05.263000'),('ef5f6fbd-b974-444b-8d52-3496f52ce3af','83cb3b52-80ff-4f50-b116-479007b6a2b3','e074eb7f-ea73-11f1-ad3a-00155de0c7fd','2026-11-27 23:07:18.772000'),('fd53cf85-f08b-465a-8cd5-15fb27093922','83cb3b52-80ff-4f50-b116-479007b6a2b3','e78c5bae-4b05-41e8-8daa-e935d9c10722','2026-11-27 23:07:19.098000'),('fe55a229-b087-4750-b1ca-10017e169f68','83cb3b52-80ff-4f50-b116-479007b6a2b3','35b8243c-37e1-4fe1-80b9-34152e2521e3','2026-11-27 11:16:43.018000'),('fe6f42b1-073e-4dd6-ab25-4970f87c5fa5','00000000-0000-0000-0000-000000000001','20a207a0-176e-4dbf-8eac-973c6a2dc61f','2026-11-22 17:46:05.326000'),('d9a1f000-0000-4000-8000-000000000002','00000000-0000-0000-0000-000000000001','d9a1f000-0000-4000-8000-000000000001','2026-12-13 18:30:00.000000');('d9a1f000-0000-4000-8000-000000000011','00000000-0000-0000-0000-000000000003','d9a1f000-0000-4000-8000-000000000010','2026-12-15 10:00:00.000000');
INSERT IGNORE INTO `sys_product_org` VALUES ('11e7a857-9b61-4cc6-81d1-b15f42cb7149','00000000-0000-0000-0000-000000000001','e7eb612e-393b-4822-8be8-0f6f9e802686','2026-11-22 18:10:33.063000'),('6aed277c-b740-4003-954a-f1e36cf282f7','00000000-0000-0000-0000-000000000004','e7eb612e-393b-4822-8be8-0f6f9e802686','2026-11-22 18:10:33.065000'),('8426c2fa-81b9-4cd1-b420-4d484c77d52e','00000000-0000-0000-0000-000000000003','e7eb612e-393b-4822-8be8-0f6f9e802686','2026-11-22 18:10:33.056000'),('f77bf183-4f4f-41b7-a763-5870ce58b8ed','00000000-0000-0000-0000-000000000002','e7eb612e-393b-4822-8be8-0f6f9e802686','2026-11-22 18:10:33.061000');

-- ============================================================
-- 2026-12-15：AI 助手（iot-ai）。与 sql/migrations/2026-12-15-iot-ai.sql 保持一致。
-- ============================================================
-- 兼容 MySQL 5.6：不使用 JSON 类型，datetime 不带表达式默认值。
-- ============================================================

-- 1. 知识库文档
CREATE TABLE IF NOT EXISTS `ai_km_document` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(32) NOT NULL COMMENT '归属机构',
  `title` varchar(255) NOT NULL COMMENT '标题（默认取文件名）',
  `file_name` varchar(255) DEFAULT NULL COMMENT '原始文件名',
  `file_size` int DEFAULT NULL COMMENT '文件大小（字节）',
  `mime_type` varchar(128) DEFAULT NULL COMMENT '文件类型',
  `content_text` longtext COMMENT '提取出的全文（用于重建索引）',
  `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/READY/FAILED',
  `chunk_count` int DEFAULT '0' COMMENT '分块数量',
  `error_msg` varchar(512) DEFAULT NULL COMMENT '失败原因',
  `create_by` varchar(64) DEFAULT NULL COMMENT '上传用户',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_km_doc_org` (`org_code`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 知识库文档';

-- 2. 知识库分块
CREATE TABLE IF NOT EXISTS `ai_km_chunk` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(32) NOT NULL COMMENT '归属机构',
  `document_id` varchar(36) NOT NULL COMMENT '所属文档',
  `seq` int DEFAULT '0' COMMENT '分块序号',
  `content` longtext COMMENT '分块文本',
  `char_count` int DEFAULT NULL COMMENT '字符数',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_km_chunk_doc` (`document_id`,`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 知识库分块';

-- 3. 对话会话
CREATE TABLE IF NOT EXISTS `ai_chat_session` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(32) NOT NULL COMMENT '归属机构',
  `subject` varchar(64) NOT NULL COMMENT '登录用户',
  `title` varchar(255) DEFAULT NULL COMMENT '标题',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `is_deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_chat_session_owner` (`org_code`,`subject`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 对话会话';

-- 4. 对话消息
CREATE TABLE IF NOT EXISTS `ai_chat_message` (
  `id` varchar(36) NOT NULL COMMENT '主键',
  `org_code` varchar(32) NOT NULL COMMENT '归属机构',
  `session_id` varchar(36) NOT NULL COMMENT '所属会话',
  `role` varchar(16) NOT NULL COMMENT 'user/assistant',
  `content` longtext COMMENT '消息内容',
  `tool_name` varchar(64) DEFAULT NULL COMMENT '关联的工具名（预留）',
  `create_time` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_chat_msg_session` (`session_id`,`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 对话消息';

-- 5. 产品「AI 助手」
INSERT IGNORE INTO `sys_product` VALUES
('d9a1f000-0000-4000-8000-00000000a001','AI','AI 助手','按机构查询传感器与设备数据、控制设备，并基于企业知识库问答','40','ENABLED',1,'2026-12-15 10:00:00.000000');

-- 6. 菜单：顶级目录 /ai + 两个一级菜单
INSERT IGNORE INTO `sys_menu` VALUES
('d9a1f000-0000-4000-8000-00000000a010',NULL,'2026-12-15 10:00:00.000000','ChatDotRound','AI 助手',NULL,'/ai',NULL,'40','ENABLED','DIR'),
('d9a1f000-0000-4000-8000-00000000a011','ai/chat/index','2026-12-15 10:00:00.000000','ChatLineRound','AI 对话','d9a1f000-0000-4000-8000-00000000a010','/ai/chat','ai:chat:page','10','ENABLED','MENU'),
('d9a1f000-0000-4000-8000-00000000a012','ai/knowledge/index','2026-12-15 10:00:00.000000','Collection','知识库管理','d9a1f000-0000-4000-8000-00000000a010','/ai/knowledge','ai:knowledge:page','20','ENABLED','MENU');

-- 7. 菜单绑定 AI 产品（整棵 /ai 子树）
INSERT IGNORE INTO `sys_product_menu` VALUES
('d9a1f000-0000-4000-8000-00000000a021','d9a1f000-0000-4000-8000-00000000a001','d9a1f000-0000-4000-8000-00000000a010','2026-12-15 10:00:00.000000'),
('d9a1f000-0000-4000-8000-00000000a022','d9a1f000-0000-4000-8000-00000000a001','d9a1f000-0000-4000-8000-00000000a011','2026-12-15 10:00:00.000000'),
('d9a1f000-0000-4000-8000-00000000a023','d9a1f000-0000-4000-8000-00000000a001','d9a1f000-0000-4000-8000-00000000a012','2026-12-15 10:00:00.000000');

-- 验证（可选）：
-- SELECT id, code, name, sort FROM sys_product WHERE code = 'AI';
-- SELECT id, name, path, component, perm, parent_id FROM sys_menu WHERE path LIKE '/ai%';
-- SELECT COUNT(*) FROM sys_product_menu WHERE product_id = 'd9a1f000-0000-4000-8000-00000000a001';  -- 应为 3

-- ============================================================
-- 2026-12-16：装备管理。与 sql/migrations/2026-12-16-iot-equipment.sql 保持一致。
-- ============================================================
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

-- ============================================================
-- 2026-12-16：物联网产品装备管理。与 sql/migrations/2026-12-16-iot-equipment-iot-menu.sql 保持一致。
-- 一级菜单位于设备控制(76)之后、区域管理(77)之前，sort 用 '765'（字典序介于两者之间）。
-- ============================================================
INSERT IGNORE INTO `sys_menu` VALUES
('e3a1f000-0000-4000-8000-000000000110',NULL,'2026-12-16 16:00:00.000000','Tools','装备管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/equipment-manage',NULL,'765','ENABLED','DIR'),
('e3a1f000-0000-4000-8000-000000000111','iot/equipment/equipments','2026-12-16 16:00:00.000000','Box','装备列表','e3a1f000-0000-4000-8000-000000000110','/iot/equipments','iot:equipment:page','10','ENABLED','MENU'),
('e3a1f000-0000-4000-8000-000000000112','iot/equipment/equipment-distribution','2026-12-19 00:00:00.000000','Document','装备分布','e3a1f000-0000-4000-8000-000000000110','/iot/equipment-detail','iot:equipment:detail','20','ENABLED','MENU'),
('e3a1f000-0000-4000-8000-000000000121',NULL,'2026-12-16 16:00:00.000000',NULL,'详情','e3a1f000-0000-4000-8000-000000000111',NULL,'iot:equipment:view','0','ENABLED','BUTTON'),
('e3a1f000-0000-4000-8000-000000000122',NULL,'2026-12-16 16:00:00.000000',NULL,'编辑','e3a1f000-0000-4000-8000-000000000111',NULL,'iot:equipment:edit','0','ENABLED','BUTTON');

INSERT IGNORE INTO `sys_product_menu` VALUES
('e3a1f000-0000-4000-8000-000000000f11','00000000-0000-0000-0000-000000000003','e3a1f000-0000-4000-8000-000000000110','2026-12-16 16:00:00.000000'),
('e3a1f000-0000-4000-8000-000000000f12','00000000-0000-0000-0000-000000000003','e3a1f000-0000-4000-8000-000000000111','2026-12-16 16:00:00.000000'),
('e3a1f000-0000-4000-8000-000000000f13','00000000-0000-0000-0000-000000000003','e3a1f000-0000-4000-8000-000000000112','2026-12-16 16:00:00.000000'),
('e3a1f000-0000-4000-8000-000000000f14','00000000-0000-0000-0000-000000000003','e3a1f000-0000-4000-8000-000000000121','2026-12-16 16:00:00.000000'),
('e3a1f000-0000-4000-8000-000000000f15','00000000-0000-0000-0000-000000000003','e3a1f000-0000-4000-8000-000000000122','2026-12-16 16:00:00.000000');

-- ============================================================
-- 2026-12-20：网关固件升级。与 sql/migrations/2026-12-20-gateway-firmware-upgrade.sql 保持一致。
-- ============================================================
CREATE TABLE IF NOT EXISTS `sys_upgrade_hardware` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `org_code` varchar(32) DEFAULT NULL COMMENT '归属机构编码；空=平台级固件',
  `firmware_type` tinyint NOT NULL COMMENT '固件类型：1-4G网关，2-工控网关，3-5G网关，4-其他网关',
  `app_type` tinyint NOT NULL COMMENT '协议 appType：1-4G，2-工控，3-5G，4-其他',
  `transfer_protocol` varchar(16) NOT NULL DEFAULT 'http' COMMENT '传输协议',
  `version` varchar(32) NOT NULL COMMENT '版本号',
  `differential` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否差分升级：0-否，1-是',
  `base_version` varchar(32) DEFAULT NULL COMMENT '差分升级基础版本号',
  `description` varchar(255) DEFAULT NULL COMMENT '固件描述',
  `file_path` varchar(512) DEFAULT NULL COMMENT '固件文件路径（/firmware/yyyy/MM/xxx.bin）',
  `file_url` varchar(512) DEFAULT NULL COMMENT '设备可访问的固件下载地址',
  `md5` varchar(33) DEFAULT NULL COMMENT '文件 MD5',
  `file_size` bigint DEFAULT NULL COMMENT '文件大小（字节）',
  `status` varchar(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_upgrade_hw_type_version` (`firmware_type`,`version`,`is_deleted`),
  KEY `idx_upgrade_hw_org` (`org_code`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='固件管理';

CREATE TABLE IF NOT EXISTS `sys_upgrade_record` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `org_code` varchar(32) DEFAULT NULL COMMENT '升级对象所属机构编码',
  `gateway_code` varchar(128) NOT NULL COMMENT '网关编码',
  `gateway_name` varchar(128) DEFAULT NULL COMMENT '网关名称快照',
  `firmware_id` varchar(36) NOT NULL COMMENT 'sys_upgrade_hardware.id',
  `upgrade_id` varchar(64) NOT NULL COMMENT '协议升级ID',
  `firmware_type` tinyint DEFAULT NULL COMMENT '固件类型快照',
  `app_type` tinyint DEFAULT NULL COMMENT '协议 appType 快照',
  `upgrade_type` tinyint NOT NULL DEFAULT '0' COMMENT '0-全量升级，1-差分升级',
  `source_version` varchar(32) DEFAULT NULL COMMENT '原始固件版本',
  `target_version` varchar(32) DEFAULT NULL COMMENT '目标固件版本',
  `transfer_protocol` varchar(16) DEFAULT NULL COMMENT '传输协议快照',
  `url` varchar(512) DEFAULT NULL COMMENT '下发给设备的下载地址',
  `md5` varchar(33) DEFAULT NULL COMMENT '固件 MD5 快照',
  `file_size` bigint DEFAULT NULL COMMENT '固件大小快照',
  `status` tinyint DEFAULT NULL COMMENT '原始协议状态：1-开始下载，2-下载成功，3-下载失败，4-升级开始，5-升级成功，6-升级失败',
  `status_text` varchar(32) DEFAULT NULL COMMENT '协议状态对应的中文描述',
  `percent` int DEFAULT '0' COMMENT '升级进度百分比',
  `event_id` int DEFAULT NULL COMMENT '关联 iot_gateway_command_log.event_id',
  `request_id` varchar(64) DEFAULT NULL COMMENT '幂等请求ID',
  `command_log_id` varchar(36) DEFAULT NULL COMMENT '关联 iot_gateway_command_log.id',
  `started_at` datetime(6) DEFAULT NULL COMMENT '升级开始时间',
  `finished_at` datetime(6) DEFAULT NULL COMMENT '升级结束时间（终态）',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime(6) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime(6) DEFAULT NULL,
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_upgrade_record_upgrade_id` (`upgrade_id`),
  KEY `idx_upgrade_record_gateway` (`gateway_code`,`create_time`),
  KEY `idx_upgrade_record_org_status` (`org_code`,`status`,`is_deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='升级记录';

CREATE TABLE IF NOT EXISTS `sys_upgrade_record_step` (
  `id` varchar(36) NOT NULL COMMENT '主键(UUID)',
  `record_id` varchar(36) NOT NULL COMMENT 'sys_upgrade_record.id',
  `upgrade_id` varchar(64) DEFAULT NULL COMMENT '协议升级ID（冗余）',
  `gateway_code` varchar(128) DEFAULT NULL COMMENT '网关编码（冗余）',
  `seq` int NOT NULL DEFAULT '0' COMMENT '上报步骤序号',
  `status` tinyint NOT NULL COMMENT '原始协议状态',
  `status_text` varchar(32) DEFAULT NULL COMMENT '状态描述',
  `percent` int DEFAULT NULL COMMENT '上报进度百分比',
  `node_id` varchar(11) DEFAULT NULL COMMENT '协议 nodeId',
  `event_id` int DEFAULT NULL COMMENT '上行 eventId',
  `reported_at` datetime(6) DEFAULT NULL COMMENT '状态上报时间',
  `create_time` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_upgrade_step_record` (`record_id`,`seq`),
  KEY `idx_upgrade_step_upgrade` (`upgrade_id`,`reported_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='升级步骤';

-- 菜单：按 perm/path 幂等复用现有 ID（admin-service DataInitializer 会先建菜单）。
INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f10',NULL,'2026-12-20 10:00:00.000000','Promotion','网关固件升级',NULL,'/production/gateway-firmware-upgrade',NULL,'27','ENABLED','DIR'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f11','production/gateway/firmware/firmwares','2026-12-20 10:00:00.000000','Files','固件管理',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/firmwares','production:gateway_firmware:firmware:page','10','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f12','production/gateway/firmware/upgrades','2026-12-20 10:00:00.000000','Upload','升级管理',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/upgrades','production:gateway_firmware:upgrade:page','20','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f13','production/gateway/firmware/upgrade-history','2026-12-20 10:00:00.000000','Clock','升级历史',
       (SELECT `id` FROM `sys_menu` WHERE `path` = '/production/gateway-firmware-upgrade' LIMIT 1),
       '/production/gateway/firmware/upgrade-history','production:gateway_firmware:history:page','30','ENABLED','MENU'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:page');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f21',NULL,'2026-12-20 10:00:00.000000',NULL,'查看',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:view','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:view');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f22',NULL,'2026-12-20 10:00:00.000000',NULL,'新增',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:create','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:create');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f23',NULL,'2026-12-20 10:00:00.000000',NULL,'编辑',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:edit','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:edit');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f24',NULL,'2026-12-20 10:00:00.000000',NULL,'删除',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:page' LIMIT 1),
       NULL,'production:gateway_firmware:firmware:delete','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:firmware:delete');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f25',NULL,'2026-12-20 10:00:00.000000',NULL,'升级下发',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:page' LIMIT 1),
       NULL,'production:gateway_firmware:upgrade:issue','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:upgrade:issue');

INSERT INTO `sys_menu`
  (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`)
SELECT 'e3a2b000-0000-4000-8000-000000000f26',NULL,'2026-12-20 10:00:00.000000',NULL,'查看步骤',
       (SELECT `id` FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:page' LIMIT 1),
       NULL,'production:gateway_firmware:history:view','0','ENABLED','BUTTON'
FROM (SELECT 1) AS src WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perm` = 'production:gateway_firmware:history:view');

INSERT IGNORE INTO `sys_product_menu` (`id`,`product_id`,`menu_id`,`created_at`)
SELECT UUID(),CONVERT('83cb3b52-80ff-4f50-b116-479007b6a2b3' USING utf8mb4) COLLATE utf8mb4_unicode_ci,
       m.`id` COLLATE utf8mb4_unicode_ci,'2026-12-20 10:00:00.000000'
FROM `sys_menu` m
WHERE m.`path` = '/production/gateway-firmware-upgrade'
   OR m.`perm` IN ('production:gateway_firmware:firmware:page',
                   'production:gateway_firmware:upgrade:page',
                   'production:gateway_firmware:history:page',
                   'production:gateway_firmware:firmware:view',
                   'production:gateway_firmware:firmware:create',
                   'production:gateway_firmware:firmware:edit',
                   'production:gateway_firmware:firmware:delete',
                   'production:gateway_firmware:upgrade:issue',
                   'production:gateway_firmware:history:view');

DROP TEMPORARY TABLE IF EXISTS `tmp_upgrade_menu_ids`;
CREATE TEMPORARY TABLE `tmp_upgrade_menu_ids`
  (`id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL PRIMARY KEY);
INSERT INTO `tmp_upgrade_menu_ids` (`id`)
SELECT `id` FROM `sys_menu`
WHERE `path` = '/production/gateway-firmware-upgrade'
   OR `perm` IN ('production:gateway_firmware:firmware:page',
                 'production:gateway_firmware:upgrade:page',
                 'production:gateway_firmware:history:page',
                 'production:gateway_firmware:firmware:view',
                 'production:gateway_firmware:firmware:create',
                 'production:gateway_firmware:firmware:edit',
                 'production:gateway_firmware:firmware:delete',
                 'production:gateway_firmware:upgrade:issue',
                 'production:gateway_firmware:history:view');

DROP PROCEDURE IF EXISTS `sp_backfill_upgrade_menu_ids`;
DELIMITER $$
CREATE PROCEDURE `sp_backfill_upgrade_menu_ids`()
BEGIN
  DECLARE done INT DEFAULT 0;
  DECLARE mid VARCHAR(36);
  DECLARE cur CURSOR FOR SELECT `id` FROM `tmp_upgrade_menu_ids`;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;
  OPEN cur;
  read_loop: LOOP
    FETCH cur INTO mid;
    IF done = 1 THEN LEAVE read_loop; END IF;
    UPDATE `sys_role` r
      INNER JOIN `sys_org` o ON r.`code` = CONCAT('ORG_ADMIN_', o.`code`)
      INNER JOIN `sys_product_org` po
        ON po.`org_id` COLLATE utf8mb4_unicode_ci = o.`id` COLLATE utf8mb4_unicode_ci
       AND po.`product_id` COLLATE utf8mb4_unicode_ci =
           CONVERT('83cb3b52-80ff-4f50-b116-479007b6a2b3' USING utf8mb4) COLLATE utf8mb4_unicode_ci
    SET r.`menu_ids` = CONCAT(
      TRIM(TRAILING ']' FROM COALESCE(r.`menu_ids`, '[]')),
      IF(TRIM(TRAILING ']' FROM COALESCE(r.`menu_ids`, '[]')) IN ('[', ''), '', ','),
      '"', CONVERT(mid USING utf8mb4) COLLATE utf8mb4_general_ci, '"]'
    )
    WHERE FIND_IN_SET(
      CONVERT(mid USING utf8mb4) COLLATE utf8mb4_general_ci,
      CONVERT(REPLACE(REPLACE(REPLACE(REPLACE(COALESCE(r.`menu_ids`, '[]'), '[', ''), ']', ''), '"', ''), ' ', '')
              USING utf8mb4) COLLATE utf8mb4_general_ci) = 0;
  END LOOP;
  CLOSE cur;
END$$
DELIMITER ;
CALL `sp_backfill_upgrade_menu_ids`();
DROP PROCEDURE `sp_backfill_upgrade_menu_ids`;
DROP TEMPORARY TABLE `tmp_upgrade_menu_ids`;

-- ---------- 2026-12-20：IOT 产品新增消息管理目录（超管专属） ----------
INSERT IGNORE INTO `sys_menu` (`id`,`component`,`created_at`,`icon`,`name`,`parent_id`,`path`,`perm`,`sort`,`status`,`type`) VALUES
('e3a1f200-0000-4000-8000-000000000110',NULL,'2026-12-20 18:20:00.000000','Monitor','消息管理','42b3d096-6e25-4fe2-b3d4-22a21b549049','/iot/message-manage',NULL,'91','ENABLED','DIR'),
('e3a1f200-0000-4000-8000-000000000111','iot/messages/monitor','2026-12-20 18:20:00.000000','DataLine','消息监控','e3a1f200-0000-4000-8000-000000000110','/iot/message-monitor','iot:message:monitor:page','10','ENABLED','MENU'),
('e3a1f200-0000-4000-8000-000000000112','iot/messages/statistics','2026-12-20 18:20:00.000000','TrendCharts','消息统计','e3a1f200-0000-4000-8000-000000000110','/iot/message-statistics','iot:message:statistics:page','20','ENABLED','MENU'),
('e3a1f200-0000-4000-8000-000000000121',NULL,'2026-12-20 18:20:00.000000',NULL,'查看详情','e3a1f200-0000-4000-8000-000000000111',NULL,'iot:message:monitor:view','0','ENABLED','BUTTON'),
('e3a1f200-0000-4000-8000-000000000122',NULL,'2026-12-20 18:20:00.000000',NULL,'查看统计','e3a1f200-0000-4000-8000-000000000112',NULL,'iot:message:statistics:view','0','ENABLED','BUTTON');
INSERT IGNORE INTO `sys_product_menu` (`id`,`product_id`,`menu_id`,`created_at`) VALUES
('e3a1f200-0000-4000-8000-000000000f11','00000000-0000-0000-0000-000000000003','e3a1f200-0000-4000-8000-000000000110','2026-12-20 18:20:00.000000'),
('e3a1f200-0000-4000-8000-000000000f12','00000000-0000-0000-0000-000000000003','e3a1f200-0000-4000-8000-000000000111','2026-12-20 18:20:00.000000'),
('e3a1f200-0000-4000-8000-000000000f13','00000000-0000-0000-0000-000000000003','e3a1f200-0000-4000-8000-000000000112','2026-12-20 18:20:00.000000'),
('e3a1f200-0000-4000-8000-000000000f14','00000000-0000-0000-0000-000000000003','e3a1f200-0000-4000-8000-000000000121','2026-12-20 18:20:00.000000'),
('e3a1f200-0000-4000-8000-000000000f15','00000000-0000-0000-0000-000000000003','e3a1f200-0000-4000-8000-000000000122','2026-12-20 18:20:00.000000');
