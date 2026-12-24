-- ============================================================
-- 2026-12-24：臭氧机虚拟网关（IA100G_GW）线上寻址修正
-- 背景：0x18/0x19/0x1A 线上协议的 nodeId 为 11 字节定长字符串，
--   现网节点码 IA100G_GW_C1 / IA100G_GW_K1 均为 12 字符，无法上线
--   （编码器 writePadded 直接拒绝；真实固件同样发不出来）。
-- 同时：12 台控制设备 channel 全部为 1，而 0x19 下发与 0x1A 状态回填
--   均按 node + channel 寻址，通道冲突会导致控制串线，需重排为 1..12。
-- 处理：
--   1) 节点改名 IA100G_GW_C1 -> IA100GW_C1、IA100G_GW_K1 -> IA100GW_K1
--      （同步 iot_sensor.node_code / iot_device_ctrl.node_code；
--        iot_control_log.node_id 为历史记录，保留旧值不改）。
--   2) 控制节点设备通道按工艺顺序重排：电源1 制氧机2 冷水机3 风扇4
--      工作模式5 PID6 工作电流设定7 臭氧浓度设定8 冷水温度设定9
--      单机调试10 消音11 清除报警12。
-- 兼容 MySQL 5.6；幂等，可重复执行（旧码不存在时各 UPDATE 零行命中）。
-- ============================================================
SET NAMES utf8mb4;

-- 1a) 采集节点引用改名
UPDATE `iot_sensor`
SET `node_code` = 'IA100GW_C1'
WHERE `node_code` = 'IA100G_GW_C1' AND `is_deleted` = 0;

-- 1b) 控制节点引用改名
UPDATE `iot_device_ctrl`
SET `node_code` = 'IA100GW_K1'
WHERE `node_code` = 'IA100G_GW_K1' AND `is_deleted` = 0;

-- 1c) 节点本身改名（先改引用后改本表，避免引用悬空）
UPDATE `iot_node`
SET `node_code` = 'IA100GW_C1', `update_time` = NOW()
WHERE `node_code` = 'IA100G_GW_C1' AND `is_deleted` = 0;

UPDATE `iot_node`
SET `node_code` = 'IA100GW_K1', `update_time` = NOW()
WHERE `node_code` = 'IA100G_GW_K1' AND `is_deleted` = 0;

-- 2) 控制设备通道重排（FIELD 返回 1..12；不在清单内的设备不动）
UPDATE `iot_device_ctrl`
SET `channel` = FIELD(`device_code`,
  'c_TPP1031_IA100G001_ozonePower',       -- 1 臭氧发生器电源
  'c_TPP1031_IA100G001_oxygenGen',        -- 2 制氧机
  'c_TPP1031_IA100G001_cooler',           -- 3 冷水机
  'c_TPP1031_IA100G001_fan',              -- 4 风扇
  'c_TPP1031_IA100G001_workMode',         -- 5 工作模式
  'c_TPP1031_IA100G001_pidMode',          -- 6 PID 控制
  'c_TPP1031_IA100G001_currentSetpoint',  -- 7 工作电流设定
  'c_TPP1031_IA100G001_ozoneSetpoint',    -- 8 臭氧浓度设定
  'c_TPP1031_IA100G001_coolTempSetpoint', -- 9 冷水温度设定
  'c_TPP1031_IA100G001_debugEntry',       -- 10 单机调试
  'c_TPP1031_IA100G001_alarmSilence',     -- 11 消音
  'c_TPP1031_IA100G001_alarmClear')       -- 12 清除报警
WHERE `node_code` = 'IA100GW_K1' AND `is_deleted` = 0
  AND `device_code` IN (
    'c_TPP1031_IA100G001_ozonePower',
    'c_TPP1031_IA100G001_oxygenGen',
    'c_TPP1031_IA100G001_cooler',
    'c_TPP1031_IA100G001_fan',
    'c_TPP1031_IA100G001_workMode',
    'c_TPP1031_IA100G001_pidMode',
    'c_TPP1031_IA100G001_currentSetpoint',
    'c_TPP1031_IA100G001_ozoneSetpoint',
    'c_TPP1031_IA100G001_coolTempSetpoint',
    'c_TPP1031_IA100G001_debugEntry',
    'c_TPP1031_IA100G001_alarmSilence',
    'c_TPP1031_IA100G001_alarmClear');

-- 3) 网关切换为内置协议网关：IA100G_GW 原 gateway_kind=THIRD_REST，
--    platform_java 会把控制下行路由到 third.downlink（无第三方适配服务消费，
--    指令永远 PENDING）。GatewayMock/真实固件走 ProxyTcp 内置协议，
--    下行需进 proxy.downlink，故 kind 必须为 BUILTIN。
--    （iot_third_device_mapping 的第三方 REST 接入如未来恢复，需另行评估改回。）
UPDATE `iot_gateway`
SET `gateway_kind` = 'BUILTIN'
WHERE `gateway_code` = 'IA100G_GW' AND `gateway_kind` = 'THIRD_REST';

-- 3b) 第三方映射行同步新节点码（保持一致性；kind=BUILTIN 后此表暂不参与路由）
UPDATE `iot_third_device_mapping`
SET `collect_node_code` = 'IA100GW_C1', `control_node_code` = 'IA100GW_K1',
    `update_time` = NOW()
WHERE `gateway_code` = 'IA100G_GW'
  AND (`collect_node_code` = 'IA100G_GW_C1' OR `control_node_code` = 'IA100G_GW_K1');

-- 验证（可选）：
-- SELECT node_code, COUNT(*) FROM iot_node WHERE node_code LIKE 'IA100G%' GROUP BY node_code;
-- SELECT device_code, channel FROM iot_device_ctrl WHERE node_code='IA100GW_K1' ORDER BY channel;
-- SELECT gateway_code, gateway_kind FROM iot_gateway WHERE gateway_code='IA100G_GW';
