/*
 * Copyright (c) 2020-2021, Kebai Development Team
 * Describe: FM25 传感器缓存补传服务（失败数据缓存 → 联网认证后自动补传 → ACK 消费）
 * License-Identifier: KB_Base_RTT
 */
#include "service_sensor_cache_report.h"
#include <rtthread.h>
#include <string.h>
#include "../flash_external/fm25_sensor_cache.h"
#include "../config/config_manager.h"
#include "../transport/transport_message_queue.h"
#include "../transport_udp/transport_udp_message.h"
#include "../transport_udp/transport_udp_service_message.h"
#include "../transport_udp/business_data_cache.h"
#include "../transport_udp/transport_message_cache.h"
#include "../transport_udp_encoder/transport_udp_service_encoder.h"
#include "../utils/utils.h"
#include "../service_udp/service_gateway_auth.h"

#define SENSOR_CACHE_THREAD_STACK           1536
#define SENSOR_CACHE_THREAD_PRIORITY        10
#define SENSOR_CACHE_THREAD_TIMESLICE       30

#define SENSOR_CACHE_NOTIFY_TIMEOUT_TICKS   (60u * RT_TICK_PER_SECOND)   /* 信号量等待超时 = 周期兜底 */
#define SENSOR_CACHE_REPLAY_MAX_PER_ROUND   20                           /* 单轮补传条数上限 */
#define SENSOR_CACHE_ACK_POLL_MS            200                          /* ACK 轮询间隔 */
#define SENSOR_CACHE_ACK_POLL_COUNT         15                           /* 200ms x 15 = 3s ACK 等待 */
#define SENSOR_CACHE_INTERVAL_MS            200                          /* 条间节流 */

static rt_sem_t     g_replay_sem = RT_NULL;

/* ==================== 内部工具 ==================== */

/* node_id4（尾 4 字节）反查完整 node_id：枚举配置节点匹配 node_id[7..10]，
 * 且要求该节点配置了此通道的传感器（排除碰撞/节点已删除）。
 * config_node_list_t 约 830B，堆分配避免栈溢出。 */
static rt_bool_t replay_lookup_node_id(const uint8_t node_id4[4], uint8_t channel,
                                       uint8_t out_node_id[NODE_ID_LENGTH])
{
    rt_bool_t found = RT_FALSE;
    config_node_list_t *node_list = (config_node_list_t *)rt_calloc(1, sizeof(config_node_list_t));
    if (node_list == RT_NULL) {
        rt_kprintf("sensor_cache_replay: alloc node_list failed\n");
        return RT_FALSE;
    }

    if (query_config_node_list(node_list) == FLASH_OK) {
        for (uint8_t i = 0; i < node_list->nodes_count && i < MAX_NODES; i++) {
            const uint8_t *nid = node_list->config_nodes[i].node_id;
            if (rt_memcmp(&nid[7], node_id4, 4) != 0) {
                continue;
            }
            config_sensor_t sensor;
            if (query_config_sensor_by_channel(&sensor, (const char *)nid, channel) == FLASH_OK) {
                rt_memcpy(out_node_id, nid, NODE_ID_LENGTH);
                found = RT_TRUE;
                break;
            }
        }
    }

    rt_free(node_list);
    return found;
}

/* 构造并发送单条目 0x18 补传消息（带 sensor_cache_replay 标记）。
 * 构造/失败清理模式与 service_gateway_sensor_report 一致。 */
static rt_err_t replay_send_one(const uint8_t node_id[NODE_ID_LENGTH], const fm25_sensor_record_t *rec)
{
    transport_udp_message_t *msg = (transport_udp_message_t *)rt_malloc(sizeof(transport_udp_message_t));
    if (msg == RT_NULL) {
        return -RT_ERROR;
    }
    rt_memset(msg, 0, sizeof(transport_udp_message_t));
    msg->transport_udp_header = (transport_udp_header_t *)rt_malloc(sizeof(transport_udp_header_t));
    msg->transport_udp_data   = (transport_udp_data_t *)rt_malloc(sizeof(transport_udp_data_t));
    msg->service_data         = (service_data_t *)rt_malloc(sizeof(service_data_t));
    if (msg->transport_udp_header == RT_NULL || msg->transport_udp_data == RT_NULL
        || msg->service_data == RT_NULL) {
        free_transport_udp_message(msg);
        return -RT_ERROR;
    }
    rt_memset(msg->transport_udp_header, 0, sizeof(transport_udp_header_t));
    rt_memset(msg->transport_udp_data, 0, sizeof(transport_udp_data_t));
    rt_memset(msg->service_data, 0, sizeof(service_data_t));

    msg->transport_udp_data->event_id       = generate_rand_short();
    msg->transport_udp_data->service_type   = SERVICE_TYPE_GATEWAY_SENSOR_DATA_REPORT;
    msg->transport_udp_data->service_version = SERVICE_VERSION_1;

    service_data_sensor_data_report_t *report =
        (service_data_sensor_data_report_t *)rt_calloc(1, sizeof(service_data_sensor_data_report_t));
    service_data_sensor_data_report_item_t *item =
        (service_data_sensor_data_report_item_t *)rt_calloc(1, sizeof(service_data_sensor_data_report_item_t));
    if (report == RT_NULL || item == RT_NULL) {
        if (report != RT_NULL) rt_free(report);
        if (item != RT_NULL) rt_free(item);
        free_transport_udp_message(msg);
        return -RT_ERROR;
    }

    rt_memcpy(report->node_id, node_id, NODE_ID_LENGTH);
    /* collect_time：缓存二进制 HH MM SS → 6 字节 ASCII "%06X"（与 get_current_time_hex 编码一致） */
    uint32_t hex_code = ((uint32_t)rec->time6[0] << 16) | ((uint32_t)rec->time6[1] << 8) | (uint32_t)rec->time6[2];
    char time_hex[7];
    rt_snprintf(time_hex, sizeof(time_hex), "%06X", hex_code);
    rt_memcpy(report->collect_time, time_hex, sizeof(report->collect_time));
    report->collect_response = 0;
    report->sensor_data_report_items_length = 1;
    report->sensor_data_report_items = item;

    item->channel        = rec->channel;
    item->sensor_type    = 0;   /* 0x18 线上不携带 sensor_type */
    item->channel_result = 0;   /* 补传数据按新值语义 */
    rt_memcpy(item->value, rec->value_be, 4);

    rt_err_t cache_ret = put_business_data_cache_ex(msg->transport_udp_data->event_id, report,
                                                    free_service_data_sensor_data_report);
    if (cache_ret != RT_EOK) {
        rt_free(item);
        report->sensor_data_report_items = RT_NULL;
        rt_free(report);
        free_transport_udp_message(msg);
        return cache_ret;
    }

    msg->sensor_cache_replay = 1;

    rt_kprintf("sensor_cache_replay: sending, node_id %.11s, ch %d, event_id %d\n",
               node_id, rec->channel, msg->transport_udp_data->event_id);
    rt_err_t send_ret = put_gateway_uplink_message(&msg);
    if (send_ret != RT_EOK) {
        remove_business_data_cache(msg->transport_udp_data->event_id);
        free_transport_udp_message(msg);
        return send_ret;
    }
    return RT_EOK;
}

/* ==================== 补传线程 ==================== */
static void sensor_cache_report_process(void *parameter)
{
    while (1) {
        /* 认证成功触发（notify）或 60s 周期兜底 */
        rt_sem_take(g_replay_sem, SENSOR_CACHE_NOTIFY_TIMEOUT_TICKS);

        for (uint8_t sent = 0; sent < SENSOR_CACHE_REPLAY_MAX_PER_ROUND; sent++) {
            if (!service_gateway_auth_is_authenticated()) {
                break;   /* 断网/未认证：数据留在缓存，等下次触发 */
            }
            if (fm25_sensor_cache_count() == 0) {
                break;
            }

            fm25_sensor_record_t rec;
            if (fm25_sensor_cache_read_oldest(&rec) != RT_EOK) {
                break;
            }
            uint16_t count_before = fm25_sensor_cache_count();

            uint8_t node_id[NODE_ID_LENGTH];
            if (!replay_lookup_node_id(rec.node_id4, rec.channel, node_id)) {
                /* 节点已删除/无法匹配：消费丢弃，防堵队列 */
                rt_kprintf("sensor_cache_replay: no match (ch %d), drop oldest record, remaining %d\n",
                           rec.channel, fm25_sensor_cache_count());
                fm25_sensor_cache_consume();
                continue;
            }

            if (replay_send_one(node_id, &rec) != RT_EOK) {
                rt_kprintf("sensor_cache_replay: send failed, stop this round\n");
                break;
            }

            /* 等待平台 ACK：ACK 处理侧 consume 使 count 减少（其他失败回存只会增加 count） */
            for (int i = 0; i < SENSOR_CACHE_ACK_POLL_COUNT && fm25_sensor_cache_count() >= count_before; i++) {
                rt_thread_mdelay(SENSOR_CACHE_ACK_POLL_MS);
            }
            if (fm25_sensor_cache_count() >= count_before) {
                rt_kprintf("sensor_cache_replay: ack timeout, stop this round, remaining %d\n",
                           fm25_sensor_cache_count());
                break;   /* 未 ACK：结束本轮等下次触发（数据仍在缓存头） */
            }
            rt_thread_mdelay(SENSOR_CACHE_INTERVAL_MS);
        }
    }
}

/* ==================== 公开接口 ==================== */
void service_sensor_cache_report_notify(void)
{
    if (g_replay_sem != RT_NULL) {
        rt_sem_release(g_replay_sem);
    }
}

int service_sensor_cache_report_start(void)
{
    if (g_replay_sem != RT_NULL) {
        return RT_EOK;
    }
    g_replay_sem = rt_sem_create("sensor_replay", 0, RT_IPC_FLAG_FIFO);
    if (g_replay_sem == RT_NULL) {
        rt_kprintf("Error: create sensor replay sem failed\n");
        return -RT_ERROR;
    }
    rt_thread_t thread = rt_thread_create("sensor_replay", sensor_cache_report_process,
                                          RT_NULL, SENSOR_CACHE_THREAD_STACK,
                                          SENSOR_CACHE_THREAD_PRIORITY, SENSOR_CACHE_THREAD_TIMESLICE);
    if (thread == RT_NULL) {
        rt_kprintf("Error: create sensor replay thread failed\n");
        return -RT_ERROR;
    }
    rt_thread_startup(thread);
    rt_kprintf("sensor cache report service started\n");
    return RT_EOK;
}
INIT_APP_EXPORT(service_sensor_cache_report_start);
