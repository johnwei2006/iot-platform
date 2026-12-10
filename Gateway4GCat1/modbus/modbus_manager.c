#include "modbus_manager.h"
#include <rtthread.h>
#include "rs485.h"
#include "modbus_parser.h"
#include <string.h>
#include <ctype.h>
#include <crc16.h>
#include "../utils/byte_utils.h"

static rt_mutex_t rs485_mutex       = RT_NULL;
static rt_sem_t   rs485_reply_sem   = RT_NULL;
static modbus_response_message_t    modbus_response_message;
static int       modbus_parse_result = 0;

void modbus_message_init(void)
{   
    //rt_memset(&modbus_request_message, 0, sizeof(modbus_request_message_t));
    rt_memset(&modbus_response_message, 0, sizeof(modbus_response_message_t)); 
    memset(modbus_response_message.value, 0, sizeof(modbus_response_message.value));
}

int modbus_manager_init(void){
    // 创建互斥锁（用于保护 RS485 总线访问）
    rs485_mutex = rt_mutex_create("rs485_mutex", RT_IPC_FLAG_FIFO);
    if (rs485_mutex == RT_NULL)
    {
        rt_kprintf("RS485 mutex create failed!\n");
        return -RT_ERROR;
    }

    // 创建信号量（用于等待 RS485 回复）
    rs485_reply_sem = rt_sem_create("rs485_reply_sem", 0, RT_IPC_FLAG_FIFO);
    if (rs485_reply_sem == RT_NULL)
    {
        rt_kprintf("RS485 reply semaphore create failed!\n");
			  rt_mutex_delete(rs485_mutex); // 回滚创建失败的锁
        rs485_mutex = RT_NULL;
        return -RT_ERROR;
    }
		modbus_message_init();
    return RT_EOK;
}
/**
 * @brief 公共发送/重试/响应拷贝流程（内部持有 rs485_mutex，保证总线串行访问）
 *
 * 响应拷贝必须在释放互斥锁之前完成：RX 回调（rs485_response_callback）与
 * 请求线程共享静态 modbus_response_message，拷贝前置可避免回调覆盖竞态（C3）。
 */
static rt_err_t modbus_send_with_retry(uint8_t *tx_buf, uint16_t tx_len,
                                       modbus_response_message_t *response_message)
{
    rt_err_t ret = RT_EOK;
    rt_err_t mutex_ret = RT_EOK;
    int retry = 0;

    ret = rt_mutex_take(rs485_mutex, RT_WAITING_FOREVER);
    if (ret != RT_EOK)
    {
        rt_kprintf("modbus_request: modbus_mutex_take failed!\n");
        return -RT_ERROR;
    }

    /* 清空残留信号量：总线上其它主机/杂散帧触发的无人认领 sem_release 会累积计数，
     * 不清空会让本请求第一次 sem_take 立刻取到过期的解析结果 */
    while (rt_sem_trytake(rs485_reply_sem) == RT_EOK) { }

    for (retry = 0; retry < MODBUS_MAX_RETRY; retry++)
    {
        ret = rs485_send(tx_buf, tx_len);
        if (ret <= 2)
        {
            rt_kprintf("modbus_request: modbus_send failed!\n");
            rt_mutex_release(rs485_mutex);
            return -RT_ERROR;
        }

        rt_thread_mdelay(MODBUS_TURNAROUND_DELAY_MS);

        /* 等待并校验响应：总线上可能存在其它主机（旁听到杂散请求/别的从机响应），
         * 解析成功但从机地址/功能码与请求不符的帧直接忽略，继续等待本机响应 */
        int matched = 0;
        while (1)
        {
            ret = rt_sem_take(rs485_reply_sem, MODBUS_RESP_TIMEOUT_MS);
            if (ret != RT_EOK)
            {
                break;  /* 本轮等待超时，转外层重发 */
            }
            if (modbus_parse_result == -6)
            {
                rt_kprintf("modbus_request: slave exception, fc=0x%02X, exc_code=%d\n",
                           modbus_response_message.function_code,
                           modbus_response_message.byte_number);
                rt_mutex_release(rs485_mutex);
                return MODBUS_ERR_EXCEPTION;
            }
            if (modbus_parse_result < 0)
            {
                /* 帧不完整/回声/杂散帧：不重发，继续等真正的响应 */
                continue;
            }
            if (modbus_response_message.slave_address != tx_buf[0] ||
                modbus_response_message.function_code != tx_buf[1])
            {
                rt_kprintf("modbus_request: response mismatch (addr=0x%02X fc=0x%02X), ignore\n",
                           modbus_response_message.slave_address,
                           modbus_response_message.function_code);
                continue;
            }
            matched = 1;
            break;
        }

        if (matched)
        {
            break;
        }

        rt_kprintf("modbus_request: retry %d/%d, no matched response!\n",
                   retry + 1, MODBUS_MAX_RETRY);
    }

    /* 响应拷贝置于 rt_mutex_release 之前（C3：关闭回调覆盖竞态窗口） */
    if (ret == RT_EOK)
    {
        response_message->slave_address = modbus_response_message.slave_address;
        response_message->function_code = modbus_response_message.function_code;
        response_message->byte_number   = modbus_response_message.byte_number;
        response_message->crc           = modbus_response_message.crc;

        if (modbus_response_message.value != NULL && modbus_response_message.byte_number > 0)
        {
            memcpy(response_message->value, modbus_response_message.value, modbus_response_message.byte_number);
        }
        else
        {
            memset(response_message->value, 0, sizeof(response_message->value));
        }
    }

    mutex_ret = rt_mutex_release(rs485_mutex);
    if (mutex_ret != RT_EOK)
    {
        rt_kprintf("modbus_request: release rs485_mutex failed(ret=%d)!\n", mutex_ret);
    }

    if (ret != RT_EOK)
    {
        rt_kprintf("modbus_request: all %d retries failed!\n", MODBUS_MAX_RETRY);
        return -RT_ERROR;
    }

    return RT_EOK;
}

rt_err_t modbus_request(uint8_t *data, uint16_t len, modbus_request_message_t *modbus_request_message, modbus_response_message_t *response_message){

    uint8_t tx_buf[32] = {0};
    uint16_t tx_len = 0;
    rt_err_t ret = RT_EOK;

    ret = hex_str_to_bytes(data, tx_buf, sizeof(tx_buf), &tx_len);
    if (ret != RT_EOK)
    {
        rt_kprintf("[RS485] send err: hex convert failed(ret=%d)\n", ret);
        return ret;
    }

    modbus_request_parse(tx_buf, tx_len, modbus_request_message);

    return modbus_send_with_retry(tx_buf, tx_len, response_message);
}

rt_err_t modbus_request_setting(uint8_t *data, uint16_t len, modbus_request_message_t *modbus_request_message, modbus_response_message_t *response_message){

    uint8_t tx_buf[32] = {0};
    uint16_t tx_len = 0;
    rt_err_t ret = RT_EOK;

    /* 1. hex 命令字符串转二进制 */
    ret = hex_str_to_bytes(data, tx_buf, sizeof(tx_buf), &tx_len);
    if (ret != RT_EOK)
    {
        rt_kprintf("[RS485] setting err: hex convert failed(ret=%d)\n", ret);
        return ret;
    }

    /* 2. 追加 CRC16（低字节在前），与原 SET 命令构造约定一致 */
    if (tx_len + 2 > sizeof(tx_buf))
    {
        rt_kprintf("[RS485] setting err: no room for crc, tx_len=%d\n", tx_len);
        return -RT_EINVAL;
    }
    uint16_t crc = crc16_cyc_cal(CRC16_INIT_VAL, tx_buf, tx_len);
    tx_buf[tx_len]     = (uint8_t)(crc & 0xFF);
    tx_buf[tx_len + 1] = (uint8_t)(crc >> 8);
    tx_len += 2;

    modbus_request_parse(tx_buf, tx_len, modbus_request_message);

    /* 3. 与 modbus_request 相同的加锁/重试/响应拷贝流程 */
    return modbus_send_with_retry(tx_buf, tx_len, response_message);
}


rt_err_t rs485_response_callback(uint8_t *data, uint16_t len){
    modbus_parse_result = modbus_response_parse(data, len, &modbus_response_message);
    if (modbus_parse_result < 0)
    {
        rt_kprintf("rs485_response_callback: parse failed, err=%d\n", modbus_parse_result);
    }
    return rt_sem_release(rs485_reply_sem);
};

INIT_COMPONENT_EXPORT(modbus_manager_init);