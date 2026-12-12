package com.iot.admin.product;

import com.iot.admin.common.AppException;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 产品只读接口的机构范围收敛：超管看全量，机构管理员只看本机构可见（继承）产品。 */
@ExtendWith(MockitoExtension.class)
class ProductControllerScopeTest {

    @Mock
    private ProductService productService;
    @Mock
    private OrgRepository orgRepository;

    private ProductController controller;

    @BeforeEach
    void setUp() {
        controller = new ProductController(productService, orgRepository);
    }

    private HttpServletRequest orgAdmin() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        return request;
    }

    private HttpServletRequest superAdmin() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        return request;
    }

    private Org org(String id, String code) {
        Org org = new Org();
        org.setId(id);
        org.setCode(code);
        return org;
    }

    @Test
    void orgAdminProductListOnlyContainsInheritedProducts() {
        when(productService.visibleProducts("000002", false)).thenReturn(List.of());

        List<Product> result = controller.list(orgAdmin()).getData();

        assertEquals(List.of(), result);
        verify(productService, never()).listAll();
    }

    @Test
    void superAdminProductListReturnsAll() {
        when(productService.listAll()).thenReturn(List.of());

        List<Product> result = controller.list(superAdmin()).getData();

        assertEquals(List.of(), result);
        verify(productService).listAll();
    }

    @Test
    void orgAdminCannotReadOtherOrgProducts() {
        when(orgRepository.findById("o1")).thenReturn(Optional.of(org("o1", "000001")));

        assertThrows(AppException.class, () -> controller.productsOfOrg("o1", orgAdmin()));
        verify(productService, never()).productsOfOrg(anyString());
    }

    @Test
    void orgAdminCanReadOwnOrgProducts() {
        when(orgRepository.findById("o2")).thenReturn(Optional.of(org("o2", "000002")));
        when(productService.productsOfOrg("o2")).thenReturn(List.of());

        List<Product> result = controller.productsOfOrg("o2", orgAdmin()).getData();

        assertEquals(List.of(), result);
    }
}
