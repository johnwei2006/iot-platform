#ifndef BUSINESS_DATA_CACHE_H_
#define BUSINESS_DATA_CACHE_H_ 

#include <rtthread.h>
#include <stdint.h>
#include <string.h>

// ==================== 配置 ====================
#define CACHE_MAX_COUNT        5       // 最大缓存条数
#define BUSINESS_DATA_MAX_LEN  256     // 业务数据最大长度

// ==================== 缓存节点结构体 ====================
typedef struct {
    rt_bool_t   used;               // 是否使用
    uint32_t    event_id;           // KEY：事件ID
    void        *business_data;     // VALUE：业务数据指针
    uint32_t    stamp;              // 插入/更新序号（槽满时淘汰 stamp 最小的最旧条目）
    void        (*free_fn)(void *); // 深度释放函数（内嵌堆数组结构登记；NULL 表示仅 rt_free 顶层）
    //uint32_t    data_len;           // 数据长度（可选）
} cache_node_t;

// ==================== 全局缓存管理 ====================
static struct rt_mutex cache_mutex;
static cache_node_t g_cache_table[CACHE_MAX_COUNT];

rt_err_t business_data_cache_init(void);
static cache_node_t *cache_alloc_node(void);
static int cache_used_size(void);
rt_err_t put_business_data_cache(uint32_t event_id, void *business_data);
/** 存入/更新缓存并登记深度释放函数：缓存内部淘汰/覆盖/删除/清空时按 free_fn 释放，
 *  避免只释放顶层导致 items 等内嵌堆数组泄漏。free_fn 为 NULL 时等价 put_business_data_cache。 */
rt_err_t put_business_data_cache_ex(uint32_t event_id, void *business_data, void (*free_fn)(void *));
rt_err_t get_business_data_cache(uint32_t event_id, void **business_data);
/** 取出业务数据并清空槽位但不释放：所有权移交给调用方（用于打破 cache 与消息共享指针）。 */
rt_err_t take_business_data_cache(uint32_t event_id, void **business_data);
rt_err_t remove_business_data_cache(uint32_t event_id);
void clear_all_business_cache(void);
#endif /*BUSINESS_DATA_CACHE_H_*/
