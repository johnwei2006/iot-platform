#include "service_gateway_sensor_data_notice.h"
#include "service_gateway_sensor_report.h"
#include "../transport_udp/business_data_cache.h"

/**
 * @brief 执行 0x17 传感器采集通知服务
 *
 * 平台通知网关对指定节点立即采集传感器数据。复用 0x18 传感器数据上报服务
 * service_execute_gateway_sensor_report（business_data 为 node_id 字符串）：
 * 其内部按 nodeId 查询传感器配置、逐路 Modbus 采集并新建 0x18 上行消息。
 */
rt_err_t service_execute_gateway_sensor_data_notice(void* transport_udp_message, void* business_data){
    if (transport_udp_message == RT_NULL)
        return RT_EINVAL;

    transport_udp_message_t *downlink_message_ptr = (transport_udp_message_t *)transport_udp_message;
    service_data_gateway_sensor_data_notice_t *notice = RT_NULL;

    // 取走通知载荷（所有权移交本服务，用后释放），避免与下行消息共享指针
    rt_err_t taken = take_business_data_cache(downlink_message_ptr->transport_udp_data->event_id, (void **)&notice);
    if (taken != RT_EOK || notice == RT_NULL) {
        notice = (service_data_gateway_sensor_data_notice_t *)downlink_message_ptr->service_data->business_data;
    }
    // 无论数据来自 cache 还是消息，都必须清空下行消息指针：decode 把同一指针
    // 同时挂在消息与 cache 上，handler 随后 release 会 free 消息侧指针
    downlink_message_ptr->service_data->business_data = RT_NULL;
    if (notice == RT_NULL) {
        rt_kprintf("0x17: sensor notice business data not found, event_id: %d\n",
                   downlink_message_ptr->transport_udp_data->event_id);
        return RT_EINVAL;
    }

    rt_kprintf("Sensor data upload notice received for node %s\n", notice->node_id);
    rt_err_t result = service_execute_gateway_sensor_report(RT_NULL, notice->node_id);
    rt_free(notice);
    if (result != RT_EOK) {
        rt_kprintf("0x17: sensor report failed, ret: %d\n", result);
    }
    return result;
}

service_gateway_sensor_data_notice_t* service_gateway_sensor_data_notice_create(void)
{
    service_gateway_sensor_data_notice_t *service =
        (service_gateway_sensor_data_notice_t *)rt_malloc(sizeof(service_gateway_sensor_data_notice_t));
    if (service == RT_NULL) {
        rt_kprintf("Error: Failed to allocate memory for sensor data notice service\n");
        return RT_NULL;
    }
    rt_memset(service, 0, sizeof(service_gateway_sensor_data_notice_t));
    service->base.service_type = SERVICE_TYPE_GATEWAY_SENSOR_DATA_UPLOAD_NOTICE;
    service->base.service_execute = service_execute_gateway_sensor_data_notice;
    return service;
}
