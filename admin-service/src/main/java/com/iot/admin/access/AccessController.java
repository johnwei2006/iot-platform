package com.iot.admin.access;

import com.iot.admin.common.ApiResponse;
import com.iot.admin.common.IpUtil;
import com.iot.admin.security.RequireRoles;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Date;

/** Web 访问记录：上报只需登录，查询限超管/机构管理员并按机构范围过滤。 */
@RestController
@RequestMapping("/api/admin/access")
public class AccessController {

    private final AccessService accessService;

    @Autowired
    public AccessController(AccessService accessService) {
        this.accessService = accessService;
    }

    @PostMapping
    public ApiResponse<Void> report(@RequestBody(required = false) ReportRequest request,
                                    HttpServletRequest http) {
        String userId = (String) http.getAttribute("subject");
        String orgCode = (String) http.getAttribute("org");
        String menuId = request == null ? null : request.getMenuId();
        String path = request == null ? null : request.getPath();
        accessService.record(userId, orgCode, menuId, path, IpUtil.clientIp(http));
        return ApiResponse.success(null);
    }

    @GetMapping
    @RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
    public ApiResponse<AccessService.PageResult> list(
            @RequestParam(required = false) String menuId,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size,
            HttpServletRequest http) {
        String orgScope = Boolean.TRUE.equals(http.getAttribute("superAdmin"))
                ? null : (String) http.getAttribute("org");
        int pageNum = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), 100);
        return ApiResponse.success(accessService.query(menuId, userId,
                toDate(from, false), toDate(to, true), orgScope, pageNum, pageSize));
    }

    private Date toDate(LocalDateTime value, boolean endOfDay) {
        if (value == null) {
            return null;
        }
        LocalDateTime adjusted = endOfDay ? value.plusDays(1).minusNanos(1) : value;
        return java.util.Date.from(adjusted.atZone(java.time.ZoneId.systemDefault()).toInstant());
    }

    public static class ReportRequest {
        private String menuId;
        private String path;
        private String title;

        public String getMenuId() { return menuId; }
        public void setMenuId(String menuId) { this.menuId = menuId; }
        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
    }
}
