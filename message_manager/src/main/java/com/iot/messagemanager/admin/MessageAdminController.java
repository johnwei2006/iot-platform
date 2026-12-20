package com.iot.messagemanager.admin;

import com.iot.api.auth.ApiResponse;
import com.iot.messagemanager.security.MessageAdminScope;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** 平台超管专属：消息监控与消息统计。 */
@RestController
@RequestMapping("/api/v1/messages/admin")
public class MessageAdminController {

    private final MessageAdminService adminService;
    private final MessageAdminScope scope;

    public MessageAdminController(MessageAdminService adminService, MessageAdminScope scope) {
        this.adminService = adminService;
        this.scope = scope;
    }

    @GetMapping("/monitor/messages")
    public ApiResponse<Map<String, Object>> messages(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String orgCode,
            @RequestParam(required = false) String productCode,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String creator,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            HttpServletRequest request) {
        scope.requireSuperAdmin(request);
        return ApiResponse.success(adminService.pageMessages(page, size, orgCode, productCode,
                bizType, status, creator, parseStart(startTime), parseEnd(endTime)));
    }

    @GetMapping("/monitor/{messageId}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable String messageId,
                                                   HttpServletRequest request) {
        scope.requireSuperAdmin(request);
        return ApiResponse.success(adminService.detail(messageId));
    }

    @GetMapping("/stats/overview")
    public ApiResponse<Map<String, Object>> stats(
            @RequestParam(required = false) String orgCode,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            HttpServletRequest request) {
        scope.requireSuperAdmin(request);
        return ApiResponse.success(adminService.stats(orgCode, parseStart(startTime), parseEnd(endTime)));
    }

    private static LocalDateTime parseStart(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return value.length() == 10 ? LocalDate.parse(value).atStartOfDay() : LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startTime 格式不正确");
        }
    }

    private static LocalDateTime parseEnd(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return value.length() == 10 ? LocalDate.parse(value).atTime(LocalTime.MAX) : LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endTime 格式不正确");
        }
    }
}
