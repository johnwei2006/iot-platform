package com.iot.messagemanager;

import com.iot.api.auth.AuthFeignClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 统一消息管理服务：多渠道通知、定时推送、状态回执。 */
@SpringBootApplication
@EnableFeignClients(clients = AuthFeignClient.class)
@EnableScheduling
public class MessageManagerApplication {

    public static void main(String[] args) {
        SpringApplication.run(MessageManagerApplication.class, args);
    }

    /** 所有渠道共用的 HTTP 超时，避免供应商无响应时占住分发线程。 */
    @Bean
    public RestClientCustomizer messageRestClientCustomizer(
            @Value("${message.http.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${message.http.read-timeout-ms:5000}") int readTimeoutMs) {
        return builder -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(connectTimeoutMs);
            factory.setReadTimeout(readTimeoutMs);
            builder.requestFactory(factory);
        };
    }
}
