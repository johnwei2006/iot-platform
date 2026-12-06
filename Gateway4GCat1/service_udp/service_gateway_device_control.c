#include "service_gateway_device_control.h"
#include "../config/config_manager.h"
#include "../transport_udp/device_state_store.h"
#include "../transport_udp/business_data_cache.h"
#include "../transport_udp/transport_message_cache.h"
#include "../transport/transport_message_queue.h"
#include "../transport_udp_encoder/transport_udp_service_encoder.h"
#include <crc16.h>

/**
 * @brief 校验 SET 命令模板（set_hex）合法性
 *
 * 仅允许 hex 字符与至多一个 '%' 占位符；占位符格式为 '%' + 可选宽度数字(1~3位) +
 * 转换字符（u/X/x/d）。校验通过才允许作为 snprintf 格式串使用，
 * 防止模板被污染后 %n/%s 等危险转换或多个占位符导致参数错乱。
 *
 * @return RT_TRUE 合法；RT_FALSE 非法（不得执行 snprintf）
 */
static rt_bool_t set_hex_template_valid(const char *tmpl)
{
    if (tmpl == RT_NULL)
        return RT_FALSE;

    uint8_t placeholder_count = 0;
    for (const char *p = tmpl; *p != '\0'; p++)
    {
        if (*p != '%')
        {
            /* 其余字符必须为 hex 字符（命令为 hex 字符串） */
            char c = *p;
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f')))
                return RT_FALSE;
            continue;
        }

        p++;
        if (*p == '%')
        {
            /* '%%' 转义百分号，视为非法（hex 命令模板中无意义），从严拒绝 */
            return RT_FALSE;
        }
        /* 可选宽度数字，最多 3 位 */
        uint8_t width_digits = 0;
        while (*p >= '0' && *p <= '9')
        {
            width_digits++;
            p++;
        }
        if (width_digits > 3)
            return RT_FALSE;
        /* 转换字符仅允许 u/X/x/d */
        if (!(*p == 'u' || *p == 'X' || *p == 'x' || *p == 'd'))
            return RT_FALSE;
        placeholder_count++;
    }

    return placeholder_count == 1;
}

/**
 * @brief 单节点单设备执行：读取节点/设备配置并按 action 执行 Modbus 命令。
 *
 * 供 0x19 单设备控制与 0x1B 批量控制复用。
 * 执行成功时更新设备状态 RAM 表（device_state_store），供 0x1D 状态查询回复：
 * ON 成功→开(1)；OFF 成功→关(2)；SET 成功→开(1) 并回显 value；STOP 不改变状态。
 *
 * @param node_id      节点 ID（11 字节）
 * @param device_index 设备在节点配置中的序号（与 0x19/0x1B 下行设备顺序一致）
 * @param action       动作：1-开 2-关 3-停止 4-设置
 * @param value        4 字节线上原始值（大端），回显用
 * @return RT_EOK 执行成功；其余为失败
 */
rt_err_t device_control_exec_device_item(const uint8_t *node_id, uint8_t device_index,
                                         uint8_t action, const uint8_t value[4])
{
    if (node_id == RT_NULL || device_index >= MAX_CHANNELS)
        return RT_EINVAL;

    config_node_serial_t config_node = {0};
    flash_status result = read_config_node_serial(&config_node, (const char *)node_id);
    if (result != FLASH_OK)
    {
        rt_kprintf("Node ID %.11s not found!\n", node_id);
        return RT_EINVAL;
    }
    if (device_index >= config_node.devices_count)
    {
        rt_kprintf("Device index %d out of range for Node ID %.11s!\n", device_index, node_id);
        return RT_EINVAL;
    }

    config_device_t config_device = {0};
    result = read_config_device(&config_device, (const char *)node_id,
                                config_node.device_block_numbers[device_index]);
    if (result != FLASH_OK)
    {
        rt_kprintf("Device on Block Number %d not found for Node ID %.11s!\n",
                   config_node.device_block_numbers[device_index], node_id);
        return RT_EINVAL;
    }

    rt_err_t return_value = RT_EOK;
    modbus_request_message_t modbus_request_message;
    modbus_response_message_t modbus_response_message = {0};
    uint32_t numeric_value = 0;
    rt_memcpy(&numeric_value, value, 4);

    switch (action)
    {
        case DEVICE_CONTROL_ACTION_ON:
            rt_kprintf("Executing ON command for Channel %d on Node ID %.11s\n",
                       config_device.channel, node_id);
            return_value = modbus_request(config_device.on_hex, sizeof(config_device.on_hex),
                                          &modbus_request_message, &modbus_response_message);
            if (return_value != RT_EOK)
            {
                rt_kprintf("Failed to send ON command for Channel %d on Node ID %.11s!\n",
                           config_device.channel, node_id);
            }
            break;
        case DEVICE_CONTROL_ACTION_OFF:
            rt_kprintf("Executing OFF command for Channel %d on Node ID %.11s\n",
                       config_device.channel, node_id);
            return_value = modbus_request(config_device.off_hex, sizeof(config_device.off_hex),
                                          &modbus_request_message, &modbus_response_message);
            if (return_value != RT_EOK)
            {
                rt_kprintf("Failed to send OFF command for Channel %d on Node ID %.11s!\n",
                           config_device.channel, node_id);
            }
            break;
        case DEVICE_CONTROL_ACTION_STOP:
            rt_kprintf("Executing STOP command for Channel %d on Node ID %.11s\n",
                       config_device.channel, node_id);
            return_value = modbus_request(config_device.set_hex, sizeof(config_device.set_hex),
                                          &modbus_request_message, &modbus_response_message);
            if (return_value != RT_EOK)
            {
                rt_kprintf("Failed to send STOP command for Channel %d on Node ID %.11s!\n",
                           config_device.channel, node_id);
            }
            break;
        case DEVICE_CONTROL_ACTION_SET:
            rt_kprintf("Executing SET command for Channel %d on Node ID %.11s with Value %u\n",
                       config_device.channel, node_id, numeric_value);
            /* set_hex 同时承担 STOP 与 SET 语义：含合法单占位符模板才按 SET 执行 */
            if (!set_hex_template_valid((const char *)config_device.set_hex))
            {
                rt_kprintf("Invalid set_hex template for Channel %d on Node ID %.11s, skip SET!\n",
                           config_device.channel, node_id);
                return_value = -RT_EINVAL;
                break;
            }
            //1. replace the placeholder in set_hex_command with the actual value
            char set_hex_command[COMMAND_HEX_MAX_LENGTH];
            snprintf(set_hex_command, sizeof(set_hex_command), (const char *)config_device.set_hex, numeric_value);
            //2/3. CRC 追加与加锁重试发送均由 modbus_request_setting 完成
            return_value = modbus_request_setting(set_hex_command, rt_strlen(set_hex_command),
                                                  &modbus_request_message, &modbus_response_message);
            if (return_value != RT_EOK)
            {
                rt_kprintf("Failed to send SET command for Channel %d on Node ID %.11s!\n",
                           config_device.channel, node_id);
            }
            break;
        default:
            rt_kprintf("Unknown action %d for Channel %d on Node ID %.11s!\n",
                       action, config_device.channel, node_id);
            return_value = RT_EINVAL;
            break;
    }

    // 执行成功时更新设备状态表，供 0x1D 状态查询回复
    if (return_value == RT_EOK && action != DEVICE_CONTROL_ACTION_STOP)
    {
        uint8_t status = (action == DEVICE_CONTROL_ACTION_OFF) ? DEVICE_STATE_STATUS_OFF
                                                               : DEVICE_STATE_STATUS_ON;
        device_state_store_update(node_id, config_device.channel, status, value);
    }
    return return_value;
}

rt_err_t service_execute_gateway_device_control(void* transport_udp_message, void* business_data){
    if(transport_udp_message == RT_NULL)
        return RT_EINVAL;

    transport_udp_message_t *downlink_message_ptr = (transport_udp_message_t*)transport_udp_message;

    // 1. 取走业务数据（所有权移交本服务），避免与下行消息共享指针被 handler 释放
    service_data_gateway_device_control_t *device_control = RT_NULL;
    rt_err_t taken = take_business_data_cache(downlink_message_ptr->transport_udp_data->event_id, (void**)&device_control);
    if(taken != RT_EOK || device_control == RT_NULL){
        device_control = (service_data_gateway_device_control_t*)downlink_message_ptr->service_data->business_data;
    }
    // 无论数据来自 cache 还是消息，都必须清空下行消息指针：decode 把同一指针
    // 同时挂在消息与 cache 上，handler 随后 release 会 free 消息侧指针
    downlink_message_ptr->service_data->business_data = RT_NULL;
    if(device_control == RT_NULL)
        return RT_EINVAL;

    // 2. 逐设备执行（items[].action 被改写为执行结果：1-成功 0-失败）
    rt_err_t return_value = RT_EOK;
    for(uint8_t i = 0; i < device_control->gateway_device_control_items_length; i++){
        service_data_gateway_device_control_item_t* item = &device_control->gateway_device_control_items[i];
        uint32_t item_value = 0;
        rt_memcpy(&item_value, item->value, 4);
        rt_kprintf("Device Control - Channel: %d, Action: %d, Value: %u\n", item->channel, item->action, item_value);
        rt_err_t ret = device_control_exec_device_item(device_control->node_id, i, item->action, item->value);
        item->action = (ret == RT_EOK) ? 1 : 0;
        if (ret != RT_EOK) {
            return_value = ret;
        }
    }

    // 3. 业务数据归还缓存（0x1A 编码器从缓存读取，编码尾部统一释放）
    put_business_data_cache_ex(downlink_message_ptr->transport_udp_data->event_id, device_control, free_service_data_device_control);

    // 4. 新建上行消息（同一 event_id，业务载荷由编码器从缓存填充）
    transport_udp_message_t* uplink_message = (transport_udp_message_t*)rt_malloc(sizeof(transport_udp_message_t));
    if(uplink_message == RT_NULL){
        rt_kprintf("memory allocate uplink_message failed.\n");
        return -RT_ENOMEM;
    }
    rt_memset(uplink_message, 0, sizeof(transport_udp_message_t));
    uplink_message->transport_udp_header = (transport_udp_header_t*)rt_malloc(sizeof(transport_udp_header_t));
    uplink_message->transport_udp_data   = (transport_udp_data_t*)rt_malloc(sizeof(transport_udp_data_t));
    uplink_message->service_data         = (service_data_t*)rt_malloc(sizeof(service_data_t));
    if(uplink_message->transport_udp_header == RT_NULL ||
       uplink_message->transport_udp_data == RT_NULL ||
       uplink_message->service_data == RT_NULL){
        rt_kprintf("memory allocate uplink sub-structures failed.\n");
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
        if(device_control != RT_NULL && device_control->gateway_device_control_items != RT_NULL){
            rt_free(device_control->gateway_device_control_items);
            device_control->gateway_device_control_items = RT_NULL;
        }
        remove_business_data_cache(uplink_message->transport_udp_data->event_id);
        free_transport_udp_message(uplink_message);
        return send_result;
    }
    return return_value;
}

service_gateway_device_control_t* service_gateway_device_control_create(){
    service_gateway_device_control_t* service_gateway_device_control = (service_gateway_device_control_t*)rt_malloc(sizeof(service_gateway_device_control_t));
    service_gateway_device_control->base.service_type 		= SERVICE_TYPE_GATEWAY_DEVICE_CONTROL;
    service_gateway_device_control->base.service_execute 	= service_execute_gateway_device_control;
    return service_gateway_device_control;
}

bool device_control_is_success(rt_err_t return_value, modbus_request_message_t* modbus_request_message, modbus_response_message_t* modbus_response_message){
    return return_value == RT_EOK;
}
