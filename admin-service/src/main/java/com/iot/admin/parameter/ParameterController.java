package com.iot.admin.parameter;

import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.security.RequireRoles;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 参数模板与机构参数：模板仅平台超管可写，机构参数按本机构及下级范围读写。 */
@RestController
@RequestMapping("/api/admin/parameters")
@RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
public class ParameterController {

    private final ParameterService parameterService;

    @Autowired
    public ParameterController(ParameterService parameterService) {
        this.parameterService = parameterService;
    }

    /** 平台超管返回 null（全部机构）；机构管理员返回所属机构编码。 */
    private String orgScope(HttpServletRequest http) {
        if (Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            return null;
        }
        return (String) http.getAttribute("org");
    }

    /** 参数模板列表：属「参数列表」页面，仅平台超管可用。 */
    @GetMapping
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<ParameterService.PageResult<Parameter>> list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String module,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(parameterService.listTemplates(name, module, page, size));
    }

    @PostMapping
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Parameter> create(@RequestBody TemplateRequest request, HttpServletRequest http) {
        Parameter created = parameterService.createTemplate(request.getModule(), request.getCode(),
                request.getName(), request.getType(), request.getDefaultValue(), request.getIsSystem());
        AdminAuditLogger.success(http, "parameter.create", created.getId(), "code=" + created.getCode());
        return ApiResponse.success(created);
    }

    @PutMapping("/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Parameter> update(@PathVariable String id, @RequestBody TemplateRequest request,
                                         HttpServletRequest http) {
        Parameter updated = parameterService.updateTemplate(id, request.getModule(), request.getName(),
                request.getType(), request.getDefaultValue(), request.getIsSystem());
        AdminAuditLogger.success(http, "parameter.update", id, "code=" + updated.getCode());
        return ApiResponse.success(updated);
    }

    @DeleteMapping("/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Void> delete(@PathVariable String id, HttpServletRequest http) {
        parameterService.deleteTemplate(id);
        AdminAuditLogger.success(http, "parameter.delete", id, "");
        return ApiResponse.success(null);
    }

    /** 机构参数列表：orgCode 为左侧树选中的机构编码，仍受当前用户机构范围限制。 */
    @GetMapping("/orgs")
    public ApiResponse<ParameterService.PageResult<OrgParameterView>> listOrg(
            @RequestParam(required = false) String orgCode,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest http) {
        String scope = orgScope(http);
        if (scope != null && !scope.isEmpty()
                && (orgCode == null || orgCode.isEmpty() || !orgCode.startsWith(scope))) {
            orgCode = scope;
        }
        return ApiResponse.success(parameterService.listOrgParameters(orgCode, module, name, page, size));
    }

    @PutMapping("/orgs/{orgId}/values")
    public ApiResponse<Void> updateOrgValue(@PathVariable String orgId,
                                            @RequestBody OrgValueRequest request,
                                            HttpServletRequest http) {
        String subject = (String) http.getAttribute("subject");
        parameterService.updateOrgValue(orgId, request.getCode(), request.getValue(), subject, orgScope(http));
        AdminAuditLogger.success(http, "parameter.orgValue.update", orgId,
                "code=" + request.getCode());
        return ApiResponse.success(null);
    }

    /** 通用读取 API：按当前用户机构继承链返回有效参数值。 */
    @GetMapping("/effective")
    public ApiResponse<Map<String, String>> effective(
            @RequestParam(required = false) String codes,
            @RequestParam(required = false) String orgCode,
            HttpServletRequest http) {
        String scope = orgScope(http);
        String target = scope != null && !scope.isEmpty() ? scope : orgCode;
        List<String> list = codes == null || codes.trim().isEmpty()
                ? Collections.<String>emptyList()
                : Arrays.asList(codes.split(","));
        return ApiResponse.success(parameterService.resolveEffective(target, list));
    }

    public static class TemplateRequest {
        private String module;
        private String code;
        private String name;
        private Integer type;
        private String defaultValue;
        private Integer isSystem;

        public String getModule() { return module; }
        public void setModule(String module) { this.module = module; }
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Integer getType() { return type; }
        public void setType(Integer type) { this.type = type; }
        public String getDefaultValue() { return defaultValue; }
        public void setDefaultValue(String defaultValue) { this.defaultValue = defaultValue; }
        public Integer getIsSystem() { return isSystem; }
        public void setIsSystem(Integer isSystem) { this.isSystem = isSystem; }
    }

    public static class OrgValueRequest {
        private String code;
        private String value;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
    }
}
