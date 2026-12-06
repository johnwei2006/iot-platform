#ifndef FM25_SENSOR_CACHE_H_
#define FM25_SENSOR_CACHE_H_

#include <stdint.h>
#include <rtthread.h>

/*
 * FM25V01 传感器数据环形缓存（独占 16KB 全片）
 *
 * 用途：临时缓存"上报失败"的传感器数据，恢复联网后补传；
 *       环形存储，存满覆盖最早记录（既定语义）。
 *
 * 布局（16 + 1023 x 16 = 16384 字节，恰好铺满全片）：
 *   0x0000  缓存头部 16B（magic/version/write_index/read_index/count/crc8）
 *   0x0010  记录槽 0..1022，每槽 16B
 *
 * 记录格式（16B，无记录 CRC，由"先记录后头部"的写入顺序保证掉电安全）：
 *   [0..3]   node_id4   节点编码后 4 位
 *   [4]      channel_hi 通道号高字节（保留，写 0）
 *   [5]      channel    通道号
 *   [6..11]  time6      采集时间 HH MM SS 各 1 字节（无日期）
 *   [12..15] value_be   数据 4 字节，大端（与 0x18/0x1A 线上字节序一致）
 *
 * 掉电安全：put 先写记录（单次 SPI 事务）、后写头部。头部未推进时，
 * 残缺记录槽位落在有效读取窗口 [read_index, read_index+count) 之外，读侧不会读到。
 * FRAM 非易失，重启后指针从头部恢复，已缓存数据不丢。
 *
 * 注意：配置块系统已迁出 FRAM（flash_internal/flash_block_internal，Section11），
 * 本模块独占 16KB 全片，fm25_sensor_cache_init 由 INIT_COMPONENT_EXPORT 自动调用
 * （依赖 flash_init 先行完成，顺序由 uvprojx 组内文件序保证）。
 */

#define FM25_SENSOR_CACHE_HEADER_ADDR     0x0000u
#define FM25_SENSOR_CACHE_HEADER_SIZE     16u
#define FM25_SENSOR_CACHE_RECORD_AREA     0x0010u
#define FM25_SENSOR_CACHE_RECORD_SIZE     16u
#define FM25_SENSOR_CACHE_CAPACITY        1023u   /* (16384-16)/16 */

#define FM25_SENSOR_CACHE_MAGIC           0xA55Au
#define FM25_SENSOR_CACHE_VERSION         1u

/** 单条缓存记录（RAM 形态，16 字节，全 uint8_t 无对齐填充） */
typedef struct
{
    uint8_t     node_id4[4];    /* 节点编码后 4 位 */
    uint8_t     channel_hi;     /* 通道号高字节（保留，写 0） */
    uint8_t     channel;        /* 通道号 */
    uint8_t     time6[6];       /* HH MM SS 各 1 字节 */
    uint8_t     value_be[4];    /* 数据，大端 */
} fm25_sensor_record_t;         /* 16 bytes */

/**
 * @brief  初始化缓存：加载头部，magic/version/CRC 校验失败则格式化（指针清零，记录区不动）。
 * @note   由 INIT_COMPONENT_EXPORT 自动调用（配置块已迁出 FRAM）。
 * @return RT_EOK 成功；-RT_ERROR FRAM 读失败
 */
int fm25_sensor_cache_init(void);

/**
 * @brief  写入一条记录（上报失败数据）。满载时覆盖最旧记录（read_index 同步前移）。
 * @return RT_EOK 成功；-RT_EINVAL 参数错误；-RT_ERROR FRAM 写失败/未初始化
 */
rt_err_t fm25_sensor_cache_put(const uint8_t node_id4[4], uint8_t channel,
                               const uint8_t time6[6], const uint8_t value_be[4]);

/**
 * @brief  读取最旧一条未消费记录（不消费）。
 * @return RT_EOK 成功；RT_ERROR 无数据；-RT_ERROR FRAM 读失败/未初始化
 */
rt_err_t fm25_sensor_cache_read_oldest(fm25_sensor_record_t *out);

/**
 * @brief  消费（删除）最旧一条记录：补传成功后调用。read_index 前移、count 减一。
 * @return RT_EOK 成功；RT_ERROR 无数据；-RT_ERROR FRAM 写失败/未初始化
 */
rt_err_t fm25_sensor_cache_consume(void);

/** @brief 当前未消费记录数（未初始化返回 0）。 */
uint16_t fm25_sensor_cache_count(void);

/** @brief 缓存总容量（固定 1023）。 */
uint16_t fm25_sensor_cache_capacity(void);

/** @brief 强制格式化：头部清零重建，记录区不动（调试/异常恢复用）。 */
void fm25_sensor_cache_format(void);

#endif /*FM25_SENSOR_CACHE_H_*/
