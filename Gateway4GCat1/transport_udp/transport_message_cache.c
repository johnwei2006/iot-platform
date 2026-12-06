#include "transport_message_cache.h"
#include <rtthread.h>
#include "../board/board.h"
#include "../transport/transport_mem_pool_manager.h"
#include "../flash_external/fm25_sensor_cache.h"

#define SRAM_BASE_ADDR  0x20000000
#define SRAM_END_ADDR   STM32_SRAM_END

static bool     is_initialized = false;
struct cps_list_node *uplink_message_cache_head_node = RT_NULL;
rt_uint8_t current_resend_uplink_message_index = 0;
rt_mutex_t uplink_message_cache_mutex = RT_NULL;

/* ==================== 上报失败数据回存 FM25 缓存 ==================== */
/* 0x18 业务载荷布局：node_id(11) + collect_time(6, "%06X" ASCII，值为
 * (H<<16)|(M<<8)|S) + collect_response(1) + count(1)
 * + n x {channel(1) + channel_result(1) + value(4)} */
#define SENSOR_REPORT_PAYLOAD_MIN   (NODE_ID_LENGTH + 6 + 1 + 1)

static uint8_t sensor_cache_hex_nibble(uint8_t c)
{
    if (c >= '0' && c <= '9') return (uint8_t)(c - '0');
    if (c >= 'A' && c <= 'F') return (uint8_t)(c - 'A' + 10);
    if (c >= 'a' && c <= 'f') return (uint8_t)(c - 'a' + 10);
    return 0;
}

/* 上报失败（TTL 过期/断网清空）的 0x18 数据回存 FM25 环形缓存，等待联网后补传。
 * 回放消息（sensor_cache_replay=1）不回存：其数据仍在缓存头部等待 ACK 消费。 */
static void uplink_cache_msg_save_sensor_data(const transport_udp_message_t *msg)
{
    if (msg == RT_NULL || msg->transport_udp_data == RT_NULL
        || msg->service_data == RT_NULL
        || msg->transport_udp_data->service_type != SERVICE_TYPE_GATEWAY_SENSOR_DATA_REPORT
        || msg->sensor_cache_replay != 0) {
        return;
    }

    uint8_t *payload = msg->service_data->business_data_payload;
    uint8_t payload_len = msg->service_data->business_data_payload_length;
    if (payload == RT_NULL || payload_len < SENSOR_REPORT_PAYLOAD_MIN) {
        return;
    }

    const uint8_t *node_id = &payload[0];
    uint8_t node_id4[4];
    node_id4[0] = node_id[7];
    node_id4[1] = node_id[8];
    node_id4[2] = node_id[9];
    node_id4[3] = node_id[10];

    /* collect_time 为 6 字节 ASCII hex（HH MM SS 两两一组），转二进制 HH MM SS；
     * 记录 time6 字段共 6 字节，前 3 字节存 HH MM SS，后 3 字节补 0 */
    uint8_t time6[6] = {0};
    for (int i = 0; i < 3; i++) {
        time6[i] = (uint8_t)((sensor_cache_hex_nibble(payload[NODE_ID_LENGTH + i * 2]) << 4)
                             | sensor_cache_hex_nibble(payload[NODE_ID_LENGTH + i * 2 + 1]));
    }

    uint8_t item_count = payload[NODE_ID_LENGTH + 6 + 1];
    if (item_count > (payload_len - SENSOR_REPORT_PAYLOAD_MIN) / 6) {
        item_count = (payload_len - SENSOR_REPORT_PAYLOAD_MIN) / 6;
    }

    for (uint8_t i = 0; i < item_count; i++) {
        const uint8_t *item = &payload[SENSOR_REPORT_PAYLOAD_MIN + i * 6];
        rt_err_t ret = fm25_sensor_cache_put(node_id4, item[0], time6, &item[2]);
        if (ret != RT_EOK) {
            rt_kprintf("sensor_cache: save failed, ch %d, ret %d\n", item[0], ret);
        }
    }
    if (item_count > 0) {
        rt_kprintf("sensor_cache: saved %d item(s) from failed 0x18 (message_id %d)\n",
                   item_count, msg->transport_udp_data->message_id);
    }
}


rt_err_t put_uplink_message_cache(transport_udp_message_t *transport_udp_message){
     rt_kprintf("__________________________________________________________________\r\n");
    rt_kprintf("put_uplink_message_cache: message_id: %d \r\n", transport_udp_message->transport_udp_data->message_id);
    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    uint8_t list_size = cps_list_size(uplink_message_cache_head_node);
    rt_kprintf("before to put_uplink_message_cache: current list_size: %d \r\n", list_size);
    transport_udp_message->uplink_cache_tick = rt_tick_get();
    cps_list_add(&uplink_message_cache_head_node, transport_udp_message);

    /* cps_list_add 无返回值：节点分配失败时链表长度不变，以此透传失败（C15） */
    if (cps_list_size(uplink_message_cache_head_node) == list_size)
    {
        rt_kprintf("put_uplink_message_cache: cps_list_add failed\n");
        rt_mutex_release(uplink_message_cache_mutex);
        return -RT_ERROR;
    }

    list_size = cps_list_size(uplink_message_cache_head_node);
    rt_kprintf("after to put_uplink_message_cache: current list_size: %d \r\n", list_size);
    rt_mutex_release(uplink_message_cache_mutex);
    return RT_EOK;
}

rt_err_t query_uplink_message_cache_by_message_id(transport_udp_message_t **out, rt_uint32_t message_id){
    if (out == RT_NULL)
        return RT_EINVAL;

    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    uint8_t list_size = cps_list_size(uplink_message_cache_head_node);
    for(uint8_t i = 1; i <= list_size; i++){
        transport_udp_message_t *temp_transport_udp_message = (transport_udp_message_t *)cps_list_get_node(uplink_message_cache_head_node, i);
        if(temp_transport_udp_message != RT_NULL
                && temp_transport_udp_message->transport_udp_data != RT_NULL
                && temp_transport_udp_message->transport_udp_data->message_id == message_id){
            *out = temp_transport_udp_message;
            rt_mutex_release(uplink_message_cache_mutex);
            return RT_EOK;
        }
    }
    rt_mutex_release(uplink_message_cache_mutex);
    return RT_EINVAL;
}

rt_err_t remove_uplink_message_cache(rt_uint32_t message_id){
    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    uint8_t list_size = cps_list_size(uplink_message_cache_head_node);
    rt_kprintf("__________________________________________________________________\r\n");
    rt_kprintf("before to remove_uplink_message_cache: list_size: %d \r\n", list_size);
    for(uint8_t i = 1; i <= list_size; i++){
        transport_udp_message_t *temp_transport_udp_message = (transport_udp_message_t *)cps_list_get_node(uplink_message_cache_head_node, i);
        rt_kprintf("number %d cache message_id: %d\r\n", i, temp_transport_udp_message->transport_udp_data->message_id);
        if(temp_transport_udp_message->transport_udp_data->message_id == message_id){
            rt_kprintf("remove_uplink_message_cache: message_id: %d, found \r\n", message_id);
            cps_list_node_t* deleted_node = cps_list_delete(&uplink_message_cache_head_node, i);
            if(deleted_node != RT_NULL){
                temp_transport_udp_message = (transport_udp_message_t *)deleted_node->data;
                rt_free(deleted_node);
                deleted_node = RT_NULL;
                free_transport_udp_message(temp_transport_udp_message);
            }
            break;
        }
    }
    list_size = cps_list_size(uplink_message_cache_head_node);
      rt_kprintf("after to remove_uplink_message_cache: list_size: %d \r\n", list_size);
    rt_mutex_release(uplink_message_cache_mutex);
    return RT_EOK;
}

transport_udp_message_t* get_next_uplink_message_cache(void){
    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    if(current_resend_uplink_message_index >= cps_list_size(uplink_message_cache_head_node)){
        current_resend_uplink_message_index = 0;
    }
    current_resend_uplink_message_index++;
    transport_udp_message_t *temp_transport_udp_message = (transport_udp_message_t *)cps_list_get_node(uplink_message_cache_head_node, current_resend_uplink_message_index);
    rt_mutex_release(uplink_message_cache_mutex);
    return temp_transport_udp_message;
}

void uplink_message_cache_expire_process(void){
    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    // 倒序遍历，删除驻留超过 TTL 的条目并释放消息
    uint8_t list_size = cps_list_size(uplink_message_cache_head_node);
    for(uint8_t i = list_size; i >= 1; i--){
        transport_udp_message_t *temp = (transport_udp_message_t *)cps_list_get_node(uplink_message_cache_head_node, i);
        if(temp == RT_NULL || temp->transport_udp_data == RT_NULL){
            continue;
        }
        rt_tick_t age = rt_tick_get() - temp->uplink_cache_tick;
        if(age >= UPLINK_MESSAGE_CACHE_TTL_TICKS){
            rt_kprintf("uplink_message_cache_expire: message_id: %d expired, age: %d ticks\n",
                       temp->transport_udp_data->message_id, age);
            /* 上报失败：0x18 数据回存 FM25 缓存，联网后补传 */
            uplink_cache_msg_save_sensor_data(temp);
            cps_list_node_t* deleted_node = cps_list_delete(&uplink_message_cache_head_node, i);
            if(deleted_node != RT_NULL){
                transport_udp_message_t *expired = (transport_udp_message_t *)deleted_node->data;
                rt_free(deleted_node);
                free_transport_udp_message(expired);
            }
        }
    }
    rt_mutex_release(uplink_message_cache_mutex);
}

void clear_uplink_message_cache(void){
    rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    uint8_t list_size = cps_list_size(uplink_message_cache_head_node);
    for(uint8_t i = list_size; i >= 1; i--){
        cps_list_node_t* deleted_node = cps_list_delete(&uplink_message_cache_head_node, i);
        if(deleted_node != RT_NULL){
            transport_udp_message_t *expired = (transport_udp_message_t *)deleted_node->data;
            rt_free(deleted_node);
            /* 断网清空：0x18 数据回存 FM25 缓存（回放消息除外，其数据仍在缓存） */
            uplink_cache_msg_save_sensor_data(expired);
            free_transport_udp_message(expired);
        }
    }
    current_resend_uplink_message_index = 0;
    rt_mutex_release(uplink_message_cache_mutex);
    rt_kprintf("clear_uplink_message_cache: cleared %d messages\n", list_size);
}

rt_err_t free_transport_udp_message(transport_udp_message_t *transport_udp_message) {
    if (transport_udp_message == RT_NULL) 
        return RT_EINVAL;

    if (transport_udp_message->service_data != RT_NULL) {
        if(transport_udp_message->service_data->business_data_payload != RT_NULL){
            rt_free(transport_udp_message->service_data->business_data_payload);
            transport_udp_message->service_data->business_data_payload = RT_NULL;
        }
        if(transport_udp_message->service_data->business_data != RT_NULL){
            rt_free(transport_udp_message->service_data->business_data);
            transport_udp_message->service_data->business_data = RT_NULL;
        }
        if ((uint32_t)transport_udp_message->service_data >= SRAM_BASE_ADDR && 
            (uint32_t)transport_udp_message->service_data < SRAM_END_ADDR) {
            rt_free(transport_udp_message->service_data);
        } else {
            rt_kprintf("Error: service_data invalid ptr: 0x%08X\n", 
                       (uint32_t)transport_udp_message->service_data);
        }
        transport_udp_message->service_data = RT_NULL;
    }
    if (transport_udp_message->transport_udp_data != RT_NULL) {
        if ((uint32_t)transport_udp_message->transport_udp_data >= SRAM_BASE_ADDR && 
            (uint32_t)transport_udp_message->transport_udp_data < SRAM_END_ADDR) {
            rt_free(transport_udp_message->transport_udp_data);
        } else {
            rt_kprintf("Error: transport_udp_data invalid ptr: 0x%08X\n", 
                       (uint32_t)transport_udp_message->transport_udp_data);
        }
        transport_udp_message->transport_udp_data = RT_NULL;
    }
    if (transport_udp_message->transport_udp_header != RT_NULL) {
        if ((uint32_t)transport_udp_message->transport_udp_header >= SRAM_BASE_ADDR && 
            (uint32_t)transport_udp_message->transport_udp_header < SRAM_END_ADDR) {
            rt_free(transport_udp_message->transport_udp_header);
        } else {
            rt_kprintf("Error: transport_udp_header invalid ptr: 0x%08X\n", 
                       (uint32_t)transport_udp_message->transport_udp_header);
        }
        transport_udp_message->transport_udp_header = RT_NULL;
    }
    if ((uint32_t)transport_udp_message >= SRAM_BASE_ADDR && (uint32_t)transport_udp_message < SRAM_END_ADDR) {
        rt_free(transport_udp_message);
    } else {
        rt_kprintf("Error: free_transport_udp_message invalid pointer: 0x%08X\n", (uint32_t)transport_udp_message);
        return RT_EINVAL;
    }
    return RT_EOK;
}
rt_err_t free_raw_udp_message(raw_udp_message_t *raw_udp_message){
    if (raw_udp_message == RT_NULL) 
        return RT_EINVAL;
    if (raw_udp_message->payload != RT_NULL) {
        rt_free(raw_udp_message->payload);
        raw_udp_message->payload = RT_NULL;
    }
    rt_free(raw_udp_message);
    raw_udp_message = RT_NULL;
    return RT_EOK;
}
int transport_message_cache_init(void)
{
    if(is_initialized){
        return RT_EOK;
    }   
    uplink_message_cache_mutex = rt_mutex_create("uplink_message_cache_mutex", RT_IPC_FLAG_FIFO);
    if(uplink_message_cache_mutex == RT_NULL){
        rt_kprintf("create message cache mutex failed\n");
        return -1;
    }
    uplink_message_cache_head_node = (struct cps_list_node *)cps_list_init();

    is_initialized = true;
    return RT_EOK;
}

uint16_t get_uplink_message_cache_size(void)
{
    uint16_t size = 0;
    //rt_mutex_take(uplink_message_cache_mutex, RT_WAITING_FOREVER);
    size = cps_list_size(uplink_message_cache_head_node);
    //rt_mutex_release(uplink_message_cache_mutex);
    return size;
}

INIT_COMPONENT_EXPORT(transport_message_cache_init);