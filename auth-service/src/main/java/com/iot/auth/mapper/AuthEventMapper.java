package com.iot.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.iot.auth.audit.AuthEvent;

/** 认证审计事件写入 Mapper（append-only）。 */
public interface AuthEventMapper extends BaseMapper<AuthEvent> {
}
