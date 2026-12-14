-- ============================================================
-- 2026-12-15：AI 助手（iot-ai 智能体服务）
-- 幂等脚本，可重复执行。
--
-- 说明：
--   1. 新建四张表，全部带 org_code，由 iot-ai 服务按机构过滤：
--      ai_km_document  知识库文档（content_text 保存提取出的全文，用于重建索引）
--      ai_km_chunk     知识库分块（向量本体存放在 Milvus，这里只存文本）
--      ai_chat_session 对话会话（subject 为登录用户）
--      ai_chat_message 对话消息
--   2. 新增独立产品「AI 助手」（code=AI，根路径 /ai），其下两个一级菜单：
--      /ai/chat     AI 对话     component=ai/chat/index      perm=ai:chat:page
--      /ai/knowledge 知识库管理 component=ai/knowledge/index perm=ai:knowledge:page
--   3. 菜单绑定 AI 产品。存量机构需在「机构产品」页分配「AI 助手」后，
--      由 syncOrgAdminRole 同步机构管理员角色的 menu_ids。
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
