#ifndef SERVICE_SENSOR_CACHE_REPORT_H_
#define SERVICE_SENSOR_CACHE_REPORT_H_

#include <rtthread.h>

/*
 * FM25 传感器缓存补传服务：
 *   上报失败（TTL 过期/断网清空）的 0x18 数据由 transport_message_cache 回存缓存；
 *   本服务在网关认证成功（0x6A）或周期兜底时启动补传轮次，
 *   逐条 read_oldest → 反查完整 node_id → 构造带 sensor_cache_replay 标记的
 *   单条目 0x18 消息上行 → 平台 ACK（handler_deal_ack_message）确认后 consume。
 */

/** 补传服务启动：创建通知信号量与补传线程（INIT_APP_EXPORT 自动调用） */
int service_sensor_cache_report_start(void);

/** 通知补传线程有缓存数据待补传（认证成功时调用；60s 周期兜底） */
void service_sensor_cache_report_notify(void);

#endif /*SERVICE_SENSOR_CACHE_REPORT_H_*/
