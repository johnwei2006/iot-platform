#include "sensor_value_cache.h"

static sensor_value_entry_t g_sensor_value_table[SENSOR_VALUE_CACHE_MAX_ENTRIES];
static struct rt_mutex g_sensor_value_mutex;

rt_err_t sensor_value_cache_init(void)
{
    if (rt_mutex_init(&g_sensor_value_mutex, "sensor_val_mutex", RT_IPC_FLAG_FIFO) != RT_EOK)
    {
        return RT_ERROR;
    }
    rt_memset(g_sensor_value_table, 0, sizeof(g_sensor_value_table));
    return RT_EOK;
}

static sensor_value_entry_t *sensor_value_find(const uint8_t *node_id, uint8_t channel)
{
    for (int i = 0; i < SENSOR_VALUE_CACHE_MAX_ENTRIES; i++)
    {
        if (g_sensor_value_table[i].channel != 0
                && g_sensor_value_table[i].channel == channel
                && rt_memcmp(g_sensor_value_table[i].node_id, node_id, 11) == 0)
        {
            return &g_sensor_value_table[i];
        }
    }
    return RT_NULL;
}

rt_err_t sensor_value_cache_update(const uint8_t *node_id, uint8_t channel, const uint8_t value_be[4])
{
    if (node_id == RT_NULL || channel == 0 || value_be == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_value_mutex, RT_WAITING_FOREVER);

    sensor_value_entry_t *entry = sensor_value_find(node_id, channel);
    if (entry == RT_NULL)
    {
        for (int i = 0; i < SENSOR_VALUE_CACHE_MAX_ENTRIES; i++)
        {
            if (g_sensor_value_table[i].channel == 0)
            {
                entry = &g_sensor_value_table[i];
                break;
            }
        }
        if (entry == RT_NULL)
        {
            rt_mutex_release(&g_sensor_value_mutex);
            rt_kprintf("sensor_value_cache: table full\n");
            return -RT_ENOMEM;
        }
        rt_memset(entry, 0, sizeof(sensor_value_entry_t));
        rt_memcpy(entry->node_id, node_id, 11);
        entry->channel = channel;
    }
    entry->valid = 1;
    entry->fresh = SENSOR_VALUE_FRESH_NEW;
    rt_memcpy(entry->value, value_be, 4);

    rt_mutex_release(&g_sensor_value_mutex);
    return RT_EOK;
}

rt_err_t sensor_value_cache_mark_stale(const uint8_t *node_id, uint8_t channel)
{
    if (node_id == RT_NULL || channel == 0)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_value_mutex, RT_WAITING_FOREVER);

    sensor_value_entry_t *entry = sensor_value_find(node_id, channel);
    if (entry == RT_NULL || entry->valid == 0)
    {
        /* 从未读到过：无旧值可保留，上报侧按"无有效数据"处理 */
        rt_mutex_release(&g_sensor_value_mutex);
        return RT_ERROR;
    }
    entry->fresh = SENSOR_VALUE_FRESH_OLD;

    rt_mutex_release(&g_sensor_value_mutex);
    return RT_EOK;
}

rt_err_t sensor_value_cache_get(const uint8_t *node_id, uint8_t channel,
                                uint8_t *fresh, uint8_t value_be[4])
{
    if (node_id == RT_NULL || fresh == RT_NULL || value_be == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_value_mutex, RT_WAITING_FOREVER);

    sensor_value_entry_t *entry = sensor_value_find(node_id, channel);
    if (entry == RT_NULL || entry->valid == 0)
    {
        *fresh = SENSOR_VALUE_FRESH_OLD;
        rt_memset(value_be, 0, 4);
        rt_mutex_release(&g_sensor_value_mutex);
        return RT_ERROR;
    }
    *fresh = entry->fresh;
    rt_memcpy(value_be, entry->value, 4);

    rt_mutex_release(&g_sensor_value_mutex);
    return RT_EOK;
}

void sensor_value_cache_clear(void)
{
    rt_mutex_take(&g_sensor_value_mutex, RT_WAITING_FOREVER);
    rt_memset(g_sensor_value_table, 0, sizeof(g_sensor_value_table));
    rt_mutex_release(&g_sensor_value_mutex);
}

INIT_COMPONENT_EXPORT(sensor_value_cache_init);
