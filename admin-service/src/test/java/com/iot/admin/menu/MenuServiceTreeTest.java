package com.iot.admin.menu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/** 授权菜单树剔除不可授权权限点后的结构。 */
@ExtendWith(MockitoExtension.class)
class MenuServiceTreeTest {

    @Mock
    private MenuRepository menuRepository;

    private Menu node(String id, String parentId, String name, String type, String sort) {
        Menu m = new Menu();
        m.setId(id);
        m.setParentId(parentId);
        m.setName(name);
        m.setType(type);
        m.setSort(sort);
        return m;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> childrenOf(List<Map<String, Object>> tree, String name) {
        for (Map<String, Object> root : tree) {
            if (name.equals(root.get("name"))) {
                return (List<Map<String, Object>>) root.get("children");
            }
        }
        throw new AssertionError("node not found: " + name);
    }

    @Test
    void excludedButtonIsRemovedFromTree() {
        when(menuRepository.findAll()).thenReturn(new ArrayList<>(List.of(
                node("m-gateway", "p-iot", "网关管理", Menu.TYPE_MENU, "71"),
                node("m-gateway-edit", "m-gateway", "编辑网关", Menu.TYPE_BUTTON, "1"),
                node("m-gateway-view", "m-gateway", "查看详情", Menu.TYPE_BUTTON, "2"))));

        MenuService service = new MenuService(menuRepository);

        List<Map<String, Object>> tree = service.tree(Set.of("m-gateway-edit"));

        List<Map<String, Object>> buttons = childrenOf(tree, "网关管理");
        assertEquals(1, buttons.size());
        assertEquals("查看详情", buttons.get(0).get("name"));
    }

    @Test
    void treeWithoutExclusionsKeepsAllNodes() {
        when(menuRepository.findAll()).thenReturn(new ArrayList<>(List.of(
                node("m-gateway", "p-iot", "网关管理", Menu.TYPE_MENU, "71"),
                node("m-gateway-edit", "m-gateway", "编辑网关", Menu.TYPE_BUTTON, "1"))));

        MenuService service = new MenuService(menuRepository);

        List<Map<String, Object>> tree = service.tree(Set.of());

        assertEquals(1, childrenOf(tree, "网关管理").size());
    }
}
