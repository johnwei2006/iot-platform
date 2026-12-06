/*
 * Copyright (c) 2020-2021, Kebai Development Team
 * Describe:  FM25V01 传感器数据环形缓存（独占 16KB 全片，见 fm25_sensor_cache.h 布局说明）
 * License-Identifier: KB_Base_RTT
 */
#include "fm25_sensor_cache.h"
#include "fm25_flash.h"
#include <string.h>

/* 头部 RAM 镜像（序列化时按小端逐字节写入，11 字节有效 + 5 字节填充） */
typedef struct
{
    uint16_t    magic;
    uint8_t     version;
    uint16_t    write_index;
    uint16_t    read_index;
    uint16_t    count;
    uint8_t     crc8;
} fm25_cache_header_t;  /* 11 bytes */

static struct rt_mutex  g_sensor_cache_mutex;
static fm25_cache_header_t  g_header;
static rt_bool_t        g_cache_ready = RT_FALSE;

/* ==================== 内部工具 ==================== */

/* CRC8-ATM（poly 0x07，初值 0x00） */
static uint8_t cache_crc8(const uint8_t *data, uint32_t len)
{
    uint8_t crc = 0x00;
    for (uint32_t i = 0; i < len; i++)
    {
        crc ^= data[i];
        for (uint8_t bit = 0; bit < 8; bit++)
        {
            crc = (crc & 0x80u) ? (uint8_t)((crc << 1) ^ 0x07u) : (uint8_t)(crc << 1);
        }
    }
    return crc;
}

/* 头部 -> 16 字节 FRAM 镜像（小端） */
static void header_serialize(const fm25_cache_header_t *h, uint8_t buf[FM25_SENSOR_CACHE_HEADER_SIZE])
{
    rt_memset(buf, 0, FM25_SENSOR_CACHE_HEADER_SIZE);
    buf[0] = (uint8_t)(h->magic & 0xFFu);
    buf[1] = (uint8_t)((h->magic >> 8) & 0xFFu);
    buf[2] = h->version;
    buf[3] = (uint8_t)(h->write_index & 0xFFu);
    buf[4] = (uint8_t)((h->write_index >> 8) & 0xFFu);
    buf[5] = (uint8_t)(h->read_index & 0xFFu);
    buf[6] = (uint8_t)((h->read_index >> 8) & 0xFFu);
    buf[7] = (uint8_t)(h->count & 0xFFu);
    buf[8] = (uint8_t)((h->count >> 8) & 0xFFu);
    buf[9] = h->crc8;
}

/* 16 字节 FRAM 镜像 -> 头部 */
static void header_deserialize(const uint8_t buf[FM25_SENSOR_CACHE_HEADER_SIZE], fm25_cache_header_t *h)
{
    h->magic       = (uint16_t)(buf[0] | ((uint16_t)buf[1] << 8));
    h->version     = buf[2];
    h->write_index = (uint16_t)(buf[3] | ((uint16_t)buf[4] << 8));
    h->read_index  = (uint16_t)(buf[5] | ((uint16_t)buf[6] << 8));
    h->count       = (uint16_t)(buf[7] | ((uint16_t)buf[8] << 8));
    h->crc8        = buf[9];
}

static uint8_t header_crc8(const fm25_cache_header_t *h)
{
    uint8_t raw[9];
    raw[0] = (uint8_t)(h->magic & 0xFFu);
    raw[1] = (uint8_t)((h->magic >> 8) & 0xFFu);
    raw[2] = h->version;
    raw[3] = (uint8_t)(h->write_index & 0xFFu);
    raw[4] = (uint8_t)((h->write_index >> 8) & 0xFFu);
    raw[5] = (uint8_t)(h->read_index & 0xFFu);
    raw[6] = (uint8_t)((h->read_index >> 8) & 0xFFu);
    raw[7] = (uint8_t)(h->count & 0xFFu);
    raw[8] = (uint8_t)((h->count >> 8) & 0xFFu);
    return cache_crc8(raw, sizeof(raw));
}

/* 把头部 RAM 镜像写回 FRAM（16B 一次事务，含填充） */
static flash_status header_flush(void)
{
    uint8_t buf[FM25_SENSOR_CACHE_HEADER_SIZE];
    g_header.crc8 = header_crc8(&g_header);
    header_serialize(&g_header, buf);
    return FRAM_Write(FM25_SENSOR_CACHE_HEADER_ADDR, buf, FM25_SENSOR_CACHE_HEADER_SIZE);
}

/* 记录槽地址 */
static uint32_t record_addr(uint16_t index)
{
    return FM25_SENSOR_CACHE_RECORD_AREA + (uint32_t)index * FM25_SENSOR_CACHE_RECORD_SIZE;
}

/* 记录 -> 16 字节 FRAM 镜像 */
static void record_serialize(const fm25_sensor_record_t *rec, uint8_t buf[FM25_SENSOR_CACHE_RECORD_SIZE])
{
    rt_memcpy(&buf[0], rec->node_id4, 4);
    buf[4] = rec->channel_hi;
    buf[5] = rec->channel;
    rt_memcpy(&buf[6], rec->time6, 6);
    rt_memcpy(&buf[12], rec->value_be, 4);
}

/* 16 字节 FRAM 镜像 -> 记录 */
static void record_deserialize(const uint8_t buf[FM25_SENSOR_CACHE_RECORD_SIZE], fm25_sensor_record_t *rec)
{
    rt_memcpy(rec->node_id4, &buf[0], 4);
    rec->channel_hi = buf[4];
    rec->channel    = buf[5];
    rt_memcpy(rec->time6, &buf[6], 6);
    rt_memcpy(rec->value_be, &buf[12], 4);
}

/* 头部字段合法性自检（防意外损坏导致越界访问） */
static rt_bool_t header_sane(const fm25_cache_header_t *h)
{
    return (h->magic == FM25_SENSOR_CACHE_MAGIC
            && h->version == FM25_SENSOR_CACHE_VERSION
            && h->write_index < FM25_SENSOR_CACHE_CAPACITY
            && h->read_index < FM25_SENSOR_CACHE_CAPACITY
            && h->count <= FM25_SENSOR_CACHE_CAPACITY);
}

/* ==================== 公开接口 ==================== */

void fm25_sensor_cache_format(void)
{
    rt_memset(&g_header, 0, sizeof(g_header));
    g_header.magic   = FM25_SENSOR_CACHE_MAGIC;
    g_header.version = FM25_SENSOR_CACHE_VERSION;
    header_flush();
}

int fm25_sensor_cache_init(void)
{
    if (rt_mutex_init(&g_sensor_cache_mutex, "sensor_cache_mutex", RT_IPC_FLAG_FIFO) != RT_EOK)
    {
        return -RT_ERROR;
    }

    uint8_t buf[FM25_SENSOR_CACHE_HEADER_SIZE];
    if (FRAM_Read(FM25_SENSOR_CACHE_HEADER_ADDR, buf, FM25_SENSOR_CACHE_HEADER_SIZE) != FLASH_OK)
    {
        rt_kprintf("fm25_sensor_cache: read header failed\n");
        return -RT_ERROR;
    }
    header_deserialize(buf, &g_header);

    if (g_header.crc8 != header_crc8(&g_header) || !header_sane(&g_header))
    {
        rt_kprintf("fm25_sensor_cache: header invalid, format\n");
        fm25_sensor_cache_format();
    }

    g_cache_ready = RT_TRUE;
    rt_kprintf("fm25_sensor_cache: ready, count=%d write=%d read=%d\n",
               g_header.count, g_header.write_index, g_header.read_index);
    return RT_EOK;
}

rt_err_t fm25_sensor_cache_put(const uint8_t node_id4[4], uint8_t channel,
                               const uint8_t time6[6], const uint8_t value_be[4])
{
    if (!g_cache_ready || node_id4 == RT_NULL || time6 == RT_NULL || value_be == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_cache_mutex, RT_WAITING_FOREVER);

    /* 1. 组记录并写入当前槽位（单次 SPI 事务；掉电时头部未推进，残缺槽位不在读取窗口内） */
    fm25_sensor_record_t rec = {0};
    rt_memcpy(rec.node_id4, node_id4, 4);
    rec.channel_hi = 0;
    rec.channel    = channel;
    rt_memcpy(rec.time6, time6, 6);
    rt_memcpy(rec.value_be, value_be, 4);

    uint8_t buf[FM25_SENSOR_CACHE_RECORD_SIZE];
    record_serialize(&rec, buf);
    flash_status st = FRAM_Write(record_addr(g_header.write_index), buf, FM25_SENSOR_CACHE_RECORD_SIZE);
    if (st != FLASH_OK)
    {
        rt_mutex_release(&g_sensor_cache_mutex);
        rt_kprintf("fm25_sensor_cache: write record failed, slot %d\n", g_header.write_index);
        return -RT_ERROR;
    }

    /* 2. 记录写成功后再推进头部；满载覆盖最旧（read_index 同步前移） */
    if (g_header.count >= FM25_SENSOR_CACHE_CAPACITY)
    {
        g_header.read_index = (uint16_t)((g_header.read_index + 1u) % FM25_SENSOR_CACHE_CAPACITY);
    }
    else
    {
        g_header.count++;
    }
    g_header.write_index = (uint16_t)((g_header.write_index + 1u) % FM25_SENSOR_CACHE_CAPACITY);

    st = header_flush();
    rt_mutex_release(&g_sensor_cache_mutex);
    if (st != FLASH_OK)
    {
        rt_kprintf("fm25_sensor_cache: flush header failed\n");
        return -RT_ERROR;
    }
    return RT_EOK;
}

rt_err_t fm25_sensor_cache_read_oldest(fm25_sensor_record_t *out)
{
    if (!g_cache_ready || out == RT_NULL)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_cache_mutex, RT_WAITING_FOREVER);

    if (g_header.count == 0)
    {
        rt_mutex_release(&g_sensor_cache_mutex);
        return RT_ERROR;
    }

    uint8_t buf[FM25_SENSOR_CACHE_RECORD_SIZE];
    flash_status st = FRAM_Read(record_addr(g_header.read_index), buf, FM25_SENSOR_CACHE_RECORD_SIZE);
    if (st != FLASH_OK)
    {
        rt_mutex_release(&g_sensor_cache_mutex);
        return -RT_ERROR;
    }
    record_deserialize(buf, out);

    rt_mutex_release(&g_sensor_cache_mutex);
    return RT_EOK;
}

rt_err_t fm25_sensor_cache_consume(void)
{
    if (!g_cache_ready)
        return -RT_EINVAL;

    rt_mutex_take(&g_sensor_cache_mutex, RT_WAITING_FOREVER);

    if (g_header.count == 0)
    {
        rt_mutex_release(&g_sensor_cache_mutex);
        return RT_ERROR;
    }

    g_header.read_index = (uint16_t)((g_header.read_index + 1u) % FM25_SENSOR_CACHE_CAPACITY);
    g_header.count--;
    flash_status st = header_flush();

    rt_mutex_release(&g_sensor_cache_mutex);
    if (st != FLASH_OK)
    {
        rt_kprintf("fm25_sensor_cache: consume flush header failed\n");
        return -RT_ERROR;
    }
    return RT_EOK;
}

uint16_t fm25_sensor_cache_count(void)
{
    return g_cache_ready ? g_header.count : 0;
}

uint16_t fm25_sensor_cache_capacity(void)
{
    return FM25_SENSOR_CACHE_CAPACITY;
}

/* 依赖 flash_init（abstract_flash_external.c，INIT_COMPONENT_EXPORT）先行完成，
 * 顺序由 uvprojx 组内文件序保证：fm25_sensor_cache.c 排在 fm25_flash.c 之后。 */
INIT_COMPONENT_EXPORT(fm25_sensor_cache_init);
