#ifndef TRANSPORT_UDP_SERVICE_ENCODER_H_
#define TRANSPORT_UDP_SERVICE_ENCODER_H_

#include <stdbool.h>
#include "../transport_udp/transport_udp_message.h"

int transport_udp_service_decode(transport_udp_message_t *udp_message, void  **business_data);
int transport_udp_service_encode(transport_udp_message_t *udp_message);

/* 深度释放含内嵌堆数组的业务结构（供 put_business_data_cache_ex 登记 free_fn） */
void free_service_data_device_control(void *data);
void free_service_data_device_control_batch(void *data);
void free_service_data_config_node(void *data);
void free_service_data_sensor_data_report(void *data);
void free_gateway_info(void *data);

#endif /*TRANSPORT_UDP_SERVICE_ENCODER_H_*/
