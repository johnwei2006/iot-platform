#include "service_gateway_device_control_batch.h"
#include "service_gateway_device_control.h"
#include "../transport/transport_message_queue.h"
#include "../transport_udp/business_data_cache.h"
#include "../transport_udp/transport_message_cache.h"
#include "../transport_udp_encoder/transport_udp_service_encoder.h"

/**
 * @brief 执行 0x1B 批量设备控制服务
 *
 * 逐节点逐设备复用 device_control_exec_device_item（与 0x19 相同的
 * 配置查找 + Modbus 执行 + 状态表更新路径），执行结果写回 items[].action
 * （1-成功 0-失败），随后以同一 event_id 回复 0x1C。
 */
rt_err_t service_execute_gateway_device_control_batch(void* transport_udp_message, void* business_data){
    if (transport_udp_message == RT_NULL)
        return RT_EINVAL;

    transport_udp_message_t *downlink_message_ptr = (transport_udp_message_t *)transport_udp_message;

    // 1. 取走业务数据（所有权移交本服务），避免与下行消息共享指针被 handler 释放
    service_data_gateway_device_control_batch_t *batch = RT_NULL;
    rt_err_t taken = take_business_data_cache(downlink_message_ptr->transport_udp_data->event_id, (void **)&batch);
    if (taken != RT_EOK || batch == RT_NULL) {
        batch = (service_data_gateway_device_control_batch_t *)downlink_message_ptr->service_data->business_data;
    }
    // 无论数据来自 cache 还是消息，都必须清空下行消息指针：decode 把同一指针
    // 同时挂在消息与 cache 上，handler 随后 release 会 free 消息侧指针
    downlink_message_ptr->service_data->business_data = RT_NULL;
    if (batch == RT_NULL) {
        rt_kprintf("0x1B: batch control business data not found, event_id: %d\n",
                   downlink_message_ptr->transport_udp_data->event_id);
        return RT_EINVAL;
    }

    // 2. 逐节点逐设备执行，结果写回 items[].action
    rt_err_t return_value = RT_EOK;
    for (uint8_t i = 0; i < batch->node_size; i++) {
        service_data_gateway_device_control_batch_node_t *node = &batch->nodes[i];
        for (uint8_t j = 0; j < node->items_length; j++) {
            service_data_gateway_device_control_item_t *item = &node->items[j];
            uint32_t item_value = 0;
            rt_memcpy(&item_value, item->value, 4);
            rt_kprintf("Batch Control - Node: %.11s, Channel: %d, Action: %d, Value: %u\n",
                       node->node_id, item->channel, item->action, item_value);
            rt_err_t ret = device_control_exec_device_item(node->node_id, j,
                                                           item->action, item->value);
            item->action = (ret == RT_EOK) ? 1 : 0;
            if (ret != RT_EOK) {
                return_value = ret;
            }
        }
    }

    // 3. 业务数据归还缓存（0x1C 编码器从缓存读取，编码尾部统一释放）
    put_business_data_cache_ex(downlink_message_ptr->transport_udp_data->event_id, batch, free_service_data_device_control_batch);

    // 4. 新建上行消息（同一 event_id）
    transport_udp_message_t* uplink_message = (transport_udp_message_t*)rt_malloc(sizeof(transport_udp_message_t));
    if(uplink_message == RT_NULL){
        rt_kprintf("0x1B: memory allocate uplink_message failed.\n");
        return -RT_ENOMEM;
    }
    rt_memset(uplink_message, 0, sizeof(transport_udp_message_t));
    uplink_message->transport_udp_header = (transport_udp_header_t*)rt_malloc(sizeof(transport_udp_header_t));
    uplink_message->transport_udp_data   = (transport_udp_data_t*)rt_malloc(sizeof(transport_udp_data_t));
    uplink_message->service_data         = (service_data_t*)rt_malloc(sizeof(service_data_t));
    if(uplink_message->transport_udp_header == RT_NULL ||
       uplink_message->transport_udp_data == RT_NULL ||
       uplink_message->service_data == RT_NULL){
        rt_kprintf("0x1B: memory allocate uplink sub-structures failed.\n");
        free_transport_udp_message(uplink_message);
        return -RT_ENOMEM;
    }
    rt_memset(uplink_message->transport_udp_header, 0, sizeof(transport_udp_header_t));
    rt_memset(uplink_message->transport_udp_data,   0, sizeof(transport_udp_data_t));
    rt_memset(uplink_message->service_data,         0, sizeof(service_data_t));
    uplink_message->transport_udp_data->event_id         = downlink_message_ptr->transport_udp_data->event_id;
    uplink_message->transport_udp_data->service_type     = SERVICE_TYPE_GATEWAY_DEVICE_CONTROL_BATCH_RESPONSE;
    uplink_message->transport_udp_data->service_version  = SERVICE_VERSION_1;
    uplink_message->service_data->business_data          = RT_NULL;
    uplink_message->service_data->business_data_payload  = RT_NULL;
    rt_err_t send_result = put_gateway_uplink_message(&uplink_message);
    if(send_result != RT_EOK){
        rt_kprintf("Warning: put_gateway_uplink_message failed, free memory\n");
        if(batch != RT_NULL){
            for(uint8_t i = 0; i < batch->node_size; i++){
                if(batch->nodes[i].items != RT_NULL){
                    rt_free(batch->nodes[i].items);
                    batch->nodes[i].items = RT_NULL;
                }
            }
            if(batch->nodes != RT_NULL){
                rt_free(batch->nodes);
                batch->nodes = RT_NULL;
            }
        }
        remove_business_data_cache(uplink_message->transport_udp_data->event_id);
        free_transport_udp_message(uplink_message);
        return send_result;
    }
    return return_value;
}

service_gateway_device_control_batch_t* service_gateway_device_control_batch_create(void)
{
    service_gateway_device_control_batch_t *service =
        (service_gateway_device_control_batch_t *)rt_malloc(sizeof(service_gateway_device_control_batch_t));
    if (service == RT_NULL) {
        rt_kprintf("Error: Failed to allocate memory for device control batch service\n");
        return RT_NULL;
    }
    rt_memset(service, 0, sizeof(service_gateway_device_control_batch_t));
    service->base.service_type = SERVICE_TYPE_GATEWAY_DEVICE_CONTROL_BATCH;
    service->base.service_execute = service_execute_gateway_device_control_batch;
    return service;
}
