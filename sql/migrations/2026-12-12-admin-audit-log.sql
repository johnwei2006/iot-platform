-- 管理端写操作审计落库（幂等）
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
