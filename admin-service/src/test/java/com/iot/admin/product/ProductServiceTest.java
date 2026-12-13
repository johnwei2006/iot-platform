package com.iot.admin.product;

import com.iot.admin.common.AppException;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.menu.NonGrantableMenus;
import com.iot.admin.menu.SuperAdminOnlyMenus;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.role.RoleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock private ProductRepository productRepository;
    @Mock private ProductMenuRepository productMenuRepository;
    @Mock private ProductOrgRepository productOrgRepository;
    @Mock private MenuRepository menuRepository;
    @Mock private OrgRepository orgRepository;
    @Mock private RoleService roleService;
    @Mock private SuperAdminOnlyMenus superAdminOnlyMenus;
    @Mock private NonGrantableMenus nonGrantableMenus;

    private ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(productRepository, productMenuRepository,
                productOrgRepository, menuRepository, orgRepository, roleService,
                superAdminOnlyMenus, nonGrantableMenus);
    }

    @Test
    void builtInProductCannotBeDeleted() {
        Product product = new Product();
        product.setId("p-sys");
        product.setCode("SYS");
        product.setBuiltIn(true);
        when(productRepository.findById("p-sys")).thenReturn(Optional.of(product));

        assertThrows(AppException.class, () -> service.delete("p-sys"));
        verify(productRepository, never()).delete(any());
    }

    @Test
    void bindMenusReplacesRelationsIdempotently() {
        Product product = new Product();
        product.setId("p-iot");
        when(productRepository.findById("p-iot")).thenReturn(Optional.of(product));
        Menu menu = new Menu();
        menu.setId("m-data");
        when(menuRepository.findByIdIn(List.of("m-data"))).thenReturn(List.of(menu));

        assertEquals(List.of("m-data"), service.bindMenus("p-iot", List.of("m-data", "m-data")));

        verify(productMenuRepository, times(1)).deleteByProductId("p-iot");
        verify(productMenuRepository, times(1)).save(any(ProductMenu.class));
    }

    @Test
    void assignProductsRejectsUnknownOrg() {
        when(orgRepository.findById("missing")).thenReturn(Optional.empty());

        assertThrows(AppException.class, () -> service.assignOrgProducts("missing", List.of("p-iot")));
        verify(productOrgRepository, never()).save(any());
    }

    @Test
    void orgSeesOnlyAssignedEnabledProducts() {
        Product iot = new Product();
        iot.setId("p-iot");
        iot.setStatus("ENABLED");
        Product farm = new Product();
        farm.setId("p-farm");
        farm.setStatus("DISABLED");
        ProductOrg relation = new ProductOrg();
        relation.setProductId("p-iot");
        Org org = new Org();
        org.setId("o1");
        org.setCode("000001");
        when(orgRepository.findById("o1")).thenReturn(Optional.of(org));
        when(orgRepository.findByCodeIn(any())).thenReturn(List.of(org));
        when(productOrgRepository.findByOrgId("o1")).thenReturn(List.of(relation));
        when(productRepository.findByIdInAndStatus(any(), any())).thenReturn(List.of(iot));

        assertEquals(List.of(iot), service.productsOfOrg("o1"));
    }

    @Test
    void assignProductsRejectsChildOrg() {
        Org child = org("o2", "00000101", "下级机构");
        when(orgRepository.findById("o2")).thenReturn(Optional.of(child));

        assertThrows(AppException.class, () -> service.assignOrgProducts("o2", List.of("p-iot")));
        verify(productOrgRepository, never()).save(any());
    }

    @Test
    void assignOrgProductsSyncsOrgAdminRoleMenuIds() {
        Org org = org("o1", "000003", "测试机构");
        Product product = new Product();
        product.setId("p-iot");
        ProductOrg saved = new ProductOrg();
        saved.setOrgId("o1");
        saved.setProductId("p-iot");
        ProductMenu menuRelation = new ProductMenu();
        menuRelation.setProductId("p-iot");
        menuRelation.setMenuId("m-1");

        when(orgRepository.findById("o1")).thenReturn(Optional.of(org));
        when(productRepository.findByIdIn(List.of("p-iot"))).thenReturn(List.of(product));
        when(productOrgRepository.findByOrgId("o1")).thenReturn(List.of());
        // allowedMenuIdsForOrg("000003")：本机构（含子机构前缀）+ 祖先机构的分配 → 产品 → 菜单
        when(orgRepository.findByCodeStartingWith("000003")).thenReturn(List.of(org));
        when(orgRepository.findByCodeIn(any())).thenReturn(List.of());
        when(productOrgRepository.findByOrgIds(any())).thenReturn(List.of(saved));
        when(productMenuRepository.findByProductIds(any())).thenReturn(List.of(menuRelation));

        assertEquals(List.of("p-iot"), service.assignOrgProducts("o1", List.of("p-iot")));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> menuIds = ArgumentCaptor.forClass(Set.class);
        verify(roleService).syncOrgAdminRole(eq("000003"), eq("测试机构"), menuIds.capture());
        assertEquals(Set.of("m-1"), menuIds.getValue());
    }

    @Test
    void allowedMenuIdsExcludeSuperAdminOnlyMenus() {
        Org org = org("o1", "000002", "测试一级机构");
        ProductOrg productRelation = new ProductOrg();
        productRelation.setProductId("p-sys");
        ProductMenu menuRelation = new ProductMenu();
        menuRelation.setProductId("p-sys");
        menuRelation.setMenuId("m-org");
        ProductMenu restrictedRelation = new ProductMenu();
        restrictedRelation.setProductId("p-sys");
        restrictedRelation.setMenuId("m-menu-mgmt");

        when(orgRepository.findByCodeStartingWith("000002")).thenReturn(List.of(org));
        when(orgRepository.findByCodeIn(any())).thenReturn(List.of());
        when(productOrgRepository.findByOrgIds(any())).thenReturn(List.of(productRelation));
        when(productMenuRepository.findByProductIds(any()))
                .thenReturn(List.of(menuRelation, restrictedRelation));
        when(superAdminOnlyMenus.restrictedMenuIds()).thenReturn(Set.of("m-menu-mgmt"));

        Set<String> allowed = service.allowedMenuIdsForOrg("000002");

        assertEquals(Set.of("m-org"), allowed);
    }

    @Test
    void allowedMenuIdsExcludeNonGrantableZombieButtons() {
        Org org = org("o1", "000002", "测试一级机构");
        ProductOrg productRelation = new ProductOrg();
        productRelation.setProductId("p-iot");
        ProductMenu realRelation = new ProductMenu();
        realRelation.setProductId("p-iot");
        realRelation.setMenuId("m-gateway");
        ProductMenu zombieRelation = new ProductMenu();
        zombieRelation.setProductId("p-iot");
        zombieRelation.setMenuId("m-node-create");

        when(orgRepository.findByCodeStartingWith("000002")).thenReturn(List.of(org));
        when(orgRepository.findByCodeIn(any())).thenReturn(List.of());
        when(productOrgRepository.findByOrgIds(any())).thenReturn(List.of(productRelation));
        when(productMenuRepository.findByProductIds(any()))
                .thenReturn(List.of(realRelation, zombieRelation));
        when(superAdminOnlyMenus.restrictedMenuIds()).thenReturn(Set.of());
        when(nonGrantableMenus.restrictedMenuIds()).thenReturn(Set.of("m-node-create"));

        Set<String> allowed = service.allowedMenuIdsForOrg("000002");

        assertEquals(Set.of("m-gateway"), allowed);
    }

    @Test
    void listOrgProductsExpandsInheritedRows() {
        Org root = org("o1", "000001", "总部");
        Org child = org("o2", "00000101", "下级机构");
        Product product = new Product();
        product.setId("p-iot");
        product.setCode("IOT");
        product.setName("物联网");
        ProductOrg relation = new ProductOrg();
        relation.setId("po-1");
        relation.setOrgId("o1");
        relation.setProductId("p-iot");
        relation.setStatus("正式");
        when(orgRepository.findAll()).thenReturn(List.of(root, child));
        when(productRepository.findAll()).thenReturn(List.of(product));
        when(productOrgRepository.findAll()).thenReturn(List.of(relation));

        ProductService.PageResult<OrgProductView> result =
                service.listOrgProducts(null, null, null, 1, 10);

        assertEquals(2L, result.getTotal());
        assertEquals("o1", result.getRecords().get(0).getOrgId());
        assertEquals(false, result.getRecords().get(0).isInherited());
        assertEquals("o2", result.getRecords().get(1).getOrgId());
        assertEquals(true, result.getRecords().get(1).isInherited());
    }

    @Test
    void childOrgInheritsAncestorProducts() {
        Org root = org("o1", "000001", "总部");
        Org child = org("o2", "00000101", "下级机构");
        ProductOrg relation = new ProductOrg();
        relation.setOrgId("o1");
        relation.setProductId("p-iot");
        Product iot = new Product();
        iot.setId("p-iot");
        when(orgRepository.findById("o2")).thenReturn(Optional.of(child));
        when(orgRepository.findByCodeIn(any())).thenReturn(List.of(root, child));
        when(productOrgRepository.findByOrgId("o1")).thenReturn(List.of(relation));
        when(productRepository.findByIdInAndStatus(any(), any())).thenReturn(List.of(iot));

        assertEquals(List.of(iot), service.productsOfOrg("o2"));
    }

    @Test
    void thirdLevelOrgInheritsRootAndSecondLevelProducts() {
        Org root = org("o1", "000001", "总部");
        Org child = org("o2", "00000101", "二级机构");
        Org leaf = org("o3", "0000010101", "三级机构");
        Product rootProduct = new Product();
        rootProduct.setId("p-root");
        Product childProduct = new Product();
        childProduct.setId("p-child");
        ProductOrg rootRelation = new ProductOrg();
        rootRelation.setOrgId("o1");
        rootRelation.setProductId("p-root");
        ProductOrg childRelation = new ProductOrg();
        childRelation.setOrgId("o2");
        childRelation.setProductId("p-child");

        when(orgRepository.findById("o3")).thenReturn(Optional.of(leaf));
        when(orgRepository.findByCodeIn(Set.of("00000101", "000001", "0000010101")))
                .thenReturn(List.of(root, child, leaf));
        when(productOrgRepository.findByOrgId("o1")).thenReturn(List.of(rootRelation));
        when(productOrgRepository.findByOrgId("o2")).thenReturn(List.of(childRelation));
        when(productRepository.findByIdInAndStatus(Set.of("p-root", "p-child"), "ENABLED"))
                .thenReturn(List.of(rootProduct, childProduct));

        assertEquals(List.of(rootProduct, childProduct), service.productsOfOrg("o3"));
        verify(orgRepository).findByCodeIn(Set.of("00000101", "000001", "0000010101"));
    }

    private Org org(String id, String code, String name) {
        Org org = new Org();
        org.setId(id);
        org.setCode(code);
        org.setName(name);
        return org;
    }
}
