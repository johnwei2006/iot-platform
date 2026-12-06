#include "business_data_cache.h"

static uint32_t g_cache_stamp = 0;  // 插入/更新序号计数器

/**
 * @brief 缓存初始化（系统启动时调用一次）
 */
rt_err_t business_data_cache_init(void)
{
    // 初始化互斥锁
    if (rt_mutex_init(&cache_mutex, "bus_cache_mutex", RT_IPC_FLAG_FIFO) != RT_EOK)
    {
        return RT_ERROR;
    }

    // 清空缓存表
    memset(g_cache_table, 0, sizeof(g_cache_table));
    return RT_EOK;
}

/**
 * @brief 查找缓存节点（内部函数）
 */
static cache_node_t *cache_find_node(uint32_t event_id)
{
    for (int i = 0; i < CACHE_MAX_COUNT; i++)
    {
        if (g_cache_table[i].used && g_cache_table[i].event_id == event_id)
        {
            return &g_cache_table[i];
        }
    }
    return RT_NULL;
}

/**
 * @brief 申请空闲节点（内部函数）
 */
static cache_node_t *cache_alloc_node(void)
{
    for (int i = 0; i < CACHE_MAX_COUNT; i++)
    {
        if (!g_cache_table[i].used)
        {
            g_cache_table[i].used = RT_TRUE;
            return &g_cache_table[i];
        }
    }
    return RT_NULL;
}

static int cache_used_size(void)
{
    int count = 0;
    for (int i = 0; i < CACHE_MAX_COUNT; i++)
    {
        if (g_cache_table[i].used)
        {
            count++;
        }
    }
    return count;
}

/**
 * @brief 按节点登记的释放函数释放业务数据（free_fn 为空则仅释放顶层）
 */
static void cache_free_business_data(cache_node_t *node)
{
    if (node->business_data == RT_NULL)
    {
        return;
    }
    if (node->free_fn != RT_NULL)
    {
        node->free_fn(node->business_data);
    }
    else
    {
        rt_free(node->business_data);
    }
    node->business_data = RT_NULL;
    node->free_fn = RT_NULL;
}

/**
 * @brief 槽满时淘汰最旧条目（stamp 最小），释放其数据并返回该槽位（内部函数）
 */
static cache_node_t *cache_evict_oldest_node(void)
{
    cache_node_t *oldest = RT_NULL;
    for (int i = 0; i < CACHE_MAX_COUNT; i++)
    {
        if (g_cache_table[i].used &&
            (oldest == RT_NULL || g_cache_table[i].stamp < oldest->stamp))
        {
            oldest = &g_cache_table[i];
        }
    }
    if (oldest != RT_NULL)
    {
        rt_kprintf("put_business_data_cache: cache full, evict oldest event_id: %d \r\n", oldest->event_id);
        cache_free_business_data(oldest);
        oldest->used = RT_FALSE;
        oldest->event_id = 0;
    }
    return oldest;
}
// ==================== 你要的三个接口 ====================

/**
 * @brief 存入/更新缓存（存在则覆盖，不存在则新增）
 * @param event_id      事件ID（key）
 * @param business_data 业务数据（value）
 * @return RT_EOK 成功
 */
rt_err_t put_business_data_cache(uint32_t event_id, void *business_data)
{
    return put_business_data_cache_ex(event_id, business_data, RT_NULL);
}

/**
 * @brief 存入/更新缓存并登记深度释放函数（存在则覆盖，不存在则新增）
 * @param event_id      事件ID（key）
 * @param business_data 业务数据（value）
 * @param free_fn       深度释放函数（含内嵌堆数组的业务结构登记；NULL 仅释放顶层）
 * @return RT_EOK 成功
 */
rt_err_t put_business_data_cache_ex(uint32_t event_id, void *business_data, void (*free_fn)(void *))
{
    if (business_data == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&cache_mutex, RT_WAITING_FOREVER);

    // 1. 查找是否已存在
    cache_node_t *node = cache_find_node(event_id);

    // 2. 存在 → 覆盖（旧数据按其登记的释放函数释放，防止内嵌数组泄漏）
    if (node != RT_NULL)
    {
        cache_free_business_data(node);
        node->business_data = business_data;
        node->free_fn = free_fn;
        node->stamp = ++g_cache_stamp;
        rt_mutex_release(&cache_mutex);
        return RT_EOK;
    }

    // 3. 不存在 → 新建（槽满时淘汰最旧条目，防止服务早退路径残留导致槽位永久占满）
    node = cache_alloc_node();
    if (node == RT_NULL)
    {
        node = cache_evict_oldest_node();
        if (node == RT_NULL)
        {
            rt_mutex_release(&cache_mutex);
            return -RT_ENOMEM;  // 缓存满了且无法淘汰
        }
    }

    node->event_id = event_id;
    node->business_data = business_data;
    node->free_fn = free_fn;
    node->stamp = ++g_cache_stamp;
    
    int used_size = cache_used_size();
    rt_kprintf("put_business_data_cache: used_size: %d \r\n", used_size);
    
    rt_mutex_release(&cache_mutex);
    return RT_EOK;
}

/**
 * @brief 根据 event_id 获取缓存数据
 * @param event_id      事件ID
 * @param business_data 输出：数据指针（你自己定义的结构体）
 * @return RT_EOK 成功
 */
rt_err_t get_business_data_cache(uint32_t event_id, void **business_data)
{
    // if (*business_data == RT_NULL)
    //     return -RT_EINVAL;

    rt_mutex_take(&cache_mutex, RT_WAITING_FOREVER);

    cache_node_t *node = cache_find_node(event_id);
    if (node == RT_NULL)
    {
        rt_mutex_release(&cache_mutex);
        return RT_ERROR;  // 未找到
    }

    *business_data = node->business_data;  // 返回数据指针

    rt_mutex_release(&cache_mutex);
    return RT_EOK;
}

/**
 * @brief 取出业务数据并清空槽位但不释放（所有权移交调用方）
 * @param event_id      事件ID（key）
 * @param business_data 输出：数据指针
 * @return RT_EOK 成功
 */
rt_err_t take_business_data_cache(uint32_t event_id, void **business_data)
{
    if (business_data == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&cache_mutex, RT_WAITING_FOREVER);

    cache_node_t *node = cache_find_node(event_id);
    if (node == RT_NULL)
    {
        rt_mutex_release(&cache_mutex);
        return RT_ERROR;  // 未找到
    }

    *business_data = node->business_data;
    node->business_data = RT_NULL;
    node->used = RT_FALSE;
    node->event_id = 0;

    rt_mutex_release(&cache_mutex);
    return RT_EOK;
}

/**
 * @brief 删除缓存（自动释放内存）
 * @param event_id 事件ID
 * @return RT_EOK 成功
 */
rt_err_t remove_business_data_cache(uint32_t event_id)
{
    rt_mutex_take(&cache_mutex, RT_WAITING_FOREVER);

    cache_node_t *node = cache_find_node(event_id);
    if (node == RT_NULL)
    {
        rt_mutex_release(&cache_mutex);
        return RT_ERROR;
    }

    // 释放业务数据内存（按登记的释放函数，含内嵌堆数组）
    cache_free_business_data(node);

    // 清空节点
    node->used = RT_FALSE;
    node->event_id = 0;

    rt_mutex_release(&cache_mutex);
    return RT_EOK;
}

/**
 * @brief 清空所有缓存（可选）
 */
void clear_all_business_cache(void)
{
    rt_mutex_take(&cache_mutex, RT_WAITING_FOREVER);

    for (int i = 0; i < CACHE_MAX_COUNT; i++)
    {
        if (g_cache_table[i].used && g_cache_table[i].business_data)
        {
            cache_free_business_data(&g_cache_table[i]);
        }
    }

    memset(g_cache_table, 0, sizeof(g_cache_table));

    rt_mutex_release(&cache_mutex);
}

INIT_COMPONENT_EXPORT(business_data_cache_init);