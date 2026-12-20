package com.iot.messagemanager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 渠道凭证：只从环境变量注入，不落库、不进代码。 */
@Data
@Component
@ConfigurationProperties(prefix = "message.channels")
public class ChannelProperties {

    private WechatMp wechatMp = new WechatMp();
    private MiniApp miniApp = new MiniApp();
    private Dingtalk dingtalk = new Dingtalk();
    private Sms sms = new Sms();
    private Phone phone = new Phone();

    @Data
    public static class WechatMp {
        private String appId;
        private String secret;
    }

    @Data
    public static class MiniApp {
        private String appId;
        private String secret;
    }

    @Data
    public static class Dingtalk {
        private String webhook;
        private String secret;
    }

    @Data
    public static class Sms {
        private String webhook;
        private String token;
        private String from;
    }

    @Data
    public static class Phone {
        private String webhook;
        private String token;
    }
}
