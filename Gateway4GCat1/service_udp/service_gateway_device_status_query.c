#include "service_gateway_device_status_query.h"
#include "../transport/transport_message_queue.h"
#include "../transport_udp/business_data_cache.h"
#include "../transport_udp/transport_message_cache.h"
#include "../transport_udp/device_state_store.h"
#include "../transport_udp_encoder/transport_udp_service_encoder.h"

/**
 * @brief 执行 0x1D 设备状态查询服务
 *
 * 按下行的 nodeId 逐设备查询 RAM 状态表（device_state_store），
 * 构造 0x1A 设备状态上报（node_id + controlResponse + deviceSize +
 * n x {channel, channelResult, status, value}）并以同一 event_id 回复平台。
 */
rt_err_t service_execute_gateway_device_status_query(void* transport_udp_message, void* business_data){
    if (transport_udp_message == RT_NULL)
        return RT_EINVAL;

    transport_udp_message_t *downlink_message_ptr = (transport_udp_message_t *)transport_udp_message;

    // 1. 取走查询载荷（所有权移交本服务，用后释放）
    service_data_gateway_device_status_query_t *status_query = RT_NULL;
    rt_err_t taken = take_business_data_cache(downlink_message_ptr->transport_udp_data->event_id, (void **)&status_query);
    if (taken != RT_EOK || status_query == RT_NULL) {
        status_query = (service_data_gateway_device_status_query_t *)downlink_message_ptr->service_data->business_data;
    }
    // 无论数据来自 cache 还是消息，都必须清空下行消息指针：decode 把同一指针
    // 同时挂在消息与 cache 上，handler 随后 release 会 free 消息侧指针
    downlink_message_ptr->service_data->business_data = RT_NULL;
    if (status_query == RT_NULL) {
        rt_kprintf("0x1D: status query business data not found, event_id: %d\n",
                   downlink_message_ptr->transport_udp_data->event_id);
        return RT_EINVAL;
    }

    // 2. 构造与 0x1A 编码器相同的业务结构：node_id + items_length + items
    service_data_gateway_device_control_t *report =
        (service_data_gateway_device_control_t *)rt_malloc(sizeof(service_data_gateway_device_control_t));
    if (report == RT_NULL) {
        rt_kprintf("0x1D: malloc report failed\n");
        rt_free(status_query);
        return -RT_ENOMEM;
    }
    rt_memset(report, 0, sizeof(service_data_gateway_device_control_t));
    rt_memcpy(report->node_id, status_query->node_id, NODE_ID_LENGTH);

    config_node_serial_t config_node = {0};
    flash_status result = read_config_node_serial(&config_node, (const char *)status_query->node_id);
    if (result != FLASH_OK) {
        rt_kprintf("0x1D: node %.11s not found\n", status_query->node_id);
        rt_free(status_query);
        rt_free(report);
        return RT_EINVAL;
    }

    report->gateway_device_control_items_length = config_node.devices_count;
    report->gateway_device_control_items =
        (service_data_gateway_device_control_item_t *)rt_malloc(
            sizeof(service_data_gateway_device_control_item_t) * config_node.devices_count);
    if (report->gateway_device_control_items == RT_NULL) {
        rt_kprintf("0x1D: malloc report items failed\n");
        rt_free(status_query);
        rt_free(report);
        return -RT_ENOMEM;
    }

    for (uint8_t i = 0; i < config_node.devices_count; i++) {
        service_data_gateway_device_control_item_t *item = &report->gateway_device_control_items[i];
        config_device_t config_device = {0};
        item->channel = 0;
        item->action = 1;   /* channelResult: 1-上报有效 */
        result = read_config_device(&config_device, (const char *)status_query->node_id,
                                    config_node.device_block_numbers[i]);
        if (result != FLASH_OK) {
            rt_kprintf("0x1D: device %d not found for node %s\n", i, status_query->node_id);
            item->action = 0;
            continue;
        }
        item->channel = config_device.channel;
        /* status/value 由 0x1A 编码器从 device_state_store 按 channel 查询填充；
           未控制过的通道由状态表默认返回关(2)/0。 */
    }
    rt_free(status_query);

    rt_kprintf("Device status query service executed for node %.11s, devices: %d\n",
               report->node_id, report->gateway_device_control_items_length);

    // 3. 上报数据入缓存（0x1A 编码器从缓存读取，编码尾部统一释放）
    put_business_data_cache_ex(downlink_message_ptr->transport_udp_data->event_id, report, free_service_data_device_control);

    // 4. 新建上行消息（同一 event_id）
    transport_udp_message_t* uplink_message = (transport_udp_message_t*)rt_malloc(sizeof(transport_udp_message_t));
    if(uplink_message == RT_NULL){
        rt_kprintf("0x1D: memory allocate uplink_message failed.\n");
        return -RT_ENOMEM;
    }
    rt_memset(uplink_message, 0, sizeof(transport_udp_message_t));
    uplink_message->transport_udp_header = (transport_udp_header_t*)rt_malloc(sizeof(transport_udp_header_t));
    uplink_message->transport_udp_data   = (transport_udp_data_t*)rt_malloc(sizeof(transport_udp_data_t));
    uplink_message->service_data         = (service_data_t*)rt_malloc(sizeof(service_data_t));
    if(uplink_message->transport_udp_header == RT_NULL ||
       uplink_message->transport_udp_data == RT_NULL ||
       uplink_message->service_data == RT_NULL){
        rt_kprintf("0x1D: memory allocate uplink sub-structures failed.\n");
        free_transport_udp_message(uplink_message);
        return -RT_ENOMEM;
    }
    rt_memset(uplink_message->transport_udp_header, 0, sizeof(transport_udp_header_t));
    rt_memset(uplink_message->transport_udp_data,   0, sizeof(transport_udp_data_t));
    rt_memset(uplink_message->service_data,         0, sizeof(service_data_t));
    uplink_message->transport_udp_data->event_id         = downlink_message_ptr->transport_udp_data->event_id;
    uplink_message->transport_udp_data->service_type     = SERVICE_TYPE_GATEWAY_DEVICE_CONTROL_RESPONSE;
    uplink_message->transport_udp_data->service_version  = SERVICE_VERSION_1;
    uplink_message->service_data->business_data          = RT_NULL;
    uplink_message->service_data->business_data_payload  = RT_NULL;
    rt_err_t send_result = put_gateway_uplink_message(&uplink_message);
    if(send_result != RT_EOK){
        rt_kprintf("Warning: put_gateway_uplink_message failed, free memory\n");
        if(report != RT_NULL && report->gateway_device_control_items != RT_NULL){
            rt_free(report->gateway_device_control_items);
            report->gateway_device_control_items = RT_NULL;
        }
        remove_business_data_cache(uplink_message->transport_udp_data->event_id);
        free_transport_udp_message(uplink_message);
        return send_result;
    }
    return RT_EOK;
}

service_gateway_device_status_query_t* service_gateway_device_status_query_create(void)
{
    service_gateway_device_status_query_t *service =
        (service_gateway_device_status_query_t *)rt_malloc(sizeof(service_gateway_device_status_query_t));
    if (service == RT_NULL) {
        rt_kprintf("Error: Failed to allocate memory for device status query service\n");
        return RT_NULL;
    }
    rt_memset(service, 0, sizeof(service_gateway_device_status_query_t));
    service->base.service_type = SERVICE_TYPE_GATEWAY_DEVICE_STATUS_QUERY;
    service->base.service_execute = service_execute_gateway_device_status_query;
    return service;
}
