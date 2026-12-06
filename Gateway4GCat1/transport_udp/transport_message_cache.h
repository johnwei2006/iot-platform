#ifndef TRANSPORT_MESSAGE_CACHE_H_
#define TRANSPORT_MESSAGE_CACHE_H_ 

#include  <rtthread.h>
#include "../utils/cps_list.h"
#include "../transport_udp/transport_udp_message.h"
#include <stdbool.h>

// 上行缓存条目最大驻留时间（超时未 ACK 即释放，防止缓存无限增长）
#define UPLINK_MESSAGE_CACHE_TTL_TICKS   (60u * RT_TICK_PER_SECOND)

extern struct   cps_list_node *uplink_message_cache_head_node;
extern rt_uint8_t current_resend_uplink_message_index;
extern rt_mutex_t uplink_message_cache_mutex;

rt_err_t put_uplink_message_cache(transport_udp_message_t *transport_udp_message);

/** 按 message_id 查询上行缓存（加锁）；命中时 *out 返回消息指针，不转移所有权 */
rt_err_t query_uplink_message_cache_by_message_id(transport_udp_message_t **out, rt_uint32_t message_id);

rt_err_t remove_uplink_message_cache(rt_uint32_t message_id);

/** 释放上行缓存中驻留超过 TTL 的消息（周期调用） */
void uplink_message_cache_expire_process(void);

/** 清空上行缓存并释放全部消息（认证 invalidate/断线重连时调用） */
void clear_uplink_message_cache(void);

transport_udp_message_t* get_next_uplink_message_cache(void);

int transport_message_cache_init(void);

rt_err_t free_transport_udp_message(transport_udp_message_t *transport_udp_message);

rt_err_t free_raw_udp_message(raw_udp_message_t *raw_udp_message);

uint16_t get_uplink_message_cache_size(void);

#endif /*TRANSPORT_MESSAGE_CACHE_H_*/