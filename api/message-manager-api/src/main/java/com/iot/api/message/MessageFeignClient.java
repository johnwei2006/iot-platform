package com.iot.api.message;

import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.InternalHmacRequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 业务模块调用消息管理的统一入口。
 * 走 /internal/**，由 InternalHmacRequestInterceptor 签名，服务端 InternalAuthFilter 校验。
 */
@FeignClient(name = "message-manager-internal",
        url = "${message.service.base-url:http://localhost:9005}",
        configuration = InternalHmacRequestInterceptor.class)
public interface MessageFeignClient {

    @PostMapping("/internal/messages")
    ApiResponse<MessageVO> send(@RequestBody SendMessageRequest request);

    @GetMapping("/internal/messages/{id}")
    ApiResponse<MessageVO> get(@PathVariable("id") String id);

    @PostMapping("/internal/messages/{id}/cancel")
    ApiResponse<Void> cancel(@PathVariable("id") String id);
}
