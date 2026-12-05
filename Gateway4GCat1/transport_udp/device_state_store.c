#include "device_state_store.h"

static device_state_entry_t g_device_state_table[DEVICE_STATE_MAX_ENTRIES];
static struct rt_mutex g_device_state_mutex;

rt_err_t device_state_store_init(void)
{
    if (rt_mutex_init(&g_device_state_mutex, "dev_state_mutex", RT_IPC_FLAG_FIFO) != RT_EOK)
    {
        return RT_ERROR;
    }
    rt_memset(g_device_state_table, 0, sizeof(g_device_state_table));
    return RT_EOK;
}

static device_state_entry_t *device_state_find(const uint8_t *node_id, uint8_t channel)
{
    for (int i = 0; i < DEVICE_STATE_MAX_ENTRIES; i++)
    {
        if (g_device_state_table[i].channel != 0
                && g_device_state_table[i].channel == channel
                && rt_memcmp(g_device_state_table[i].node_id, node_id, 11) == 0)
        {
            return &g_device_state_table[i];
        }
    }
    return RT_NULL;
}

rt_err_t device_state_store_update(const uint8_t *node_id, uint8_t channel,
                                   uint8_t status, const uint8_t value_be[4])
{
    if (node_id == RT_NULL || channel == 0 || value_be == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_device_state_mutex, RT_WAITING_FOREVER);

    device_state_entry_t *entry = device_state_find(node_id, channel);
    if (entry == RT_NULL)
    {
        for (int i = 0; i < DEVICE_STATE_MAX_ENTRIES; i++)
        {
            if (g_device_state_table[i].channel == 0)
            {
                entry = &g_device_state_table[i];
                break;
            }
        }
        if (entry == RT_NULL)
        {
            rt_mutex_release(&g_device_state_mutex);
            rt_kprintf("device_state_store: table full\n");
            return -RT_ENOMEM;
        }
        rt_memset(entry, 0, sizeof(device_state_entry_t));
        rt_memcpy(entry->node_id, node_id, 11);
        entry->channel = channel;
    }
    entry->status = status;
    rt_memcpy(entry->value, value_be, 4);

    rt_mutex_release(&g_device_state_mutex);
    return RT_EOK;
}

rt_err_t device_state_store_get(const uint8_t *node_id, uint8_t channel,
                                uint8_t *status, uint8_t value_be[4])
{
    if (node_id == RT_NULL || status == RT_NULL || value_be == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_device_state_mutex, RT_WAITING_FOREVER);

    device_state_entry_t *entry = device_state_find(node_id, channel);
    if (entry == RT_NULL)
    {
        *status = DEVICE_STATE_STATUS_OFF;
        rt_memset(value_be, 0, 4);
        rt_mutex_release(&g_device_state_mutex);
        return RT_ERROR;
    }
    *status = entry->status;
    rt_memcpy(value_be, entry->value, 4);

    rt_mutex_release(&g_device_state_mutex);
    return RT_EOK;
}

void device_state_store_clear(void)
{
    rt_mutex_take(&g_device_state_mutex, RT_WAITING_FOREVER);
    rt_memset(g_device_state_table, 0, sizeof(g_device_state_table));
    rt_mutex_release(&g_device_state_mutex);
}

INIT_COMPONENT_EXPORT(device_state_store_init);
