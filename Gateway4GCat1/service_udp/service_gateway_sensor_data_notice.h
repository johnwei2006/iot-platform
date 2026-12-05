#ifndef SERVICE_GATEWAY_SENSOR_DATA_NOTICE_H_
#define SERVICE_GATEWAY_SENSOR_DATA_NOTICE_H_

#include "abstract_service.h"
#include "../utils/utils.h"
#include "../config/config_manager.h"
#include "../transport_udp/transport_udp_message.h"
#include "../transport_udp/transport_udp_service_message.h"

typedef struct
{
    service_t           base;
} service_gateway_sensor_data_notice_t;

/** 0x17 传感器采集通知：按 nodeId 触发采集并上报 0x18。 */
rt_err_t service_execute_gateway_sensor_data_notice(void* transport_udp_message, void* business_data);
service_gateway_sensor_data_notice_t* service_gateway_sensor_data_notice_create(void);

#endif /*SERVICE_GATEWAY_SENSOR_DATA_NOTICE_H_*/
