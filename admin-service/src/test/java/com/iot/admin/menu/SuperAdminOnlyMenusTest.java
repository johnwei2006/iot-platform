package com.iot.admin.menu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SuperAdminOnlyMenusTest {

    @Mock
    private MenuRepository menuRepository;

    private Menu menu(String id, String parentId, String path, String type) {
        Menu m = new Menu();
        m.setId(id);
        m.setParentId(parentId);
        m.setPath(path);
        m.setType(type);
        return m;
    }

    @Test
    void restrictedPathsWithTheirDescendantsAreCollected() {
        // 菜单管理（含按钮子节点）、用户访问管理（含两个菜单子节点）
        Menu menuMgmt = menu("m-menu", "p-system", "/system/menu", Menu.TYPE_MENU);
        Menu menuCreate = menu("m-menu-create", "m-menu", null, Menu.TYPE_BUTTON);
        Menu access = menu("m-access", "p-system", "/user-access", Menu.TYPE_DIR);
        Menu accessRecords = menu("m-access-records", "m-access", "/user-access/records", Menu.TYPE_MENU);
        Menu accessLogout = menu("m-access-logout", "m-access", "/user-access/logout", Menu.TYPE_MENU);
        Menu orgMgmt = menu("m-org", "p-system", "/system/org", Menu.TYPE_MENU);
        Menu productList = menu("m-product-list", "p-product", "/system/product/list", Menu.TYPE_MENU);
        Menu paramList = menu("m-param-list", "p-param", "/system/parameter/list", Menu.TYPE_MENU);
        when(menuRepository.findAll()).thenReturn(List.of(
                menuMgmt, menuCreate, access, accessRecords, accessLogout,
                orgMgmt, productList, paramList));

        SuperAdminOnlyMenus policy = new SuperAdminOnlyMenus(menuRepository);

        Set<String> restricted = policy.restrictedMenuIds();

        assertTrue(restricted.contains("m-menu"));
        assertTrue(restricted.contains("m-menu-create"));
        assertTrue(restricted.contains("m-access"));
        assertTrue(restricted.contains("m-access-records"));
        assertTrue(restricted.contains("m-access-logout"));
        assertTrue(restricted.contains("m-product-list"));
        assertTrue(restricted.contains("m-param-list"));
        // 未受限的菜单不应被剔除
        assertTrue(!restricted.contains("m-org"));
    }

    @Test
    void emptyMenuTableYieldsNoRestrictedIds() {
        when(menuRepository.findAll()).thenReturn(List.of());

        SuperAdminOnlyMenus policy = new SuperAdminOnlyMenus(menuRepository);

        assertEquals(Set.of(), policy.restrictedMenuIds());
    }
}
