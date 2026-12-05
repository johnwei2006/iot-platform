#ifndef DEVICE_STATE_STORE_H_
#define DEVICE_STATE_STORE_H_

#include <stdint.h>
#include <rtthread.h>

#define DEVICE_STATE_STATUS_OFF     2
#define DEVICE_STATE_STATUS_ON      1
#define DEVICE_STATE_MAX_ENTRIES    16

/**
 * @brief 设备状态 RAM 表：记录 0x19 控制执行后的通道状态，供 0x1D 状态查询回复。
 *
 * 设备配置（config_device_t）只有 on/off/set_hex 命令、无状态读取命令，
 * 因此状态来源为控制执行结果：ON 成功→开(1)，OFF 成功→关(2)，SET 成功→开并记录 value。
 */
typedef struct
{
    uint8_t     node_id[11];
    uint8_t     channel;
    uint8_t     status;     /* 1-开 2-关 */
    uint8_t     value[4];   /* 开度/设定值，按 0x19 请求的线上字节序原样保存回显 */
} device_state_entry_t;

rt_err_t device_state_store_init(void);

/** 更新（新增或覆盖）一条通道状态。 */
rt_err_t device_state_store_update(const uint8_t *node_id, uint8_t channel,
                                   uint8_t status, const uint8_t value_be[4]);

/** 查询通道状态；不存在返回 RT_ERROR，status/value 置默认关(2)/0。 */
rt_err_t device_state_store_get(const uint8_t *node_id, uint8_t channel,
                                uint8_t *status, uint8_t value_be[4]);

void device_state_store_clear(void);

#endif /*DEVICE_STATE_STORE_H_*/
