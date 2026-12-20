package com.iot.messagemanager.controller;

import com.iot.api.auth.ApiResponse;
import com.iot.api.message.MessageVO;
import com.iot.api.message.SendMessageRequest;
import com.iot.messagemanager.model.SysMessage;
import com.iot.messagemanager.security.MessageAdminScope;
import com.iot.messagemanager.service.MessageService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 用户侧统一消息接口。令牌校验由 JwtFilter 完成。 */
@RestController
@RequestMapping("/api/v1/messages")
public class MessageController {

    private final MessageService messageService;
    private final MessageAdminScope messageAdminScope;

    public MessageController(MessageService messageService, MessageAdminScope messageAdminScope) {
        this.messageService = messageService;
        this.messageAdminScope = messageAdminScope;
    }

    private boolean isSuperAdmin(HttpServletRequest request) {
        return messageAdminScope.isSuperAdmin(request);
    }

    @PostMapping
    public ApiResponse<MessageVO> create(@RequestBody SendMessageRequest request,
                                         @RequestAttribute("subject") String subject,
                                         @RequestAttribute(value = "org", required = false) String org) {
        return ApiResponse.success(messageService.create(request, subject, org));
    }

    @GetMapping
    public ApiResponse<List<MessageVO>> list(@RequestParam(required = false) String productCode,
                                             @RequestParam(required = false) String bizType,
                                             @RequestParam(required = false) String bizId,
                                             @RequestParam(required = false) String status,
                                             @RequestAttribute("subject") String subject,
                                             @RequestAttribute(value = "org", required = false) String org,
                                             HttpServletRequest request) {
        return ApiResponse.success(messageService.list(productCode, bizType, bizId, status,
                org, subject, isSuperAdmin(request)));
    }

    @GetMapping("/{id}")
    public ApiResponse<MessageVO> get(@PathVariable String id,
                                      @RequestAttribute("subject") String subject,
                                      @RequestAttribute(value = "org", required = false) String org,
                                      HttpServletRequest request) {
        return ApiResponse.success(messageService.get(id, subject, org, isSuperAdmin(request)));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<Void> cancel(@PathVariable String id,
                                    @RequestAttribute("subject") String subject,
                                    @RequestAttribute(value = "org", required = false) String org,
                                    HttpServletRequest request) {
        messageService.cancel(id, subject, org, isSuperAdmin(request));
        return ApiResponse.success(null);
    }

    @PostMapping("/{id}/retry")
    public ApiResponse<Void> retry(@PathVariable String id,
                                   @RequestAttribute("subject") String subject,
                                   @RequestAttribute(value = "org", required = false) String org,
                                   HttpServletRequest request) {
        messageService.retry(id, subject, org, isSuperAdmin(request));
        return ApiResponse.success(null);
    }

    @PostMapping("/deliveries/{deliveryId}/read")
    public ApiResponse<Void> markRead(@PathVariable String deliveryId,
                                      @RequestAttribute("subject") String subject,
                                      @RequestAttribute(value = "org", required = false) String org,
                                      HttpServletRequest request) {
        messageService.markRead(deliveryId, subject, org, isSuperAdmin(request));
        return ApiResponse.success(null);
    }

    @GetMapping("/inbox")
    public ApiResponse<List<SysMessage>> inbox(@RequestAttribute("subject") String subject,
                                               @RequestParam(required = false) String type,
                                               @RequestParam(required = false) Boolean unread) {
        return ApiResponse.success(messageService.inbox(subject, type, unread));
    }

    @PostMapping("/inbox/{id}/read")
    public ApiResponse<Void> markInboxRead(@PathVariable String id,
                                           @RequestAttribute("subject") String subject,
                                           @RequestAttribute(value = "org", required = false) String org,
                                           HttpServletRequest request) {
        messageService.markInboxRead(id, subject, org, isSuperAdmin(request));
        return ApiResponse.success(null);
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Long>> unreadCount(@RequestAttribute("subject") String subject) {
        return ApiResponse.success(Map.of("count", messageService.unreadCount(subject)));
    }
}
