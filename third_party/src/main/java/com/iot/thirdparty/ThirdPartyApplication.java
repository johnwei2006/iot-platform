package com.iot.thirdparty;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * 第三方厂商设备对接服务（9004）：
 * 订阅厂商 MQTT / 拉取厂商 REST（M2）/ 接收回调（M2），经映射转换后
 * 以统一契约发布到 RabbitMQ third.uplink，由 platform_java 统一入库。
 */
@SpringBootApplication
public class ThirdPartyApplication {

    /** 厂商 REST 统一客户端：短连接超时，避免单个厂商拖垮轮询线程。 */
    @Bean
    public RestTemplate vendorRestTemplate(RestTemplateBuilder builder) {
        return builder.setConnectTimeout(Duration.ofSeconds(5))
                .setReadTimeout(Duration.ofSeconds(10))
                .build();
    }

    public static void main(String[] args) {
        SpringApplication.run(ThirdPartyApplication.class, args);
    }
}
