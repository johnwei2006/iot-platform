package com.iot.admin.product;

import com.iot.admin.common.AppException;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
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

    private ProductService service;

    @BeforeEach
    void setUp() {
        service = new ProductService(productRepository, productMenuRepository,
                productOrgRepository, menuRepository, orgRepository);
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
