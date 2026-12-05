#ifndef SERVICE_GATEWAY_DEVICE_CONTROL_BATCH_H_
#define SERVICE_GATEWAY_DEVICE_CONTROL_BATCH_H_

#include "abstract_service.h"
#include "../utils/utils.h"
#include "../config/config_manager.h"
#include "../transport_udp/transport_udp_message.h"
#include "../transport_udp/transport_udp_service_message.h"

typedef struct
{
    service_t           base;
} service_gateway_device_control_batch_t;

/** 0x1B 批量控制：逐节点逐设备执行 Modbus，回复 0x1C（result: 1-成功 0-失败）。 */
rt_err_t service_execute_gateway_device_control_batch(void* transport_udp_message, void* business_data);
service_gateway_device_control_batch_t* service_gateway_device_control_batch_create(void);

#endif /*SERVICE_GATEWAY_DEVICE_CONTROL_BATCH_H_*/
