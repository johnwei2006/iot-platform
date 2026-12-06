#ifndef FLASH_BLOCK_INTERNAL_H
#define FLASH_BLOCK_INTERNAL_H

#include <stdint.h>
#include <stdbool.h>
#include "../flash_external/abstract_flash_external.h"

/************************ 存储布局 ************************/
/* 配置存储于 STM32F407 内部 Flash Section11（0x080E0000，124KB 可用，
 * 128KB 扇区尾部 4KB 保留不用）。整体擦写约束下的方案：
 *   基础镜像（块管理区 + 144x96B 数据块） + 追加日志（免擦除编程，1->0），
 *   日志达阈值后上电整扇区压缩；详见 flash_block_internal.c。
 * 对外接口与块尺寸保持不变，config_manager 无感知。
 * 注：旧 FRAM 后端实现保留于 flash_external/flash_block.{c,h}，供后续
 *     W25Q128 等外部 Flash 扩展使用（当前未编入工程）。 */
#define BLOCK_SIZE_BYTES        96      // 块大小：96Byte/0x60
#define BLOCK_NUM_TOTAL         144     // 总块数（96*144=13824Byte=13.5KB）

// 块类型枚举
typedef enum {
    BLOCK_TYPE_NONE           = 0,    // 未使用
    BLOCK_TYPE_GATEWAY_CONFIG = 1,    // 网关信息（包括网关Lora）
    BLOCK_TYPE_NODE_CONFIG    = 2,    // 节点信息（包括节点Lora）
    BLOCK_TYPE_NODE_SENSOR    = 3,    // 节点传感器
    BLOCK_TYPE_NODE_DEVICE    = 4,    // 节点设备
    BLOCK_TYPE_TASK           = 5,    // 任务配置
    BLOCK_TYPE_AUTH_SECRET    = 6     // 网关认证预共享密钥
} block_type_t;

// 块索引项（映射块号与业务属性）
typedef struct {
    uint16_t        block_num;              // 块编号（0~BLOCK_TOTAL_NUM-1）
    block_type_t    type;                   // 块类型
    uint8_t         id[11];                 // 块ID（匹配GATEWAY_ID_LENGTH、NODE_ID_LENGTH）
    uint8_t         channel;                // 通道号（如节点传感器的通道号），网关信息/节点信息块该字段无效，置-1
} block_index_item_t;   // 16 bytes

// 块管理头部（RAM 常驻镜像：块状态与索引，与 flash 内基础镜像同构）
typedef struct {
    uint8_t         bitmap[BLOCK_NUM_TOTAL / 8]; // 块占用位图（1=占用，0=空闲） 144/8=18 bytes
    uint16_t        used_block_num;            // 已使用块数
    block_index_item_t block_index[BLOCK_NUM_TOTAL]; // 块索引表
    uint32_t        crc32;                     // 管理区CRC32（不含自身）
} block_manager_t;

/************************ 核心接口 ************************/
// 初始化块管理模块（加载/回放 section11 基础镜像与日志，必要时自动从旧 FRAM 导入）
int flash_block_manager_init(void);

flash_status flash_block_reset(void);

// 分配块（指定类型、节点ID、序号）
// 返回值：成功=块号，失败=0xFFFF
uint16_t block_alloc(block_type_t type, const uint8_t *node_id, uint8_t channel, int16_t specific_block_index);

// 释放块（按块号）
flash_status block_free(uint16_t block_num);

// 写入块数据（按块号，自动校验）
flash_status block_write(uint16_t block_num, const void *data, uint8_t data_size);

// 读取块数据（按块号，自动校验）
flash_status block_read(uint16_t block_num, void *data, uint8_t data_size);

// 根据属性查找块号
// 返回值：成功=块号，失败=0xFFFF
uint16_t block_find(block_type_t type, const uint8_t *node_id, uint8_t channel);

// 返回值：成功=块号，失败=0xFFFF
uint16_t block_find_by_type(block_type_t type, uint16_t occurrence);

// 返回值：成功=删除块数，失败=0xFFFF
uint16_t block_delete_by_type_and_id(block_type_t type, const uint8_t *id);

// 返回值：成功=块数，失败=0xFFFF
uint16_t block_size_by_type(block_type_t type);
// 获取块使用状态
void block_print_status(uint16_t *used, uint16_t *total, bool print_detail);

flash_status read_block_item_by_block_num(uint16_t block_num, block_index_item_t *item);

#endif // FLASH_BLOCK_INTERNAL_H
