-- =====================================================================
-- 2026-12-19 iA100G 臭氧气一体机装备类型/装备成员/third_party 配置（幂等）
-- 目标库：MySQL 5.6 / iot-platform
-- 约定：
--   厂商编码 TPP1031；外部设备 ID IA100G001；虚拟网关 IA100G_GW
--   采集节点 IA100G_GW_C1；控制节点 IA100G_GW_K1
--   装备类型 IA100G；定制页 ui_page_name='ia100g'
--   不引入 MQTT；第三方仅 REST PULL + REST OUT 模板
-- 注意：rest_base_url / 控制路径与寄存器为占位，待用户提供后 UPDATE 本脚本或后续迁移覆盖。
-- =====================================================================

-- ---------- 1. 必要字典补充 ----------
INSERT IGNORE INTO `iot_sensor_class` (`class`,`class_name`,`class_name_en`,`unit`,`scale`,`data_type`) VALUES
 ('531','臭氧产量','Ozone output','g/h',NULL,NULL),
 ('991','电流','Current','A',NULL,NULL),
 ('992','功率','Power','W',NULL,NULL),
 ('993','频率','Frequency','Hz',NULL,NULL);

INSERT IGNORE INTO `iot_sensor_class_type` (`class_type`,`class`,`class_type_name`,`model`,`description`) VALUES
 ('5311','531','臭氧产量','','iA100G'),
 ('9911','991','电流','','iA100G'),
 ('9921','992','功率','','iA100G'),
 ('9931','993','频率','','iA100G');

INSERT IGNORE INTO `iot_device_class` (`class`,`class_name`,`switch_mode`,`on_name`,`off_name`,`stop_name`,`set_name`) VALUES
 ('93','臭氧机控制器',1,'启动','停止','停止',''),
 ('99','开关',2,'打开','关闭','','');

INSERT IGNORE INTO `iot_device_class_type` (`type`,`type_name`,`device_class`,`model`,`desc_info`,`updated_time`) VALUES
 ('9901','开关','99','','默认类型',NOW()),
 ('9301','工作模式','93','','iA100G',NOW()),
 ('9302','PID 控制','93','','iA100G',NOW()),
 ('9303','臭氧浓度设定','93','','iA100G',NOW()),
 ('9304','工作电流设定','93','','iA100G',NOW()),
 ('9305','冷水温度设定','93','','iA100G',NOW()),
 ('9306','报警控制','93','','iA100G',NOW()),
 ('9307','单机调试','93','','iA100G',NOW());

-- ---------- 2. 装备类型与规格 ----------
INSERT IGNORE INTO `iot_equipment_class`
 (`id`,`code`,`default_name`,`ui_page_name`,`create_by`,`create_time`)
VALUES
 ('eqc-ia100g-0001','IA100G','iA100G 臭氧气一体机','ia100g','migration',NOW());

INSERT IGNORE INTO `iot_equipment_class_sensor` (`id`,`class_code`,`seq`,`sensor_class_type`,`default_name`) VALUES
 ('eqcs-ia100g-01','IA100G',1,'5301','臭氧浓度'),
 ('eqcs-ia100g-02','IA100G',2,'5311','臭氧产量'),
 ('eqcs-ia100g-03','IA100G',3,'9911','工作电流'),
 ('eqcs-ia100g-04','IA100G',4,'5701','氧气浓度'),
 ('eqcs-ia100g-05','IA100G',5,'4301','氧气流量'),
 ('eqcs-ia100g-06','IA100G',6,'4501','氧气压力'),
 ('eqcs-ia100g-07','IA100G',7,'2001','冷水进水温度'),
 ('eqcs-ia100g-08','IA100G',8,'2001','冷水出水温度'),
 ('eqcs-ia100g-09','IA100G',9,'4301','冷却水流量'),
 ('eqcs-ia100g-10','IA100G',10,'4501','冷却水压力'),
 ('eqcs-ia100g-11','IA100G',11,'9101','水流开关'),
 ('eqcs-ia100g-12','IA100G',12,'2001','环境温度'),
 ('eqcs-ia100g-13','IA100G',13,'2101','环境湿度'),
 ('eqcs-ia100g-14','IA100G',14,'9901','电源电压'),
 ('eqcs-ia100g-15','IA100G',15,'9911','电源电流'),
 ('eqcs-ia100g-16','IA100G',16,'9931','电源频率'),
 ('eqcs-ia100g-17','IA100G',17,'9921','功率'),
 ('eqcs-ia100g-18','IA100G',18,'9101','运行状态'),
 ('eqcs-ia100g-19','IA100G',19,'9801','累计运行');

INSERT IGNORE INTO `iot_equipment_class_device` (`id`,`class_code`,`seq`,`device_class_type`,`default_name`) VALUES
 ('eqcd-ia100g-01','IA100G',1,'9901','臭氧发生器电源'),
 ('eqcd-ia100g-02','IA100G',2,'9901','制氧机'),
 ('eqcd-ia100g-03','IA100G',3,'9901','冷水机'),
 ('eqcd-ia100g-04','IA100G',4,'9901','风扇'),
 ('eqcd-ia100g-05','IA100G',5,'9301','工作模式'),
 ('eqcd-ia100g-06','IA100G',6,'9302','PID 控制'),
 ('eqcd-ia100g-07','IA100G',7,'9303','臭氧浓度设定'),
 ('eqcd-ia100g-08','IA100G',8,'9304','工作电流设定'),
 ('eqcd-ia100g-09','IA100G',9,'9305','冷水温度设定'),
 ('eqcd-ia100g-10','IA100G',10,'9306','消音'),
 ('eqcd-ia100g-11','IA100G',11,'9306','清除报警'),
 ('eqcd-ia100g-12','IA100G',12,'9307','单机调试');

-- ---------- 3. 虚拟网关与节点 ----------
INSERT IGNORE INTO `iot_gateway`
 (`id`,`gateway_code`,`name`,`status`,`org_code`,`gateway_kind`,`vendor_code`,`created_at`,`updated_at`)
VALUES
 ('gw-ia100g-0001','IA100G_GW','iA100G 第三方虚拟网关','OFFLINE','000001','THIRD_REST','TPP1031',NOW(),NOW());

INSERT IGNORE INTO `iot_node`
 (`id`,`org_code`,`node_code`,`node_name`,`gateway_code`,`node_type`,`online`,`create_time`,`update_time`,`is_deleted`)
VALUES
 ('node-ia100g-c1','000001','IA100G_GW_C1','iA100G 采集节点','IA100G_GW',4,1,NOW(),NOW(),0),
 ('node-ia100g-k1','000001','IA100G_GW_K1','iA100G 控制节点','IA100G_GW',4,1,NOW(),NOW(),0);

-- ---------- 4. 传感器成员（19 项） ----------
INSERT IGNORE INTO `iot_sensor`
 (`id`,`org_code`,`sensor_code`,`sensor_name`,`node_code`,`sensor_class`,`sensor_class_type`,`status`,`unit`,`scale`,`channel`,`create_time`,`is_deleted`)
VALUES
 ('sens-ia100g-01','000001','s_TPP1031_IA100G001_ozoneConcentration','臭氧浓度','IA100G_GW_C1','53','5301',0,'mg/L',2,'1',NOW(),0),
 ('sens-ia100g-02','000001','s_TPP1031_IA100G001_ozoneOutput','臭氧产量','IA100G_GW_C1','531','5311',0,'g/h',2,'2',NOW(),0),
 ('sens-ia100g-03','000001','s_TPP1031_IA100G001_workingCurrent','工作电流','IA100G_GW_C1','991','9911',0,'A',2,'3',NOW(),0),
 ('sens-ia100g-04','000001','s_TPP1031_IA100G001_oxygenConcentration','氧气浓度','IA100G_GW_C1','57','5701',0,'%Vol',2,'4',NOW(),0),
 ('sens-ia100g-05','000001','s_TPP1031_IA100G001_oxygenFlow','氧气流量','IA100G_GW_C1','43','4301',0,'L/min',2,'5',NOW(),0),
 ('sens-ia100g-06','000001','s_TPP1031_IA100G001_oxygenPressure','氧气压力','IA100G_GW_C1','45','4501',0,'kPa',2,'6',NOW(),0),
 ('sens-ia100g-07','000001','s_TPP1031_IA100G001_coolInTemp','冷水进水温度','IA100G_GW_C1','20','2001',0,'℃',2,'7',NOW(),0),
 ('sens-ia100g-08','000001','s_TPP1031_IA100G001_coolOutTemp','冷水出水温度','IA100G_GW_C1','20','2001',0,'℃',2,'8',NOW(),0),
 ('sens-ia100g-09','000001','s_TPP1031_IA100G001_coolFlow','冷却水流量','IA100G_GW_C1','43','4301',0,'L/min',2,'9',NOW(),0),
 ('sens-ia100g-10','000001','s_TPP1031_IA100G001_coolPressure','冷却水压力','IA100G_GW_C1','45','4501',0,'kPa',2,'10',NOW(),0),
 ('sens-ia100g-11','000001','s_TPP1031_IA100G001_waterFlowSwitch','水流开关','IA100G_GW_C1','91','9101',0,'',0,'11',NOW(),0),
 ('sens-ia100g-12','000001','s_TPP1031_IA100G001_envTemp','环境温度','IA100G_GW_C1','20','2001',0,'℃',2,'12',NOW(),0),
 ('sens-ia100g-13','000001','s_TPP1031_IA100G001_envHumidity','环境湿度','IA100G_GW_C1','21','2101',0,'%RH',2,'13',NOW(),0),
 ('sens-ia100g-14','000001','s_TPP1031_IA100G001_powerVoltage','电源电压','IA100G_GW_C1','99','9901',0,'V',2,'14',NOW(),0),
 ('sens-ia100g-15','000001','s_TPP1031_IA100G001_powerCurrent','电源电流','IA100G_GW_C1','991','9911',0,'A',2,'15',NOW(),0),
 ('sens-ia100g-16','000001','s_TPP1031_IA100G001_powerFrequency','电源频率','IA100G_GW_C1','993','9931',0,'Hz',2,'16',NOW(),0),
 ('sens-ia100g-17','000001','s_TPP1031_IA100G001_powerPower','功率','IA100G_GW_C1','992','9921',0,'W',2,'17',NOW(),0),
 ('sens-ia100g-18','000001','s_TPP1031_IA100G001_runStatus','运行状态','IA100G_GW_C1','91','9101',0,'',0,'18',NOW(),0),
 ('sens-ia100g-19','000001','s_TPP1031_IA100G001_runtimeHours','累计运行','IA100G_GW_C1','98','9801',0,'h',2,'19',NOW(),0);

-- ---------- 5. 控制设备成员（12 项） ----------
INSERT IGNORE INTO `iot_device_ctrl`
 (`id`,`org_code`,`device_code`,`device_name`,`device_class`,`device_class_type`,`node_code`,`status`,`online`,`auto`,`channel`,`create_time`,`is_deleted`)
VALUES
 ('dev-ia100g-01','000001','c_TPP1031_IA100G001_ozonePower','臭氧发生器电源','99','9901','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-02','000001','c_TPP1031_IA100G001_oxygenGen','制氧机','99','9901','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-03','000001','c_TPP1031_IA100G001_cooler','冷水机','99','9901','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-04','000001','c_TPP1031_IA100G001_fan','风扇','99','9901','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-05','000001','c_TPP1031_IA100G001_workMode','工作模式','93','9301','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-06','000001','c_TPP1031_IA100G001_pidMode','PID 控制','93','9302','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-07','000001','c_TPP1031_IA100G001_ozoneSetpoint','臭氧浓度设定','93','9303','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-08','000001','c_TPP1031_IA100G001_currentSetpoint','工作电流设定','93','9304','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-09','000001','c_TPP1031_IA100G001_coolTempSetpoint','冷水温度设定','93','9305','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-10','000001','c_TPP1031_IA100G001_alarmSilence','消音','93','9306','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-11','000001','c_TPP1031_IA100G001_alarmClear','清除报警','93','9306','IA100G_GW_K1','0',1,1,'1',NOW(),0),
 ('dev-ia100g-12','000001','c_TPP1031_IA100G001_debugEntry','单机调试','93','9307','IA100G_GW_K1','0',1,1,'1',NOW(),0);

-- ---------- 6. third_party 厂商/端点/设备/指标/控制配置 ----------
INSERT IGNORE INTO `iot_third_vendor`
 (`id`,`vendor_code`,`vendor_name`,`status`,`remark`,`create_time`,`update_time`,`is_deleted`)
VALUES
 ('tp-vendor-ia100g','TPP1031','昆仑通态 iA100G 臭氧气一体机',0,'REST PULL 桥接',NOW(),NOW(),0);

INSERT IGNORE INTO `iot_third_endpoint`
 (`id`,`vendor_code`,`channel_type`,`direction`,`status`,`gateway_code`,`auth_type`,`extra_params`,`rest_base_url`,`poll_interval_seconds`,`create_time`,`update_time`,`is_deleted`)
VALUES
 ('tp-endpoint-ia100g','TPP1031','REST','PULL',0,'IA100G_GW','NONE',
  '{"paths":{"devices":"/api/v1/ia100g/devices","control":"/api/v1/ia100g/control"}}',
  'http://127.0.0.1:18080',30,NOW(),NOW(),0);

INSERT IGNORE INTO `iot_third_device_mapping`
 (`id`,`vendor_code`,`gateway_code`,`external_device_id`,`device_category`,`collect_node_code`,`control_node_code`,`extra_params`,`status`,`create_time`,`update_time`,`is_deleted`)
VALUES
 ('tp-device-ia100g','TPP1031','IA100G_GW','IA100G001','IA100G','IA100G_GW_C1','IA100G_GW_K1',
  '{"model":"iA100G-WB-2"}',0,NOW(),NOW(),0);

-- external_metric 与桥接 JSON metrics 键一一对应；scale/offset 暂为 1/0，待原始量纲确认后覆盖。
INSERT IGNORE INTO `iot_third_metric_mapping`
 (`id`,`vendor_code`,`external_device_id`,`external_metric`,`data_kind`,`sensor_code`,`channel`,`sensor_class_type`,`unit`,`scale`,`offset_value`,`status`,`create_time`,`update_time`,`is_deleted`)
VALUES
 ('tp-mm-ia100g-01','TPP1031','IA100G001','ozoneConcentration','SENSOR','s_TPP1031_IA100G001_ozoneConcentration',1,'5301','mg/L',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-02','TPP1031','IA100G001','ozoneOutput','SENSOR','s_TPP1031_IA100G001_ozoneOutput',2,'5311','g/h',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-03','TPP1031','IA100G001','workingCurrent','SENSOR','s_TPP1031_IA100G001_workingCurrent',3,'9911','A',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-04','TPP1031','IA100G001','oxygenConcentration','SENSOR','s_TPP1031_IA100G001_oxygenConcentration',4,'5701','%Vol',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-05','TPP1031','IA100G001','oxygenFlow','SENSOR','s_TPP1031_IA100G001_oxygenFlow',5,'4301','L/min',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-06','TPP1031','IA100G001','oxygenPressure','SENSOR','s_TPP1031_IA100G001_oxygenPressure',6,'4501','kPa',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-07','TPP1031','IA100G001','coolInTemp','SENSOR','s_TPP1031_IA100G001_coolInTemp',7,'2001','℃',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-08','TPP1031','IA100G001','coolOutTemp','SENSOR','s_TPP1031_IA100G001_coolOutTemp',8,'2001','℃',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-09','TPP1031','IA100G001','coolFlow','SENSOR','s_TPP1031_IA100G001_coolFlow',9,'4301','L/min',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-10','TPP1031','IA100G001','coolPressure','SENSOR','s_TPP1031_IA100G001_coolPressure',10,'4501','kPa',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-11','TPP1031','IA100G001','waterFlowSwitch','SENSOR','s_TPP1031_IA100G001_waterFlowSwitch',11,'9101','',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-12','TPP1031','IA100G001','envTemp','SENSOR','s_TPP1031_IA100G001_envTemp',12,'2001','℃',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-13','TPP1031','IA100G001','envHumidity','SENSOR','s_TPP1031_IA100G001_envHumidity',13,'2101','%RH',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-14','TPP1031','IA100G001','powerVoltage','SENSOR','s_TPP1031_IA100G001_powerVoltage',14,'9901','V',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-15','TPP1031','IA100G001','powerCurrent','SENSOR','s_TPP1031_IA100G001_powerCurrent',15,'9911','A',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-16','TPP1031','IA100G001','powerFrequency','SENSOR','s_TPP1031_IA100G001_powerFrequency',16,'9931','Hz',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-17','TPP1031','IA100G001','powerPower','SENSOR','s_TPP1031_IA100G001_powerPower',17,'9921','W',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-18','TPP1031','IA100G001','runStatus','SENSOR','s_TPP1031_IA100G001_runStatus',18,'9101','',1,0,0,NOW(),NOW(),0),
 ('tp-mm-ia100g-19','TPP1031','IA100G001','runtimeHours','SENSOR','s_TPP1031_IA100G001_runtimeHours',19,'9801','h',1,0,0,NOW(),NOW(),0);

-- 控制模板：路径与寄存器为占位；feedback_mode 统一 POLL_STATUS，回读 runStatus。
INSERT IGNORE INTO `iot_third_control_mapping`
 (`id`,`vendor_code`,`device_category`,`action`,`http_path`,`body_template`,`success_condition`,`feedback_mode`,`extra_params`,`status`,`create_time`,`update_time`)
VALUES
 ('tp-cm-ia100g-on','TPP1031','IA100G','ON','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"ON","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-off','TPP1031','IA100G','OFF','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"OFF","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-stop','TPP1031','IA100G','STOP','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"STOP","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-exit','TPP1031','IA100G','EXIT','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"EXIT","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-mode-auto','TPP1031','IA100G','MODE_AUTO','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"MODE_AUTO","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-mode-debug','TPP1031','IA100G','MODE_DEBUG','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"MODE_DEBUG","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-mode-cycle','TPP1031','IA100G','MODE_CYCLE','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"MODE_CYCLE","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-mode-timer','TPP1031','IA100G','MODE_TIMER','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"MODE_TIMER","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-pid-auto','TPP1031','IA100G','PID_AUTO','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"PID_AUTO","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-pid-manual','TPP1031','IA100G','PID_MANUAL','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"PID_MANUAL","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-set-ozone','TPP1031','IA100G','SET_OZONE','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"SET_OZONE","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"ozoneConcentration"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-set-current','TPP1031','IA100G','SET_CURRENT','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"SET_CURRENT","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"workingCurrent"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-set-cool-temp','TPP1031','IA100G','SET_COOL_TEMP','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"SET_COOL_TEMP","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"coolOutTemp"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-o2-on','TPP1031','IA100G','DEBUG_OXYGEN_ON','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_OXYGEN_ON","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-o2-off','TPP1031','IA100G','DEBUG_OXYGEN_OFF','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_OXYGEN_OFF","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-cooler-on','TPP1031','IA100G','DEBUG_COOLER_ON','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_COOLER_ON","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-cooler-off','TPP1031','IA100G','DEBUG_COOLER_OFF','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_COOLER_OFF","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-power-on','TPP1031','IA100G','DEBUG_POWER_ON','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_POWER_ON","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-debug-power-off','TPP1031','IA100G','DEBUG_POWER_OFF','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"DEBUG_POWER_OFF","value":"{value}"}','code=200','POLL_STATUS','{"statusMetric":"runStatus"}',0,NOW(),NOW()),
 ('tp-cm-ia100g-alarm-silence','TPP1031','IA100G','ALARM_SILENCE','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"ALARM_SILENCE","value":"{value}"}','code=200','SYNC_RESULT','{}',0,NOW(),NOW()),
 ('tp-cm-ia100g-alarm-clear','TPP1031','IA100G','ALARM_CLEAR','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"ALARM_CLEAR","value":"{value}"}','code=200','SYNC_RESULT','{}',0,NOW(),NOW()),
 ('tp-cm-ia100g-timer-reset','TPP1031','IA100G','TIMER_RESET','/api/v1/ia100g/control','{"deviceId":"{externalId}","action":"TIMER_RESET","value":"{value}"}','code=200','SYNC_RESULT','{}',0,NOW(),NOW());

-- ---------- 7. 验证 ----------
-- SELECT code, default_name, ui_page_name FROM iot_equipment_class WHERE code='IA100G';
-- SELECT COUNT(*) FROM iot_sensor WHERE node_code='IA100G_GW_C1';           -- 19
-- SELECT COUNT(*) FROM iot_device_ctrl WHERE node_code='IA100G_GW_K1';     -- 12
-- SELECT COUNT(*) FROM iot_third_metric_mapping WHERE vendor_code='TPP1031';  -- 19
-- SELECT COUNT(*) FROM iot_third_control_mapping WHERE vendor_code='TPP1031'; -- 22
