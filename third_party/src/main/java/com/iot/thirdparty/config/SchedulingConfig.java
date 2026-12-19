package com.iot.thirdparty.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 启用定时任务（心跳 / 连接兜底 / M2 REST 拉取）。 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
