-- 增量补丁：网关二维码绑定事件表（2026-12）
-- 适用已按旧基线建库的环境；新环境直接执行 sql/iot-mysql.sql 即可（已包含本表）。
CREATE TABLE IF NOT EXISTS `iot_gateway_bind_log` (
  `id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键',
  `gateway_id` varchar(36) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关ID（iot_gateway.id）',
  `gateway_code` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '网关编码',
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'BIND' COMMENT 'BIND（预留 UNBIND）',
  `org_code` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '绑定到的机构编码',
  `operator_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'USER=机构用户 / WECHAT=微信扫码开通',
  `operator_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'userId 或 openid',
  `created_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_bind_gateway` (`gateway_code`),
  KEY `idx_bind_org` (`org_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='网关归属绑定事件（扫码绑定/自动开通）';
