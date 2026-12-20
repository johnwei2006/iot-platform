package com.iot.messagemanager.controller;

import com.iot.api.auth.ApiResponse;
import com.iot.api.message.MessageVO;
import com.iot.api.message.SendMessageRequest;
import com.iot.messagemanager.service.MessageService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 内部服务调用入口。HMAC 校验由 InternalAuthFilter 完成。 */
@RestController
@RequestMapping("/internal/messages")
public class InternalMessageController {

    private final MessageService messageService;

    public InternalMessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    @PostMapping
    public ApiResponse<MessageVO> send(@RequestBody SendMessageRequest request) {
        String creator = StringUtils.hasText(request.getCreator()) ? request.getCreator() : "internal";
        return ApiResponse.success(messageService.create(request, creator, request.getOrgCode()));
    }

    @GetMapping("/{id}")
    public ApiResponse<MessageVO> get(@PathVariable String id) {
        return ApiResponse.success(messageService.get(id));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Void> cancel(@PathVariable String id) {
        messageService.cancel(id);
        return ApiResponse.success(null);
    }
}
