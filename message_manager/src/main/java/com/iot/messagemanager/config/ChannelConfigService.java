package com.iot.messagemanager.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.messagemanager.mapper.MsgChannelConfigMapper;
import com.iot.messagemanager.model.MsgChannelConfig;
import org.springframework.stereotype.Component;

/** 渠道启用状态：以 msg_channel_config 为准，未配置视为禁用。 */
@Component
public class ChannelConfigService {

    private final MsgChannelConfigMapper configMapper;

    public ChannelConfigService(MsgChannelConfigMapper configMapper) {
        this.configMapper = configMapper;
    }

    public boolean isEnabled(String channel) {
        MsgChannelConfig config = configMapper.selectOne(Wrappers.<MsgChannelConfig>lambdaQuery()
                .eq(MsgChannelConfig::getChannel, channel)
                .eq(MsgChannelConfig::getEnabled, true)
                .last("LIMIT 1"));
        return config != null;
    }
}
