package com.iot.admin.product;

import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.common.AppException;
import com.iot.admin.menu.Menu;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.security.RequireRoles;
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

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

/** 产品主数据、产品-菜单关系与机构产品分配（仅平台超管可写）。 */
@RestController
@RequestMapping("/api/admin")
public class ProductController {

    private final ProductService productService;
    private final OrgRepository orgRepository;

    @Autowired
    public ProductController(ProductService productService, OrgRepository orgRepository) {
        this.productService = productService;
        this.orgRepository = orgRepository;
    }

    /** 产品列表：平台超管看全部，机构管理员只看本机构可见（继承）产品。 */
    @GetMapping("/products")
    public ApiResponse<List<Product>> list(HttpServletRequest http) {
        String scope = orgScope(http);
        if (scope == null) {
            return ApiResponse.success(productService.listAll());
        }
        return ApiResponse.success(productService.visibleProducts(scope, false));
    }

    @PostMapping("/products")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Product> create(@RequestBody CreateProductRequest request, HttpServletRequest http) {
        Product product = productService.create(
                request.getCode(), request.getName(), request.getDescription(), request.getSort());
        AdminAuditLogger.success(http, "product.create", product.getId(), "code=" + request.getCode());
        return ApiResponse.success(product);
    }

    @PutMapping("/products/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Product> update(@PathVariable String id, @RequestBody UpdateProductRequest request,
                                       HttpServletRequest http) {
        Product product = productService.update(
                id, request.getName(), request.getDescription(), request.getSort(), request.getStatus());
        AdminAuditLogger.success(http, "product.update", id, "name=" + request.getName());
        return ApiResponse.success(product);
    }

    @DeleteMapping("/products/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Void> delete(@PathVariable String id, HttpServletRequest http) {
        productService.delete(id);
        AdminAuditLogger.success(http, "product.delete", id, "");
        return ApiResponse.success(null);
    }

    /** 产品已绑定菜单：属「产品列表」页面的菜单配置能力，仅平台超管可用。 */
    @GetMapping("/products/{id}/menus")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<List<Menu>> menusOf(@PathVariable String id) {
        return ApiResponse.success(productService.menusOf(id));
    }

    @PutMapping("/products/{id}/menus")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<List<String>> bindMenus(@PathVariable String id, @RequestBody BindMenusRequest request,
                                               HttpServletRequest http) {
        List<String> menuIds = productService.bindMenus(id, request.getMenuIds());
        AdminAuditLogger.success(http, "product.bindMenus", id,
                "menuCount=" + (request.getMenuIds() == null ? 0 : request.getMenuIds().size()));
        return ApiResponse.success(menuIds);
    }

    /** 机构产品列表：机构管理员仅可查看本机构范围内的机构，超出范围拒绝。 */
    @GetMapping("/orgs/{orgId}/products")
    public ApiResponse<List<Product>> productsOfOrg(@PathVariable String orgId, HttpServletRequest http) {
        String scope = orgScope(http);
        if (scope != null) {
            Org org = orgRepository.findById(orgId)
                    .orElseThrow(() -> AppException.notFound("org not found: " + orgId));
            if (org.getCode() == null || !org.getCode().startsWith(scope)) {
                throw AppException.forbidden("机构超出当前账号管理范围");
            }
        }
        return ApiResponse.success(productService.productsOfOrg(orgId));
    }

    @PutMapping("/orgs/{orgId}/products")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<List<String>> assignOrgProducts(@PathVariable String orgId,
                                                       @RequestBody AssignProductsRequest request,
                                                       HttpServletRequest http) {
        List<String> productIds = productService.assignOrgProducts(orgId, request.getProductIds());
        AdminAuditLogger.success(http, "product.assignOrgProducts", orgId,
                "productCount=" + (request.getProductIds() == null ? 0 : request.getProductIds().size()));
        return ApiResponse.success(productIds);
    }

    /** 平台超管返回 null（全部机构）；机构管理员返回本机构编码，缺失则拒绝。 */
    private String orgScope(HttpServletRequest http) {
        if (Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            return null;
        }
        Object raw = http.getAttribute("org");
        String scope = raw == null ? null : raw.toString().trim();
        if (scope == null || scope.isEmpty()) {
            throw AppException.forbidden("机构信息缺失");
        }
        return scope;
    }

    @GetMapping("/org-products")
    @RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
    public ApiResponse<ProductService.PageResult<OrgProductView>> listOrgProducts(
            @RequestParam(required = false) String orgCode,
            @RequestParam(required = false) String name,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest http) {
        String scope = orgScope(http);
        if (scope != null && !scope.isEmpty()
                && (orgCode == null || orgCode.isEmpty() || !orgCode.startsWith(scope))) {
            orgCode = scope;
        }
        return ApiResponse.success(productService.listOrgProducts(scope, orgCode, name, page, size));
    }

    @PutMapping("/org-products/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Void> updateOrgProduct(@PathVariable String id,
                                              @RequestBody OrgProductRequest request,
                                              HttpServletRequest http) {
        productService.updateOrgAssignment(id, request.getSsoNavName(),
                parseDate(request.getValidFrom()), parseDate(request.getValidTo()),
                request.getSsoNavUrl(), request.getStatus());
        AdminAuditLogger.success(http, "product.orgProduct.update", id, "status=" + request.getStatus());
        return ApiResponse.success(null);
    }

    @DeleteMapping("/org-products/{id}")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Void> deleteOrgProduct(@PathVariable String id, HttpServletRequest http) {
        productService.deleteOrgAssignment(id);
        AdminAuditLogger.success(http, "product.orgProduct.delete", id, "");
        return ApiResponse.success(null);
    }

    private Date parseDate(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(value.trim(),
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            return Date.from(parsed.atZone(ZoneId.systemDefault()).toInstant());
        } catch (Exception e) {
            throw AppException.badRequest("invalid date: " + value);
        }
    }

    public static class OrgProductRequest {
        private String ssoNavName;
        private String validFrom;
        private String validTo;
        private String ssoNavUrl;
        private String status;

        public String getSsoNavName() { return ssoNavName; }
        public void setSsoNavName(String ssoNavName) { this.ssoNavName = ssoNavName; }
        public String getValidFrom() { return validFrom; }
        public void setValidFrom(String validFrom) { this.validFrom = validFrom; }
        public String getValidTo() { return validTo; }
        public void setValidTo(String validTo) { this.validTo = validTo; }
        public String getSsoNavUrl() { return ssoNavUrl; }
        public void setSsoNavUrl(String ssoNavUrl) { this.ssoNavUrl = ssoNavUrl; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class CreateProductRequest {
        private String code;
        private String name;
        private String description;
        private String sort;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getSort() { return sort; }
        public void setSort(String sort) { this.sort = sort; }
    }

    public static class UpdateProductRequest {
        private String name;
        private String description;
        private String sort;
        private String status;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getSort() { return sort; }
        public void setSort(String sort) { this.sort = sort; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class BindMenusRequest {
        private List<String> menuIds;
        public List<String> getMenuIds() { return menuIds; }
        public void setMenuIds(List<String> menuIds) { this.menuIds = menuIds; }
    }

    public static class AssignProductsRequest {
        private List<String> productIds;
        public List<String> getProductIds() { return productIds; }
        public void setProductIds(List<String> productIds) { this.productIds = productIds; }
    }
}
