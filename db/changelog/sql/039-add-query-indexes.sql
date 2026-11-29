-- 高频查询复合索引：告警存在性、节点统计、编码查询、产品授权
CREATE INDEX idx_iot_alarm_open_rule ON iot_alarm (device_id, rule, status);
CREATE INDEX idx_iot_sensor_node ON iot_sensor (node_code, is_deleted);
CREATE INDEX idx_iot_device_ctrl_node ON iot_device_ctrl (node_code, is_deleted);
CREATE INDEX idx_iot_node_gateway ON iot_node (gateway_code, is_deleted);
CREATE INDEX idx_iot_gateway_code ON iot_gateway (gateway_code);
CREATE INDEX idx_iot_sensor_code ON iot_sensor (sensor_code);
CREATE INDEX idx_iot_device_ctrl_code ON iot_device_ctrl (device_code);
CREATE INDEX idx_sys_product_status ON sys_product (status);
CREATE INDEX idx_sys_product_org_org ON sys_product_org (org_id);
