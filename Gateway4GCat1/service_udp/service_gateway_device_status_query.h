#ifndef SERVICE_GATEWAY_DEVICE_STATUS_QUERY_H_
#define SERVICE_GATEWAY_DEVICE_STATUS_QUERY_H_

#include "abstract_service.h"
#include "../utils/utils.h"
#include "../config/config_manager.h"
#include "../transport_udp/transport_udp_message.h"
#include "../transport_udp/transport_udp_service_message.h"

typedef struct
{
    service_t           base;
} service_gateway_device_status_query_t;

/** 0x1D 设备状态查询：按 nodeId 逐设备查 RAM 状态表，回复 0x1A（含 status/value）。 */
rt_err_t service_execute_gateway_device_status_query(void* transport_udp_message, void* business_data);
service_gateway_device_status_query_t* service_gateway_device_status_query_create(void);

#endif /*SERVICE_GATEWAY_DEVICE_STATUS_QUERY_H_*/
