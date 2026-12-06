#include "rtthread.h"
#include "sensor_read.h"

rt_err_t sensor_read_by_type(uint8_t sensor_type, uint8_t* target, uint8_t* source, uint8_t source_len)
{
    if(target == NULL || source == NULL || source_len < 1 || source_len > 4)
    {
        rt_kprintf("sensor_read_by_type: invalid parameters(source_len=%d)\n", source_len);
        return RT_EINVAL;
    }
    if(sensor_type == 0){

    } else if(sensor_type == 1){

    } else {
        /* 以 uint32_t 组合大端字节，避免 uint8_t |= 移位造成的整型提升溢出（UB）；
           结果按 4 字节大端写回 target[0..3]，字节数不足 4 时右对齐 */
        uint32_t value = 0;
        for(uint8_t i = 0; i < source_len; i++){
            value |= (uint32_t)source[i] << (8 * (source_len - 1 - i));
        }
        target[0] = (uint8_t)(value >> 24);
        target[1] = (uint8_t)(value >> 16);
        target[2] = (uint8_t)(value >> 8);
        target[3] = (uint8_t)(value);
    }
    return RT_EOK;
}
