-- 消息管理模块建表与历史表迁移（幂等，可重复执行）
-- 兼容 MySQL 5.6：不使用 JSON 类型，JSON 字符串存 TEXT（BLOB/TEXT 不能带 DEFAULT）
-- 1) iot_message -> sys_message（仅当旧表存在且新表不存在时重命名）
SET @old_exists = (SELECT COUNT(*) FROM information_schema.tables
                   WHERE table_schema = DATABASE() AND table_name = 'iot_message');
SET @new_exists = (SELECT COUNT(*) FROM information_schema.tables
                   WHERE table_schema = DATABASE() AND table_name = 'sys_message');
SET @rename_sql = IF(@old_exists > 0 AND @new_exists = 0,
                     'RENAME TABLE `iot_message` TO `sys_message`',
                     'SELECT 1');
PREPARE stmt FROM @rename_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) 通知偏好表已废弃
DROP TABLE IF EXISTS `iot_notify_pref`;

-- 3) 消息管理表
CREATE TABLE IF NOT EXISTS `msg_message` (
  `id` varchar(36) NOT NULL,
  `product_code` varchar(64) NOT NULL COMMENT '产品模块编码',
  `biz_type` varchar(64) NOT NULL COMMENT '业务类型',
  `biz_id` varchar(64) NOT NULL COMMENT '业务Id',
  `title` varchar(255) NOT NULL,
  `content` varchar(4000) DEFAULT NULL,
  `template_code` varchar(64) DEFAULT NULL,
  `template_params` text,
  `send_time` datetime(6) DEFAULT NULL COMMENT '定时推送时间，空=立即',
  `status` varchar(16) NOT NULL COMMENT 'CREATED/SCHEDULED/SENDING/SENT/PARTIAL/FAILED/CANCELLED',
  `org_code` varchar(32) DEFAULT NULL,
  `creator` varchar(36) DEFAULT NULL,
  `idempotency_key` varchar(128) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_idem` (`idempotency_key`),
  KEY `idx_msg_biz` (`product_code`,`biz_type`,`biz_id`),
  KEY `idx_msg_status_send` (`status`,`send_time`),
  KEY `idx_msg_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息主记录';

CREATE TABLE IF NOT EXISTS `msg_receiver` (
  `id` varchar(36) NOT NULL,
  `message_id` varchar(36) NOT NULL,
  `user_id` varchar(36) DEFAULT NULL,
  `openid` varchar(128) DEFAULT NULL,
  `phone` varchar(64) DEFAULT NULL,
  `ding_talk_user_id` varchar(128) DEFAULT NULL,
  `channels` text,
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_recv_message` (`message_id`),
  KEY `idx_recv_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息接收人快照';

CREATE TABLE IF NOT EXISTS `msg_delivery` (
  `id` varchar(36) NOT NULL,
  `message_id` varchar(36) NOT NULL,
  `receiver_id` varchar(36) NOT NULL,
  `channel` varchar(16) NOT NULL,
  `template_id` varchar(128) DEFAULT NULL,
  `payload` text,
  `status` varchar(16) NOT NULL,
  `attempts` int DEFAULT '0',
  `provider_msg_id` varchar(128) DEFAULT NULL,
  `sent_at` datetime(6) DEFAULT NULL,
  `delivered_at` datetime(6) DEFAULT NULL,
  `read_at` datetime(6) DEFAULT NULL,
  `fail_reason` varchar(1000) DEFAULT NULL,
  `next_retry_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_del_message` (`message_id`),
  KEY `idx_del_receiver` (`receiver_id`),
  KEY `idx_del_retry` (`status`,`next_retry_at`),
  KEY `idx_del_provider` (`provider_msg_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='渠道投递记录';

CREATE TABLE IF NOT EXISTS `msg_template` (
  `id` varchar(36) NOT NULL,
  `code` varchar(64) NOT NULL,
  `channel` varchar(16) NOT NULL,
  `provider_template_id` varchar(128) DEFAULT NULL,
  `content_template` varchar(4000) DEFAULT NULL,
  `param_schema` text,
  `enabled` tinyint DEFAULT '1',
  `org_code` varchar(32) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_tpl` (`code`,`channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息模板';

CREATE TABLE IF NOT EXISTS `msg_channel_config` (
  `id` varchar(36) NOT NULL,
  `channel` varchar(16) NOT NULL,
  `app_id` varchar(128) DEFAULT NULL,
  `secret_ref` varchar(255) DEFAULT NULL,
  `enabled` tinyint DEFAULT '1',
  `rate_limit` int DEFAULT NULL,
  `retry_policy` varchar(255) DEFAULT NULL,
  `org_code` varchar(32) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_channel` (`channel`,`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='渠道配置';

CREATE TABLE IF NOT EXISTS `msg_message_event` (
  `id` varchar(36) NOT NULL,
  `message_id` varchar(36) DEFAULT NULL,
  `delivery_id` varchar(36) DEFAULT NULL,
  `from_status` varchar(16) DEFAULT NULL,
  `to_status` varchar(16) DEFAULT NULL,
  `operator` varchar(64) DEFAULT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_event_message` (`message_id`),
  KEY `idx_event_delivery` (`delivery_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='消息状态变更流水';

-- 4) 渠道配置种子（短信/电话暂未接供应商，默认禁用）
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WEB',NULL,NULL,1,NULL,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='WEB' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WECHAT_MP',NULL,'env:WX_MP_APP_SECRET',1,200,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='WECHAT_MP' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'MINI_APP',NULL,'env:WX_MINI_APP_SECRET',1,200,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='MINI_APP' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'DINGTALK',NULL,'env:DINGTALK_SECRET',1,60,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='DINGTALK' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'SMS',NULL,NULL,0,NULL,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='SMS' AND `org_code` IS NULL);
INSERT INTO `msg_channel_config` (`id`,`channel`,`app_id`,`secret_ref`,`enabled`,`rate_limit`,`retry_policy`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'PHONE',NULL,NULL,0,NULL,NULL,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_channel_config` WHERE `channel`='PHONE' AND `org_code` IS NULL);

-- 5) 模板种子（迁移自历史硬编码模板 ID）
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','WECHAT_MP','imfdx35QkWA3KK_ETmtQ_p0Kv-S_f8xyjSkYtSTjgXo',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM_LEVEL','WECHAT_MP','imfdx35QkWA3KK_ETmtQ_p0Kv-S_f8xyjSkYtSTjgXo',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM_LEVEL' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'BINDING_SUCCESS','WECHAT_MP','MMxgHozfBRWEapH3qhirtS7_I6cGWIBbRw7XQP3Sw2s',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='BINDING_SUCCESS' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'WEATHER_WARN','WECHAT_MP','7oML5L5OUR4xnkkAYEsX_JOygrwA7xb-0WEFyoVMqGk',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='WEATHER_WARN' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'REPEAT_REMIND','WECHAT_MP','MRC945-dH8WSItqT0OJfG3fed58teRpuXqDIMGKrrsE',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='REPEAT_REMIND' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'BCH_WARN','WECHAT_MP','7oML5L5OUR4xnkkAYEsX_JOygrwA7xb-0WEFyoVMqGk',NULL,'{"url":"http://www.kebaidata.com"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='BCH_WARN' AND `channel`='WECHAT_MP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','MINI_APP','','','{"page":"pages/index/index"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='MINI_APP');
INSERT INTO `msg_template` (`id`,`code`,`channel`,`provider_template_id`,`content_template`,`param_schema`,`enabled`,`org_code`,`created_at`,`updated_at`)
SELECT UUID(),'ALARM','DINGTALK','','','{"titlePrefix":"钉钉消息推送"}',1,NULL,NOW(),NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `msg_template` WHERE `code`='ALARM' AND `channel`='DINGTALK');
