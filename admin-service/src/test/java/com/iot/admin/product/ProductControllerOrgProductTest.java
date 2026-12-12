package com.iot.admin.product;

import com.iot.admin.org.OrgRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductControllerOrgProductTest {

    @Mock
    private ProductService productService;
    @Mock
    private OrgRepository orgRepository;

    private ProductController controller;

    @BeforeEach
    void setUp() {
        controller = new ProductController(productService, orgRepository);
    }

    @Test
    void orgAdminCannotWidenOrgProductScope() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(productService.listOrgProducts("000002", "000002", null, 1, 10))
                .thenReturn(new ProductService.PageResult<OrgProductView>(Collections.emptyList(), 0));

        controller.listOrgProducts("000001", null, 1, 10, request);

        verify(productService).listOrgProducts("000002", "000002", null, 1, 10);
    }
}
