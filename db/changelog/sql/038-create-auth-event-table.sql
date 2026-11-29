-- 认证审计事件：替代 MongoDB auth_events，仅追加写入，不提供查询接口
CREATE TABLE IF NOT EXISTS `sys_auth_event` (
  `id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '主键(UUID)',
  `type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '事件类型：LOGIN_SUCCESS/LOGIN_FAILED/LOGOUT/REVOKE_ALL/REFRESH_REUSE/SSO_EXCHANGE',
  `user_id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL,
  `username` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL,
  `client_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL,
  `ip` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL,
  `detail` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL,
  `at` datetime(6) NOT NULL COMMENT '事件时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_auth_event_type`(`type`) USING BTREE,
  INDEX `idx_auth_event_at`(`at`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '认证审计事件' ROW_FORMAT = Dynamic;
