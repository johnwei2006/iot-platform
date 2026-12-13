package com.iot.admin.menu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NonGrantableMenusTest {

    @Mock
    private MenuRepository menuRepository;

    private Menu button(String id, String perm) {
        Menu m = new Menu();
        m.setId(id);
        m.setPerm(perm);
        m.setType(Menu.TYPE_BUTTON);
        return m;
    }

    @Test
    void zombieButtonsAreCollectedAndRealButtonsAreKept() {
        when(menuRepository.findAll()).thenReturn(List.of(
                button("m-gateway-edit", "iot:gateway:edit"),
                button("m-node-create", "iot:node:create"),
                button("m-node-edit", "iot:node:edit"),
                button("m-node-delete", "iot:node:delete"),
                button("m-sensor-create", "iot:sensor:create"),
                button("m-sensor-edit", "iot:sensor:edit"),
                button("m-sensor-delete", "iot:sensor:delete"),
                button("m-dev-create", "iot:device_ctrl:create"),
                button("m-dev-issue", "iot:device_ctrl:issue"),
                button("m-dev-edit", "iot:device_ctrl:edit"),
                button("m-dev-delete", "iot:device_ctrl:delete"),
                button("m-gateway-view", "iot:gateway:view"),
                button("m-gateway-records", "iot:gateway:records"),
                button("m-control-group", "iot:control:group"),
                button("m-controllog", "iot:controllog:page"),
                button("m-area-create", "iot:area:create"),
                button("m-area-edit", "iot:area:edit"),
                button("m-area-delete", "iot:area:delete"),
                // 真实在用的按钮权限点，必须保留
                button("m-sensor-data-export", "iot:sensor_data:export"),
                button("m-sensor-data-group", "iot:sensor_data:group"),
                button("m-control-issue", "iot:control:issue"),
                button("m-rule-create", "iot:rule:create"),
                button("m-rule-edit", "iot:rule:edit"),
                button("m-rule-toggle", "iot:rule:toggle"),
                button("m-rule-check", "iot:rule:check")));

        NonGrantableMenus policy = new NonGrantableMenus(menuRepository);

        Set<String> restricted = policy.restrictedMenuIds();

        assertTrue(restricted.contains("m-gateway-edit"));
        assertTrue(restricted.contains("m-node-create"));
        assertTrue(restricted.contains("m-dev-issue"));
        assertTrue(restricted.contains("m-area-delete"));
        assertEquals(18, restricted.size());
        // 真实生效的按钮不得被剔除
        assertFalse(restricted.contains("m-sensor-data-export"));
        assertFalse(restricted.contains("m-control-issue"));
        assertFalse(restricted.contains("m-rule-create"));
    }

    @Test
    void menuLevelPermsAreNotMistakenForButtons() {
        Menu gateway = new Menu();
        gateway.setId("m-gateway");
        gateway.setPerm("iot:gateway:page");
        gateway.setType(Menu.TYPE_MENU);
        Menu control = new Menu();
        control.setId("m-control");
        control.setPerm("iot:control:page");
        control.setType(Menu.TYPE_MENU);
        when(menuRepository.findAll()).thenReturn(List.of(gateway, control));

        NonGrantableMenus policy = new NonGrantableMenus(menuRepository);

        assertEquals(Set.of(), policy.restrictedMenuIds());
    }

    @Test
    void emptyMenuTableYieldsNoRestrictedIds() {
        when(menuRepository.findAll()).thenReturn(List.of());

        NonGrantableMenus policy = new NonGrantableMenus(menuRepository);

        assertEquals(Set.of(), policy.restrictedMenuIds());
    }
}
