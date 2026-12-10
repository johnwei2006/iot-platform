/*
 * Copyright (c) 2020-2021, Kebai Development Team
 * Describe: 配置块管理（后端：STM32F407 内部 Flash Section11，0x080E0000，124KB 可用，
 *           128KB 扇区尾部 4KB 保留不用）
 * License-Identifier: KB_Base_RTT
 * Change Logs:
 * Date          Author         Notes
*/

/************************ 存储方案 ************************
 * 整体擦写约束（Section11 只能整扇区擦除）下的方案：
 *   基础镜像（块管理区 + 144x96B 数据块，RAM 常驻同构镜像）
 *   + 追加日志（HAL_FLASH_Program BYTE 免擦编程，1->0），
 *   日志达阈值（上电）或写满（运行期）后整扇区压缩。
 * 崩溃安全：
 *   - 日志记录的 crc32 字段最后编程，作为提交标记
 *     （0xFFFFFFFF 或校验不匹配 = 未提交，回放时丢弃）；
 *   - 压缩时头部（含 image_crc32）最后编程，作为镜像有效标记。
 * 存量迁移：
 *   - 首次升级启动时自动从旧 FRAM 布局（管理区@0x0000、数据区@0xA00+i*96）导入，
 *     成功后释放 FRAM（可供 fm25_sensor_cache 等模块使用）；
 *   - AUTH_SECRET 块同步备份到 RTC 备份寄存器（DR5~DR19，避开 drv_rtc 占用的 DR1~DR4），
 *     镜像损坏且 FRAM 导入失败时兜底恢复。
 * 对外接口与块尺寸不变，config_manager 无感知。
 * 注：旧 FRAM 后端实现保留于 flash_external/flash_block.{c,h}，供后续
 *     W25Q128 等外部 Flash 扩展使用（当前未编入工程，避免符号重复）。
 * 注意：INIT_COMPONENT_EXPORT 回调运行于 main 线程（栈仅 2048B），
 *       本文件所有函数禁止在栈上使用大对象。
 ***********************************************************/

#include <string.h>
#include <stddef.h>
#include <stdbool.h>
#include <rtthread.h>
#include "stm32f4xx_flash.h"
#include "../flash_external/abstract_flash_external.h"
#include "flash_block_internal.h"

/************************ Section11 布局常量 ************************/
#define CFG_FLASH_BASE          ADDR_FLASH_SECTOR_11    /* 0x080E0000 */
#define CFG_FLASH_SIZE          0x0001F000UL            /* 124KB（尾部 4KB 保留不用） */

#define CFG_HEAD_OFFSET         0x00000000UL            /* 头部 16B：magic/version/image_crc32/head_crc32 */
#define CFG_IMAGE_OFFSET        0x00000400UL            /* 基础镜像起始：block_manager_t + 144x96B */
#define CFG_JOURNAL_OFFSET      0x00004800UL            /* 追加日志起始 */

#define CFG_IMAGE_SIZE          (sizeof(block_manager_t) + (uint32_t)BLOCK_NUM_TOTAL * BLOCK_SIZE_BYTES)
#define CFG_JOURNAL_SIZE        (CFG_FLASH_SIZE - CFG_JOURNAL_OFFSET)

#define CFG_HEAD_MAGIC          0x3143424BUL            /* "KBC1" */
#define CFG_HEAD_VERSION        0x0001U
#define CFG_COMPACT_THRESHOLD_PCT   75                  /* 上电时日志占用>=75% 则压缩 */

/* Section11 头部（16B） */
typedef struct {
    uint32_t    magic;          /* CFG_HEAD_MAGIC */
    uint16_t    version;        /* CFG_HEAD_VERSION */
    uint16_t    reserved;
    uint32_t    image_crc32;    /* 基础镜像（管理区+数据区）CRC32 */
    uint32_t    head_crc32;     /* 头部自身CRC32（不含本字段，最后编程=镜像有效标记） */
} cfg_head_t;   /* 16 bytes */

/************************ 旧 FRAM 布局常量（仅存量导入用） ************************/
#define FRAM_MGR_ADDR           0x00000000UL            /* 管理区起始（block_manager_t） */
#define FRAM_DATA_ADDR          0x00000A00UL            /* 数据区起始（0xA00 + i*96） */

/************************ 追加日志 ************************/
typedef enum {
    JOURNAL_OP_ALLOC    = 1,    /* 块分配（索引项生效） */
    JOURNAL_OP_WRITE    = 2,    /* 块数据写入（索引项+数据生效） */
    JOURNAL_OP_DELETE   = 3     /* 块释放 */
} journal_op_t;

/* 定长日志记录；crc32 覆盖 offsetof(journal_rec_t, crc32) 之前的所有字节，
 * 且 crc32 字段最后编程作为提交标记。 */
typedef struct {
    uint32_t            seq;
    uint8_t             op;
    block_index_item_t  item;
    uint8_t             data[BLOCK_SIZE_BYTES];     /* ALLOC/DELETE 时填 0xFF */
    uint32_t            crc32;
} journal_rec_t;

#define JOURNAL_REC_PAYLOAD_SIZE    ((uint32_t)offsetof(journal_rec_t, crc32))
#define JOURNAL_REC_STRIDE          ((uint32_t)(((sizeof(journal_rec_t) + 3u) / 4u) * 4u))

/************************ PSK RTC 备份寄存器布局 ************************/
/* 占用 DR5~DR19（15个，共60B），DR1~DR4 留给 drv_rtc：
 *   DR5        magic（0x50534B31 "PSK1"）
 *   DR6        crc32（覆盖 DR7~DR19 打包的 52B 缓冲）
 *   DR7~DR19   13 个字 = 52B：meta(4B) + id(12B) + data(36B)
 *              meta = block_num(16b) | channel(8b) | data_size(8b) */
#define PSK_BKP_MAGIC           0x50534B31UL
#define PSK_DATA_MAX            36U                     /* config_auth_secret_t=33B，4字节对齐取36 */
#define PSK_BKP_BUF_SIZE        (4U + 12U + PSK_DATA_MAX)   /* 52B = 13 字 */
#define PSK_BKP_REG_FIRST       5U

/************************ 全局变量 ************************/
static block_manager_t  g_block_mgr;                    /* 管理区 RAM 常驻镜像 */
static uint8_t          g_block_data[BLOCK_NUM_TOTAL][BLOCK_SIZE_BYTES];    /* 数据区 RAM 常驻镜像 */
static bool             g_mgr_inited = false;
static uint32_t         g_journal_offset = 0;           /* 下一条日志写入偏移（不持久化，启动扫描推导） */
static uint32_t         g_journal_seq = 0;
static struct rt_mutex  g_lock;

/************************ CRC32 工具函数 ************************/
#define CRC32_POLY 0xEDB88320UL
/* state 为运行中寄存器值（首段调用传 0xFFFFFFFF），段间可拼接 */
static uint32_t crc32_part(uint32_t state, const uint8_t *data, uint32_t len)
{
    for (uint32_t i = 0; i < len; i++) {
        state ^= data[i];
        for (int j = 0; j < 8; j++) {
            state = (state >> 1) ^ ((state & 1u) ? CRC32_POLY : 0u);
        }
    }
    return state;
}

static uint32_t crc32_calc(const uint8_t *data, uint32_t len)
{
    if (data == NULL || len == 0) return 0;
    return ~crc32_part(0xFFFFFFFFUL, data, len);
}

/* 两段连续缓冲的整体 CRC32（段大小不超过 4GB-1） */
static uint32_t crc32_calc2(const uint8_t *a, uint32_t alen, const uint8_t *b, uint32_t blen)
{
    uint32_t state = crc32_part(0xFFFFFFFFUL, a, alen);
    return ~crc32_part(state, b, blen);
}

/************************ 管理区工具函数 ************************/
static void block_manager_update_crc(block_manager_t *mgr)
{
    mgr->crc32 = crc32_calc((const uint8_t *)mgr, sizeof(block_manager_t) - sizeof(uint32_t));
}

static bool block_manager_crc_ok(const block_manager_t *mgr)
{
    uint32_t crc = crc32_calc((const uint8_t *)mgr, sizeof(block_manager_t) - sizeof(uint32_t));
    return crc == mgr->crc32;
}

static void block_manager_init_empty(block_manager_t *mgr)
{
    memset(mgr, 0, sizeof(*mgr));
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        mgr->block_index[i].block_num = i;
        mgr->block_index[i].type = BLOCK_TYPE_NONE;
        mgr->block_index[i].channel = 0;
    }
}

static bool block_bitmap_is_used(const block_manager_t *mgr, uint16_t block_num)
{
    return (mgr->bitmap[block_num / 8] & (uint8_t)(1u << (block_num % 8))) != 0;
}

/************************ Section11 底层擦写 ************************/
/* 读：内部 Flash 内存映射直读（memcpy） */
static void cfg_flash_read(uint32_t offset, void *data, uint32_t len)
{
    memcpy(data, (const void *)(CFG_FLASH_BASE + offset), len);
}

/* 整扇区擦除（仅 Sector11，约1~2s，期间取指停顿；看门狗未启用，无复位风险） */
static flash_status cfg_flash_erase_sector11(void)
{
    static FLASH_EraseInitTypeDef erase_init;
    uint32_t sector_error = 0;
    flash_status ret = FLASH_OK;

    erase_init.TypeErase    = FLASH_TYPEERASE_SECTORS;
    erase_init.VoltageRange = FLASH_VOLTAGE_RANGE_3;
    erase_init.Sector       = FLASH_SECTOR_11;
    erase_init.NbSectors    = 1;

    HAL_FLASH_Unlock();
    if (HAL_FLASHEx_Erase(&erase_init, &sector_error) != HAL_OK) {
        ret = FLASH_ERROR_INVALID;
    }
    HAL_FLASH_Lock();
    return ret;
}

/* 免擦编程（仅写 0；BYTE 编程可重复编程同一扇区内的未写区域） */
static flash_status cfg_flash_program(uint32_t offset, const uint8_t *data, uint32_t len)
{
    if (data == NULL || len == 0 || offset + len > CFG_FLASH_SIZE) return FLASH_ERROR_PARAM;

    flash_status ret = FLASH_OK;
    HAL_FLASH_Unlock();
    for (uint32_t i = 0; i < len; i++) {
        if (HAL_FLASH_Program(FLASH_TYPEPROGRAM_BYTE, CFG_FLASH_BASE + offset + i, data[i]) != HAL_OK) {
            ret = FLASH_ERROR_INVALID;
            break;
        }
    }
    HAL_FLASH_Lock();

    if (ret == FLASH_OK && memcmp((const void *)(CFG_FLASH_BASE + offset), data, len) != 0) {
        ret = FLASH_ERROR_INVALID;
    }
    return ret;
}

/************************ 日志回放与追加 ************************/
/* 前向声明：日志区写满时运行期压缩 */
static flash_status cfg_compact(void);

/* 单条日志应用到 RAM 镜像（回放与运行期共用） */
static void journal_apply(const journal_rec_t *rec)
{
    uint16_t b = rec->item.block_num;
    if (b >= BLOCK_NUM_TOTAL) return;

    uint8_t byte_idx = b / 8;
    uint8_t bit_idx = b % 8;
    uint8_t mask = (uint8_t)(1u << bit_idx);

    switch (rec->op) {
    case JOURNAL_OP_ALLOC:
    case JOURNAL_OP_WRITE:
        if ((g_block_mgr.bitmap[byte_idx] & mask) == 0) {
            g_block_mgr.bitmap[byte_idx] |= mask;
            g_block_mgr.used_block_num++;
        }
        g_block_mgr.block_index[b] = rec->item;
        g_block_mgr.block_index[b].block_num = b;
        if (rec->op == JOURNAL_OP_WRITE) {
            memcpy(g_block_data[b], rec->data, BLOCK_SIZE_BYTES);
        }
        break;
    case JOURNAL_OP_DELETE:
        if (g_block_mgr.bitmap[byte_idx] & mask) {
            g_block_mgr.bitmap[byte_idx] &= (uint8_t)~mask;
            if (g_block_mgr.used_block_num > 0) g_block_mgr.used_block_num--;
        }
        memset(&g_block_mgr.block_index[b], 0, sizeof(block_index_item_t));
        g_block_mgr.block_index[b].block_num = b;
        break;
    default:
        break;
    }
}

/* 启动扫描有效记录前缀，推导日志写偏移（不持久化） */
static void journal_replay(void)
{
    g_journal_offset = 0;
    g_journal_seq = 0;

    uint32_t off = 0;
    while (off + JOURNAL_REC_STRIDE <= CFG_JOURNAL_SIZE) {
        const uint8_t *rec_addr = (const uint8_t *)(CFG_FLASH_BASE + CFG_JOURNAL_OFFSET + off);
        journal_rec_t rec;
        cfg_flash_read(CFG_JOURNAL_OFFSET + off, &rec, sizeof(rec));

        if (rec.crc32 == 0xFFFFFFFFUL) break;   /* 未提交（crc32 最后编程，编程中断即保持全FF） */
        if (crc32_calc(rec_addr, JOURNAL_REC_PAYLOAD_SIZE) != rec.crc32) break;  /* 不完整/损坏 */

        journal_apply(&rec);
        g_journal_seq = rec.seq;
        off += JOURNAL_REC_STRIDE;
    }
    g_journal_offset = off;
}

/* 追加一条日志（调用方需持锁；失败时 RAM 镜像不动）。
 * 运行期日志区写满则现场压缩（擦除约1~2s）后重试一次。 */
static flash_status journal_append_rec(journal_rec_t *rec)
{
    if (g_journal_offset + JOURNAL_REC_STRIDE > CFG_JOURNAL_SIZE) {
        flash_status ret = cfg_compact();
        if (ret != FLASH_OK) return ret;
    }

    rec->seq = g_journal_seq + 1;
    rec->crc32 = crc32_calc((const uint8_t *)rec, JOURNAL_REC_PAYLOAD_SIZE);

    uint32_t off = CFG_JOURNAL_OFFSET + g_journal_offset;
    /* 先编程载荷（不含 crc32），crc32 最后编程作为提交标记 */
    if (cfg_flash_program(off, (const uint8_t *)rec, JOURNAL_REC_PAYLOAD_SIZE) != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }
    if (cfg_flash_program(off + JOURNAL_REC_PAYLOAD_SIZE, (const uint8_t *)&rec->crc32, sizeof(uint32_t)) != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }

    g_journal_offset += JOURNAL_REC_STRIDE;
    g_journal_seq = rec->seq;
    return FLASH_OK;
}

/************************ 压缩与加载 ************************/
/* 压缩：RAM 镜像整扇区重写（调用方需持锁或处于单线程初始化期） */
static flash_status cfg_compact(void)
{
    block_manager_update_crc(&g_block_mgr);

    cfg_head_t head;
    head.magic = CFG_HEAD_MAGIC;
    head.version = CFG_HEAD_VERSION;
    head.reserved = 0;
    head.image_crc32 = crc32_calc2((const uint8_t *)&g_block_mgr, (uint32_t)sizeof(g_block_mgr),
                                   (const uint8_t *)g_block_data, (uint32_t)sizeof(g_block_data));
    head.head_crc32 = 0;
    head.head_crc32 = crc32_calc((const uint8_t *)&head, offsetof(cfg_head_t, head_crc32));

    if (cfg_flash_erase_sector11() != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }
    if (cfg_flash_program(CFG_IMAGE_OFFSET, (const uint8_t *)&g_block_mgr, (uint32_t)sizeof(g_block_mgr)) != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }
    if (cfg_flash_program(CFG_IMAGE_OFFSET + (uint32_t)sizeof(g_block_mgr), (const uint8_t *)g_block_data,
                          (uint32_t)sizeof(g_block_data)) != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }
    /* 头部最后编程（含 image_crc32），作为镜像有效标记 */
    if (cfg_flash_program(CFG_HEAD_OFFSET, (const uint8_t *)&head, sizeof(head)) != FLASH_OK) {
        return FLASH_ERROR_INVALID;
    }

    /* 回读校验 */
    if (memcmp((const void *)(CFG_FLASH_BASE + CFG_IMAGE_OFFSET), &g_block_mgr, sizeof(g_block_mgr)) != 0 ||
        memcmp((const void *)(CFG_FLASH_BASE + CFG_IMAGE_OFFSET + sizeof(g_block_mgr)), g_block_data, sizeof(g_block_data)) != 0 ||
        memcmp((const void *)(CFG_FLASH_BASE + CFG_HEAD_OFFSET), &head, sizeof(head)) != 0) {
        return FLASH_ERROR_INVALID;
    }

    g_journal_offset = 0;
    g_journal_seq = 0;
    return FLASH_OK;
}

/* 从 Section11 加载：头校验 → 镜像校验 → 日志回放 */
static flash_status cfg_load_from_internal(void)
{
    /* 布局自检：基础镜像必须完整落在日志区之前 */
    if (CFG_IMAGE_OFFSET + CFG_IMAGE_SIZE > CFG_JOURNAL_OFFSET) return FLASH_ERROR_INVALID;

    cfg_head_t head;
    cfg_flash_read(CFG_HEAD_OFFSET, &head, sizeof(head));
    if (head.magic != CFG_HEAD_MAGIC || head.version != CFG_HEAD_VERSION) {
        return FLASH_ERROR_NOT_FOUND;
    }
    if (head.head_crc32 != crc32_calc((const uint8_t *)&head, offsetof(cfg_head_t, head_crc32))) {
        return FLASH_ERROR_CRC;
    }

    cfg_flash_read(CFG_IMAGE_OFFSET, &g_block_mgr, sizeof(g_block_mgr));
    cfg_flash_read(CFG_IMAGE_OFFSET + (uint32_t)sizeof(g_block_mgr), g_block_data, sizeof(g_block_data));
    if (head.image_crc32 != crc32_calc2((const uint8_t *)&g_block_mgr, (uint32_t)sizeof(g_block_mgr),
                                        (const uint8_t *)g_block_data, (uint32_t)sizeof(g_block_data))) {
        return FLASH_ERROR_CRC;
    }
    if (!block_manager_crc_ok(&g_block_mgr)) return FLASH_ERROR_CRC;
    if (g_block_mgr.used_block_num > BLOCK_NUM_TOTAL) return FLASH_ERROR_INVALID;

    journal_replay();
    return FLASH_OK;
}

/* 从旧 FRAM 布局导入存量配置（读入 g_block_mgr/g_block_data，不落盘） */
static flash_status cfg_import_from_fram(void)
{
    flash_status ret = flash_external_read(FRAM_MGR_ADDR, (uint8_t *)&g_block_mgr, sizeof(g_block_mgr));
    if (ret != FLASH_OK) return FLASH_ERROR_INVALID;
    if (!block_manager_crc_ok(&g_block_mgr)) return FLASH_ERROR_CRC;
    if (g_block_mgr.used_block_num > BLOCK_NUM_TOTAL) return FLASH_ERROR_INVALID;

    uint16_t used_cnt = 0;
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (block_bitmap_is_used(&g_block_mgr, i)) {
            if (g_block_mgr.block_index[i].type == BLOCK_TYPE_NONE) return FLASH_ERROR_INVALID;
            ret = flash_external_read(FRAM_DATA_ADDR + (uint32_t)i * BLOCK_SIZE_BYTES,
                                      g_block_data[i], BLOCK_SIZE_BYTES);
            if (ret != FLASH_OK) return FLASH_ERROR_INVALID;
            used_cnt++;
        } else {
            memset(g_block_data[i], 0xFF, BLOCK_SIZE_BYTES);
        }
    }
    if (used_cnt != g_block_mgr.used_block_num) return FLASH_ERROR_INVALID;

    /* 块编号字段统一重建，保证自洽 */
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        g_block_mgr.block_index[i].block_num = i;
    }
    return FLASH_OK;
}

/* 上电日志占用达阈值则压缩（调用方需持锁或处于单线程初始化期） */
static void journal_compact_if_needed(void)
{
    if (g_journal_offset * 100u >= CFG_JOURNAL_SIZE * (uint32_t)CFG_COMPACT_THRESHOLD_PCT) {
        cfg_compact();
    }
}

/************************ PSK RTC 备份寄存器兜底 ************************/
static void psk_backup_unlock(void)
{
    __HAL_RCC_PWR_CLK_ENABLE();
    __HAL_RCC_RTC_ENABLE();
    HAL_PWR_EnableBkUpAccess();
}

/* 保存 AUTH_SECRET 块（取块数据前 PSK_DATA_MAX 字节，其余为 0xFF 填充，恢复等价） */
static bool psk_backup_save(const block_index_item_t *item, const uint8_t *data)
{
    if (item == NULL || data == NULL) return false;

    uint8_t buf[PSK_BKP_BUF_SIZE];
    memset(buf, 0, sizeof(buf));
    uint32_t meta = (uint32_t)item->block_num
                  | ((uint32_t)item->channel << 16)
                  | ((uint32_t)PSK_DATA_MAX << 24);
    buf[0] = (uint8_t)(meta & 0xFF);
    buf[1] = (uint8_t)((meta >> 8) & 0xFF);
    buf[2] = (uint8_t)((meta >> 16) & 0xFF);
    buf[3] = (uint8_t)((meta >> 24) & 0xFF);
    memcpy(&buf[4], item->id, sizeof(item->id));
    memcpy(&buf[16], data, PSK_DATA_MAX);
    uint32_t crc = crc32_calc(buf, sizeof(buf));

    psk_backup_unlock();
    __IO uint32_t *bkp = &RTC->BKP0R;
    bkp[PSK_BKP_REG_FIRST] = PSK_BKP_MAGIC;                     /* DR5 */
    bkp[PSK_BKP_REG_FIRST + 1] = crc;                           /* DR6 */
    for (uint32_t i = 0; i < PSK_BKP_BUF_SIZE / 4u; i++) {      /* DR7..DR19 */
        uint32_t w = (uint32_t)buf[4 * i]
                   | ((uint32_t)buf[4 * i + 1] << 8)
                   | ((uint32_t)buf[4 * i + 2] << 16)
                   | ((uint32_t)buf[4 * i + 3] << 24);
        bkp[PSK_BKP_REG_FIRST + 2 + i] = w;
    }
    return true;
}

/* 读取 AUTH_SECRET 备份（id/channel/数据；block_num 仅供参考，恢复时重新分配） */
static bool psk_backup_load(block_index_item_t *item, uint8_t *data, uint8_t *size)
{
    psk_backup_unlock();
    __IO uint32_t *bkp = &RTC->BKP0R;
    if (bkp[PSK_BKP_REG_FIRST] != PSK_BKP_MAGIC) return false;

    uint8_t buf[PSK_BKP_BUF_SIZE];
    memset(buf, 0, sizeof(buf));
    for (uint32_t i = 0; i < PSK_BKP_BUF_SIZE / 4u; i++) {
        uint32_t w = bkp[PSK_BKP_REG_FIRST + 2 + i];
        buf[4 * i]      = (uint8_t)(w & 0xFF);
        buf[4 * i + 1]  = (uint8_t)((w >> 8) & 0xFF);
        buf[4 * i + 2]  = (uint8_t)((w >> 16) & 0xFF);
        buf[4 * i + 3]  = (uint8_t)((w >> 24) & 0xFF);
    }
    if (crc32_calc(buf, sizeof(buf)) != bkp[PSK_BKP_REG_FIRST + 1]) return false;

    uint32_t meta = (uint32_t)buf[0]
                  | ((uint32_t)buf[1] << 8)
                  | ((uint32_t)buf[2] << 16)
                  | ((uint32_t)buf[3] << 24);
    uint32_t data_size = (meta >> 24) & 0xFF;
    if (data_size == 0 || data_size > PSK_DATA_MAX) return false;

    memset(item, 0, sizeof(*item));
    item->block_num = (uint16_t)(meta & 0xFFFF);
    item->channel = (uint8_t)((meta >> 16) & 0xFF);
    item->type = BLOCK_TYPE_AUTH_SECRET;
    memcpy(item->id, &buf[4], sizeof(item->id));
    memcpy(data, &buf[16], data_size);
    if (size != NULL) *size = (uint8_t)data_size;
    return true;
}

static void psk_backup_clear(void)
{
    psk_backup_unlock();
    __IO uint32_t *bkp = &RTC->BKP0R;
    bkp[PSK_BKP_REG_FIRST] = 0;         /* 失效 magic */
    bkp[PSK_BKP_REG_FIRST + 1] = 0;
}

/* 从镜像中找到 AUTH_SECRET 块并备份到 RTC（FRAM 导入成功后调用） */
static void psk_backup_save_from_image(void)
{
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (block_bitmap_is_used(&g_block_mgr, i) &&
            g_block_mgr.block_index[i].type == BLOCK_TYPE_AUTH_SECRET) {
            psk_backup_save(&g_block_mgr.block_index[i], g_block_data[i]);
            break;
        }
    }
}

/* 镜像损坏且 FRAM 导入失败时，从 RTC 备份恢复 AUTH_SECRET（需在 g_mgr_inited 置位后调用） */
static void psk_backup_restore(void)
{
    block_index_item_t item;
    uint8_t data[PSK_DATA_MAX];
    uint8_t size = 0;

    if (!psk_backup_load(&item, data, &size)) return;

    uint16_t block_num = block_alloc(BLOCK_TYPE_AUTH_SECRET, item.id, item.channel, -1);
    if (block_num == 0xFFFF) return;
    block_write(block_num, data, size);
}

/************************ 初始化 ************************/
int flash_block_manager_init(void)
{
    if (g_mgr_inited) return 0;

    /* 布局自检：基础镜像必须完整落在日志区之前 */
    if (CFG_IMAGE_OFFSET + CFG_IMAGE_SIZE > CFG_JOURNAL_OFFSET) return -1;

    rt_mutex_init(&g_lock, "cfgblk", RT_IPC_FLAG_PRIO);

    bool loaded = false;

    /* 1) 尝试从 Section11 加载（头有效→镜像校验→日志回放） */
    flash_status load_ret = cfg_load_from_internal();
    if (load_ret == FLASH_OK) {
        rt_kprintf("cfg: loaded from flash image (used=%d/%d)\r\n", g_block_mgr.used_block_num, BLOCK_NUM_TOTAL);
        loaded = true;
    } else {
        rt_kprintf("cfg: flash image load failed, status=%d (%d=not_found/erased, %d=crc_error)\r\n",
                   load_ret, FLASH_ERROR_NOT_FOUND, FLASH_ERROR_CRC);
    }

    /* 2) 加载失败 → 自动从旧 FRAM 布局导入存量配置并压缩落盘
     *    FRAM 后端可能与本文件同为 INIT_COMPONENT_EXPORT，链接顺序不保证；
     *    导入前显式初始化（FRAM_Init 幂等），避免 spiFram 为空时调用 SPI。 */
    if (!loaded) {
        if (flash_init() != 0) {
            rt_kprintf("FRAM init failed, skip legacy config import\r\n");
        } else if (cfg_import_from_fram() == FLASH_OK) {
            if (cfg_compact() == FLASH_OK) {
                rt_kprintf("cfg: imported legacy config from FRAM\r\n");
                psk_backup_save_from_image();   /* AUTH_SECRET 备份到 RTC 兜底 */
                loaded = true;
            }
        }
    }

    /* 3) 仍失败 → 空配置初始化 */
    if (!loaded) {
        rt_kprintf("cfg: empty config init (no image, no FRAM backup)\r\n");
        block_manager_init_empty(&g_block_mgr);
        memset(g_block_data, 0xFF, sizeof(g_block_data));
        if (cfg_compact() != FLASH_OK) return -1;
    }

    g_mgr_inited = true;

    /* 4) 空配置启动时尝试从 RTC 备份恢复 AUTH_SECRET */
    if (!loaded) {
        psk_backup_restore();
    }

    journal_compact_if_needed();
    return 0;
}

/************************ 核心接口 ************************/
/* 恢复出厂（擦除重建空配置，同时清除 PSK 备份） */
flash_status flash_block_reset(void)
{
    if (rt_mutex_take(&g_lock, RT_WAITING_FOREVER) != RT_EOK) return FLASH_ERROR_INVALID;

    block_manager_init_empty(&g_block_mgr);
    memset(g_block_data, 0xFF, sizeof(g_block_data));
    flash_status ret = cfg_compact();
    psk_backup_clear();

    rt_mutex_release(&g_lock);
    return ret;
}

/* 分配块（指定类型、节点ID、序号）。返回值：成功=块号，失败=0xFFFF */
uint16_t block_alloc(block_type_t type, const uint8_t *id, uint8_t channel, int16_t specific_block_index)
{
    if (!g_mgr_inited || type == BLOCK_TYPE_NONE || id == NULL) {
        return 0xFFFF;
    }
    if (rt_mutex_take(&g_lock, RT_WAITING_FOREVER) != RT_EOK) return 0xFFFF;

    uint16_t chosen = 0xFFFF;
    if (specific_block_index != -1) {
        /* 分配指定块号（越界或已占用视为失败） */
        if (specific_block_index >= 0 && specific_block_index < BLOCK_NUM_TOTAL &&
            !block_bitmap_is_used(&g_block_mgr, (uint16_t)specific_block_index)) {
            chosen = (uint16_t)specific_block_index;
        }
    } else if (g_block_mgr.used_block_num < BLOCK_NUM_TOTAL) {
        /* 遍历位图找空闲块 */
        for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
            if (!block_bitmap_is_used(&g_block_mgr, i)) {
                chosen = i;
                break;
            }
        }
    }

    if (chosen != 0xFFFF) {
        journal_rec_t rec;
        memset(&rec, 0, sizeof(rec));
        rec.op = JOURNAL_OP_ALLOC;
        rec.item.block_num = chosen;
        rec.item.type = type;
        memcpy(rec.item.id, id, sizeof(rec.item.id));
        rec.item.channel = channel;
        /* 先追加日志，成功后再更新 RAM 镜像 */
        if (journal_append_rec(&rec) == FLASH_OK) {
            journal_apply(&rec);
        } else {
            chosen = 0xFFFF;
        }
    }

    rt_mutex_release(&g_lock);
    return chosen;
}

/* 释放块（按块号） */
flash_status block_free(uint16_t block_num)
{
    if (!g_mgr_inited || block_num >= BLOCK_NUM_TOTAL) {
        return FLASH_ERROR_PARAM;
    }
    if (rt_mutex_take(&g_lock, RT_WAITING_FOREVER) != RT_EOK) return FLASH_ERROR_INVALID;

    flash_status ret = FLASH_OK;
    if (!block_bitmap_is_used(&g_block_mgr, block_num)) {
        ret = FLASH_ERROR_NOT_FOUND;
    } else {
        journal_rec_t rec;
        memset(&rec, 0, sizeof(rec));
        rec.op = JOURNAL_OP_DELETE;
        rec.item = g_block_mgr.block_index[block_num];
        rec.item.block_num = block_num;
        if (journal_append_rec(&rec) == FLASH_OK) {
            journal_apply(&rec);
        } else {
            ret = FLASH_ERROR_INVALID;
        }
    }

    rt_mutex_release(&g_lock);
    return ret;
}

/* 写入块数据（按块号，data_size 字节 + 0xFF 填满 96B，与旧擦后写行为一致） */
flash_status block_write(uint16_t block_num, const void *data, uint8_t data_size)
{
    if (!g_mgr_inited || block_num >= BLOCK_NUM_TOTAL || data == NULL || data_size > BLOCK_SIZE_BYTES) {
        return FLASH_ERROR_PARAM;
    }
    if (rt_mutex_take(&g_lock, RT_WAITING_FOREVER) != RT_EOK) return FLASH_ERROR_INVALID;

    flash_status ret = FLASH_OK;
    journal_rec_t rec;
    memset(&rec, 0, sizeof(rec));
    rec.op = JOURNAL_OP_WRITE;
    rec.item = g_block_mgr.block_index[block_num];
    rec.item.block_num = block_num;
    memset(rec.data, 0xFF, BLOCK_SIZE_BYTES);
    memcpy(rec.data, data, data_size);
    if (journal_append_rec(&rec) == FLASH_OK) {
        journal_apply(&rec);
    } else {
        ret = FLASH_ERROR_INVALID;
    }

    rt_mutex_release(&g_lock);
    return ret;
}

/* 读取块数据（按块号，RAM 镜像直读） */
flash_status block_read(uint16_t block_num, void *data, uint8_t data_size)
{
    if (!g_mgr_inited || block_num >= BLOCK_NUM_TOTAL || data == NULL || data_size > BLOCK_SIZE_BYTES) {
        return FLASH_ERROR_INVALID;
    }
    memcpy(data, g_block_data[block_num], data_size);
    return FLASH_OK;
}

/* 查找块号。返回值：成功=块号，失败=0xFFFF */
uint16_t block_find(block_type_t type, const uint8_t *id, uint8_t channel)
{
    if (!g_mgr_inited || type == BLOCK_TYPE_NONE || id == NULL) {
        return 0xFFFF;
    }

    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (g_block_mgr.block_index[i].type == type &&
            memcmp(g_block_mgr.block_index[i].id, id, sizeof(g_block_mgr.block_index[i].id)) == 0 &&
            g_block_mgr.block_index[i].channel == channel) {
            return i;
        }
    }

    return 0xFFFF;
}

uint16_t block_find_by_type(block_type_t type, uint16_t occurrence)
{
    if (!g_mgr_inited || type == BLOCK_TYPE_NONE) {
        return 0xFFFF;
    }
    uint16_t count = 0;

    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (g_block_mgr.block_index[i].type == type) {
            count++;
            if (count == occurrence) {
                return i;
            }
        }
    }
    return 0xFFFF;
}

/* 返回值：成功=删除块数，失败=0xFFFF */
uint16_t block_delete_by_type_and_id(block_type_t type, const uint8_t *id)
{
    if (!g_mgr_inited || type == BLOCK_TYPE_NONE || id == NULL) {
        return 0xFFFF;
    }
    uint16_t found_block_size = 0;
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (g_block_mgr.block_index[i].type == type &&
            memcmp(g_block_mgr.block_index[i].id, id, sizeof(g_block_mgr.block_index[i].id)) == 0) {
            found_block_size++;
            block_free(i);
        }
    }
    return found_block_size;
}

/* 返回值：成功=块数，失败=0xFFFF */
uint16_t block_size_by_type(block_type_t type)
{
    if (!g_mgr_inited || type == BLOCK_TYPE_NONE) {
        return 0xFFFF;
    }
    uint16_t size = 0;
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (g_block_mgr.block_index[i].type == type) {
            size++;
        }
    }
    return size;
}

/* 获取块使用状态 */
void block_print_status(uint16_t *used, uint16_t *total, bool print_detail)
{
    if (used != NULL) *used = g_block_mgr.used_block_num;
    if (total != NULL) *total = BLOCK_NUM_TOTAL;
    if (!print_detail) {
        return;
    }
    for (uint16_t i = 0; i < BLOCK_NUM_TOTAL; i++) {
        if (g_block_mgr.block_index[i].type != BLOCK_TYPE_NONE) {
            rt_kprintf("Block %d: Type=%d, ID=%.11s, Channel=%d\n", i, g_block_mgr.block_index[i].type,
                       g_block_mgr.block_index[i].id, g_block_mgr.block_index[i].channel);
        }
    }
}

flash_status read_block_item_by_block_num(uint16_t block_num, block_index_item_t *item)
{
    if (!g_mgr_inited || block_num >= BLOCK_NUM_TOTAL || item == NULL) {
        return FLASH_ERROR_PARAM;
    }
    *item = g_block_mgr.block_index[block_num];
    return FLASH_OK;
}

INIT_COMPONENT_EXPORT(flash_block_manager_init);
