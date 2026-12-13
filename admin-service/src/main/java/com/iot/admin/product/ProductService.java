package com.iot.admin.product;

import com.iot.admin.common.AppException;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.menu.NonGrantableMenus;
import com.iot.admin.menu.SuperAdminOnlyMenus;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgCode;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** 产品主数据、产品-菜单范围与机构产品分配。 */
@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductMenuRepository productMenuRepository;
    private final ProductOrgRepository productOrgRepository;
    private final MenuRepository menuRepository;
    private final OrgRepository orgRepository;
    private final RoleService roleService;
    private final SuperAdminOnlyMenus superAdminOnlyMenus;
    private final NonGrantableMenus nonGrantableMenus;

    public ProductService(ProductRepository productRepository,
                          ProductMenuRepository productMenuRepository,
                          ProductOrgRepository productOrgRepository,
                          MenuRepository menuRepository,
                          OrgRepository orgRepository,
                          RoleService roleService,
                          SuperAdminOnlyMenus superAdminOnlyMenus,
                          NonGrantableMenus nonGrantableMenus) {
        this.productRepository = productRepository;
        this.productMenuRepository = productMenuRepository;
        this.productOrgRepository = productOrgRepository;
        this.menuRepository = menuRepository;
        this.orgRepository = orgRepository;
        this.roleService = roleService;
        this.superAdminOnlyMenus = superAdminOnlyMenus;
        this.nonGrantableMenus = nonGrantableMenus;
    }

    public List<Product> listAll() {
        return productRepository.findAll();
    }

    public Product require(String id) {
        return productRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("product not found: " + id));
    }

    public Product create(String code, String name, String description, String sort) {
        if (code == null || code.trim().isEmpty() || name == null || name.trim().isEmpty()) {
            throw AppException.badRequest("product code and name are required");
        }
        if (productRepository.findByCode(code.trim()).isPresent()) {
            throw AppException.conflict("product code already exists: " + code);
        }
        Product product = new Product();
        product.setCode(code.trim());
        product.setName(name.trim());
        product.setDescription(description);
        product.setSort(sort == null ? "0" : sort);
        return productRepository.save(product);
    }

    public Product update(String id, String name, String description, String sort, String status) {
        Product product = require(id);
        if (name != null && !name.trim().isEmpty()) {
            product.setName(name.trim());
        }
        if (description != null) {
            product.setDescription(description);
        }
        if (sort != null) {
            product.setSort(sort);
        }
        validateStatus(status);
        if (status != null) {
            product.setStatus(status);
        }
        return productRepository.save(product);
    }

    public void delete(String id) {
        Product product = require(id);
        if (product.isBuiltIn()) {
            throw AppException.forbidden("built-in product cannot be deleted: " + product.getCode());
        }
        for (ProductMenu relation : productMenuRepository.findByProductId(id)) {
            productMenuRepository.delete(relation);
        }
        for (ProductOrg relation : productOrgRepository.findByProductIds(List.of(id))) {
            productOrgRepository.delete(relation);
        }
        productRepository.delete(product);
    }

    public List<Menu> menusOf(String productId) {
        require(productId);
        List<String> ids = productMenuRepository.findByProductId(productId).stream()
                .map(ProductMenu::getMenuId).collect(Collectors.toList());
        return menuRepository.findByIdIn(ids);
    }

    @Transactional
    public List<String> bindMenus(String productId, List<String> menuIds) {
        require(productId);
        List<String> target = menuIds == null ? List.of() : menuIds.stream().distinct().collect(Collectors.toList());
        List<Menu> menus = menuRepository.findByIdIn(target);
        if (menus.size() != target.size()) {
            throw AppException.badRequest("menu id not found");
        }
        productMenuRepository.deleteByProductId(productId);
        for (String menuId : target) {
            ProductMenu relation = new ProductMenu();
            relation.setProductId(productId);
            relation.setMenuId(menuId);
            productMenuRepository.save(relation);
        }
        return target;
    }

    /** 删除机构时清理其产品分配行（sys_product_org 无外键，需应用层级联删除）。 */
    @Transactional
    public void clearOrgProducts(String orgId) {
        if (orgId == null || orgId.isEmpty()) {
            return;
        }
        productOrgRepository.deleteByOrgId(orgId);
    }

    /**
     * 机构可见产品：本机构分配 + 祖先机构分配（二级及以下自动继承）。
     */
    public List<Product> productsOfOrg(String orgId) {
        Org org = orgRepository.findById(orgId).orElse(null);
        if (org == null || org.getCode() == null) {
            return List.of();
        }
        Set<String> codes = new LinkedHashSet<String>(ancestorCodes(org.getCode()));
        codes.add(org.getCode());
        Set<String> ids = new LinkedHashSet<String>();
        for (Org candidate : orgRepository.findByCodeIn(codes)) {
            for (ProductOrg relation : productOrgRepository.findByOrgId(candidate.getId())) {
                ids.add(relation.getProductId());
            }
        }
        return productRepository.findByIdInAndStatus(ids, "ENABLED");
    }

    @Transactional
    public List<String> assignOrgProducts(String orgId, List<String> productIds) {
        Org org = orgRepository.findById(orgId)
                .orElseThrow(() -> AppException.notFound("org not found: " + orgId));
        requireTopLevel(org);
        List<String> target = productIds == null ? List.of() : productIds.stream().distinct().collect(Collectors.toList());
        List<Product> products = productRepository.findByIdIn(target);
        Set<String> known = products.stream().map(Product::getId).collect(Collectors.toSet());
        if (!known.containsAll(target)) {
            throw AppException.badRequest("product id not found");
        }
        for (ProductOrg relation : productOrgRepository.findByOrgId(orgId)) {
            productOrgRepository.delete(relation);
        }
        for (String productId : target) {
            ProductOrg relation = new ProductOrg();
            relation.setOrgId(orgId);
            relation.setOrgCode(org.getCode());
            relation.setProductId(productId);
            relation.setStatus("正式");
            productOrgRepository.save(relation);
        }
        // 机构产品变更后同步机构专属管理员角色（菜单权限=机构产品菜单并集）。
        // 行级接口（/api/admin/org-products 的编辑/删除）不在此同步：/me 按角色∩产品上限裁剪，
        // 角色菜单短暂滞后不会越权，仅可能少授（可在分配页重新保存触发同步）。
        roleService.syncOrgAdminRole(org.getCode(), org.getName(), allowedMenuIdsForOrg(org.getCode()));
        return target;
    }

    /**
     * 机构被分配产品的菜单上限：含本机构、子机构与祖先机构的分配（继承）。
     * 剔除仅平台超管可见的菜单（菜单管理/产品列表/参数列表/用户访问管理）——
     * 这些功能不随机构产品下发给机构管理员。
     * 同时剔除不可授权的僵尸按钮（见 {@link NonGrantableMenus}）——
     * 它们不解锁任何功能，却会让「角色菜单范围 = 产品清单范围」失真。
     */
    public Set<String> allowedMenuIdsForOrg(String orgCode) {
        if (orgCode == null || orgCode.isEmpty()) {
            return Set.of();
        }
        List<Org> candidates = new ArrayList<>(orgRepository.findByCodeStartingWith(orgCode));
        Set<String> ancestorCodes = new LinkedHashSet<>(ancestorCodes(orgCode));
        candidates.addAll(orgRepository.findByCodeIn(ancestorCodes));
        Set<String> orgIds = candidates.stream().map(Org::getId).collect(Collectors.toSet());
        Set<String> productIds = productOrgRepository.findByOrgIds(orgIds).stream()
                .map(ProductOrg::getProductId).collect(Collectors.toSet());
        Set<String> menuIds = productMenuRepository.findByProductIds(productIds).stream()
                .map(ProductMenu::getMenuId).collect(Collectors.toCollection(LinkedHashSet::new));
        menuIds.removeAll(superAdminOnlyMenus.restrictedMenuIds());
        menuIds.removeAll(nonGrantableMenus.restrictedMenuIds());
        return menuIds;
    }

    /** 用户可见产品：平台超管看全部启用产品，其他用户只看到机构分配的产品。 */
    public List<Product> visibleProducts(String orgCode, boolean superAdmin) {
        if (superAdmin) {
            return productRepository.findByStatus("ENABLED");
        }
        Optional<Org> org = orgRepository.findByCode(orgCode);
        return org.isPresent() ? productsOfOrg(org.get().getId()) : List.of();
    }

    /**
     * 机构产品列表：只统计范围内的机构；二级及以下机构展示从祖先继承的分配行（只读）。
     * 名称在 Java 侧补齐并内存分页，避免跨字符集表 JOIN 触发排序规则错误。
     */
    public PageResult<OrgProductView> listOrgProducts(String scope, String orgCode,
                                                       String name, int pageNum, int pageSize) {
        Map<String, Org> orgById = new HashMap<String, Org>();
        Map<String, Org> orgByCode = new HashMap<String, Org>();
        List<Org> orgs = new ArrayList<Org>();
        for (Org org : orgRepository.findAll()) {
            orgById.put(org.getId(), org);
            orgByCode.put(org.getCode(), org);
            if (scope != null && !scope.isEmpty()
                    && (org.getCode() == null || !org.getCode().startsWith(scope))) {
                continue;
            }
            if (orgCode != null && !orgCode.isEmpty()
                    && (org.getCode() == null || !org.getCode().startsWith(orgCode))) {
                continue;
            }
            orgs.add(org);
        }
        orgs.sort(Comparator.comparing(Org::getCode, Comparator.nullsLast(Comparator.naturalOrder())));

        Map<String, Product> productById = new HashMap<String, Product>();
        for (Product product : productRepository.findAll()) {
            productById.put(product.getId(), product);
        }
        Map<String, List<ProductOrg>> assignmentsByOrg = new HashMap<String, List<ProductOrg>>();
        for (ProductOrg relation : productOrgRepository.findAll()) {
            assignmentsByOrg.computeIfAbsent(relation.getOrgId(), key -> new ArrayList<ProductOrg>())
                    .add(relation);
        }

        List<OrgProductView> all = new ArrayList<OrgProductView>();
        for (Org org : orgs) {
            Set<String> seen = new LinkedHashSet<String>();
            List<ProductOrg> rows = new ArrayList<ProductOrg>(
                    assignmentsByOrg.getOrDefault(org.getId(), Collections.<ProductOrg>emptyList()));
            for (String ancestorCode : ancestorCodes(org.getCode())) {
                Org ancestor = orgByCode.get(ancestorCode);
                if (ancestor != null) {
                    rows.addAll(assignmentsByOrg.getOrDefault(ancestor.getId(),
                            Collections.<ProductOrg>emptyList()));
                }
            }
            for (ProductOrg relation : rows) {
                if (!seen.add(relation.getProductId())) {
                    continue;
                }
                Product product = productById.get(relation.getProductId());
                if (product == null) {
                    continue;
                }
                if (name != null && !name.isEmpty()
                        && (product.getName() == null
                        || !product.getName().toLowerCase().contains(name.toLowerCase()))) {
                    continue;
                }
                all.add(toView(org, product, relation));
            }
        }
        all.sort(Comparator.comparing(OrgProductView::getOrgCode)
                .thenComparing(OrgProductView::getProductCode));

        int from = Math.min((Math.max(pageNum, 1) - 1) * pageSize, all.size());
        int to = Math.min(from + pageSize, all.size());
        return new PageResult<OrgProductView>(all.subList(from, to), all.size());
    }

    @Transactional
    public void updateOrgAssignment(String id, String ssoNavName, java.util.Date validFrom,
                                    java.util.Date validTo, String ssoNavUrl, String status) {
        ProductOrg relation = productOrgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org product not found: " + id));
        requireTopLevel(orgById(relation.getOrgId()));
        if (status != null && !status.isEmpty()
                && !"正式".equals(status) && !"停用".equals(status)) {
            throw AppException.badRequest("invalid status: " + status);
        }
        if (ssoNavName != null) relation.setSsoNavName(ssoNavName);
        if (validFrom != null) relation.setValidFrom(validFrom);
        if (validTo != null) relation.setValidTo(validTo);
        if (ssoNavUrl != null) relation.setSsoNavUrl(ssoNavUrl);
        if (status != null && !status.isEmpty()) relation.setStatus(status);
        productOrgRepository.save(relation);
    }

    @Transactional
    public void deleteOrgAssignment(String id) {
        ProductOrg relation = productOrgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org product not found: " + id));
        requireTopLevel(orgById(relation.getOrgId()));
        productOrgRepository.delete(relation);
    }

    private Org orgById(String orgId) {
        return orgRepository.findById(orgId)
                .orElseThrow(() -> AppException.notFound("org not found: " + orgId));
    }

    private void requireTopLevel(Org org) {
        String code = org.getCode();
        if (code == null || code.length() != OrgCode.ROOT_CODE_LENGTH) {
            throw AppException.badRequest("products can only be assigned to top-level organizations");
        }
    }

    /** 机构编码的祖先前缀，由短到长（6/8 位）。 */
    private List<String> ancestorCodes(String code) {
        List<String> result = new ArrayList<String>();
        if (code == null || code.length() < OrgCode.ROOT_CODE_LENGTH) {
            return result;
        }
        String prefix = OrgCode.parentCodeOf(code);
        while (prefix != null) {
            result.add(prefix);
            prefix = OrgCode.parentCodeOf(prefix);
        }
        return result;
    }

    private OrgProductView toView(Org org, Product product, ProductOrg relation) {
        OrgProductView view = new OrgProductView();
        view.setId(relation.getId());
        view.setOrgId(org.getId());
        view.setOrgCode(org.getCode());
        view.setOrgName(org.getName());
        view.setProductId(product.getId());
        view.setProductCode(product.getCode());
        view.setProductName(product.getName());
        view.setSsoNavName(relation.getSsoNavName());
        view.setValidFrom(relation.getValidFrom());
        view.setValidTo(relation.getValidTo());
        view.setSsoNavUrl(relation.getSsoNavUrl());
        view.setStatus(relation.getStatus() == null ? "正式" : relation.getStatus());
        view.setInherited(!org.getId().equals(relation.getOrgId()));
        return view;
    }

    public static class PageResult<T> {
        private final List<T> records;
        private final long total;

        public PageResult(List<T> records, long total) {
            this.records = records == null ? new ArrayList<T>() : records;
            this.total = total;
        }

        public List<T> getRecords() { return records; }
        public long getTotal() { return total; }
    }

    private void validateStatus(String status) {
        if (status != null && !"ENABLED".equals(status) && !"DISABLED".equals(status)) {
            throw AppException.badRequest("invalid status: " + status);
        }
    }
}
