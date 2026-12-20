package com.iot.admin.menu;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 仅平台超管可见的菜单：菜单管理、产品列表、参数列表、用户访问管理、消息管理。
 *
 * <p>这几个功能属于平台级配置（菜单/产品/参数主数据与全局访问会话），机构管理员一律不可见：
 * 菜单树不出现、按钮权限点不下发、角色授权上限也拒绝勾选。平台超管不受影响（/me 走全量菜单树）。
 *
 * <p>按 path 识别而非硬编码 id：各环境 sys_menu 主键不同，path 才是稳定契约。
 * 受限节点连同其全部后代（子菜单与 BUTTON 权限点）一起移除——只移除父节点会让子节点在
 * 菜单树构树时失去父级而浮到根层，且按钮 perm 仍会被 permsOf 提取下发。
 */
@Component
public class SuperAdminOnlyMenus {

    /** 仅超管可见的菜单路径（DIR/MENU 层）；其子节点与按钮一并受限。 */
    public static final List<String> SUPER_ADMIN_ONLY_PATHS = List.of(
            "/system/menu",
            "/system/product/list",
            "/system/parameter/list",
            "/user-access",
            "/iot/message-manage");

    private final MenuRepository menuRepository;

    @Autowired
    public SuperAdminOnlyMenus(MenuRepository menuRepository) {
        this.menuRepository = menuRepository;
    }

    /**
     * 受限菜单 id 集合：白名单路径命中的节点 + 其所有后代（子菜单、BUTTON 权限点）。
     */
    public Set<String> restrictedMenuIds() {
        List<Menu> all = menuRepository.findAll();
        Set<String> restricted = new LinkedHashSet<String>();
        for (Menu menu : all) {
            if (menu.getPath() != null && SUPER_ADMIN_ONLY_PATHS.contains(menu.getPath())) {
                restricted.add(menu.getId());
            }
        }
        // 展开后代：父节点受限则子节点（BUTTON 权限点）同样受限
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Menu menu : all) {
                String parentId = menu.getParentId();
                if (parentId != null && restricted.contains(parentId) && restricted.add(menu.getId())) {
                    changed = true;
                }
            }
        }
        return restricted;
    }
}
