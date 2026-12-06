#ifndef SENSOR_VALUE_CACHE_H_
#define SENSOR_VALUE_CACHE_H_

#include <stdint.h>
#include <rtthread.h>

#include "../config/config_manager.h"

/* 预读缓存容量上限：MAX_NODES(15) x MAX_CHANNELS(16)，按需占槽 */
#define SENSOR_VALUE_CACHE_MAX_ENTRIES   (MAX_NODES * MAX_CHANNELS)

/* 0x18 channelResult 新鲜度语义（与平台约定同步） */
#define SENSOR_VALUE_FRESH_NEW           1   /* 最近一轮预读成功 */
#define SENSOR_VALUE_FRESH_OLD           0   /* 最近一轮预读失败，缓存为上次成功值 */

/**
 * @brief 传感器值 RAM 缓存：预读定时任务写入，0x18 上报服务直接取值，避免上报时同步等待 Modbus。
 *
 * 数据来源为周期预读任务：
 *   读取成功 → sensor_value_cache_update（valid=1, fresh=1 新值）；
 *   读取失败 → sensor_value_cache_mark_stale（保留上次成功值，fresh=0 旧值）。
 * 上报侧按 fresh 区分：0=新值(成功)、6=旧值、4=无有效数据（从未读到过）。
 */
typedef struct
{
    uint8_t     node_id[11];
    uint8_t     channel;
    uint8_t     valid;      /* 是否已有过成功读数 */
    uint8_t     fresh;      /* 1-新值(最近一轮读取成功) 0-旧值(最近一轮读取失败) */
    uint8_t     value[4];   /* 大端原始值 */
} sensor_value_entry_t;

rt_err_t sensor_value_cache_init(void);

/** 写入一次成功读数（新增或覆盖），置为新值。 */
rt_err_t sensor_value_cache_update(const uint8_t *node_id, uint8_t channel, const uint8_t value_be[4]);

/** 标记最近一轮读取失败：保留旧值、置旧值标志；无既有条目返回 RT_ERROR（不新建）。 */
rt_err_t sensor_value_cache_mark_stale(const uint8_t *node_id, uint8_t channel);

/** 查询缓存值：命中返回 RT_EOK 并带 fresh 标志；从未读到过返回 RT_ERROR。 */
rt_err_t sensor_value_cache_get(const uint8_t *node_id, uint8_t channel,
                                uint8_t *fresh, uint8_t value_be[4]);

void sensor_value_cache_clear(void);

#endif /*SENSOR_VALUE_CACHE_H_*/
