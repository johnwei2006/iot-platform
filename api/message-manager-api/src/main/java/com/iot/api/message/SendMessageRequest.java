package com.iot.api.message;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 统一发消息请求。各业务模块通过 Feign 或 REST 调用。 */
@Data
public class SendMessageRequest {
    private String productCode;
    private String bizType;
    private String bizId;
    private String title;
    private String content;
    private String templateCode;
    private Map<String, Object> templateParams;
    /** 渠道编码列表，支持同时指定多个，如 ["WEB","WECHAT_MP","DINGTALK"]。 */
    private List<String> channels;
    private List<Receiver> receivers;
    /** 为空表示立即发送；非空表示定时发送。 */
    private LocalDateTime sendTime;
    /** 业务幂等键，建议 productCode + bizType + bizId 组合。 */
    private String idempotencyKey;
    /** 数据权限归属机构；为空时由调用方身份推导。 */
    private String orgCode;
    /** 内部调用方标识，仅用于审计。 */
    private String creator;
}
