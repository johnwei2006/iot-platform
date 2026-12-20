package com.iot.messagemanager.channel;

import com.iot.messagemanager.model.MsgDelivery;
import com.iot.messagemanager.model.MsgMessage;
import com.iot.messagemanager.model.MsgReceiver;
import lombok.Data;

import java.util.Map;

/** 渠道投递上下文。 */
@Data
public class DeliveryContext {
    private MsgMessage message;
    private MsgReceiver receiver;
    private MsgDelivery delivery;
    private String content;
    private Map<String, Object> params;
    private String templateId;
    /** 模板 param_schema JSON，用于渲染 url / page / titlePrefix。 */
    private String templateSchema;
}
