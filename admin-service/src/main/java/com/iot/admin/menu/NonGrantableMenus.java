package com.iot.admin.menu;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 不可授权的僵尸按钮权限点。
 *
 * <p>这批按钮是功能迁移到「生产管理」产品后遗留在「物联网」产品下的历史节点：
 * 网关/节点/传感器/控制设备的增删改已迁到 {@code views/production/*}，
 * 对应权限点为 {@code production:gateway:*}、{@code production:node:*}、
 * {@code production:sensor:*}、{@code production:ctrldev:*}；
 * 而 {@code views/iot/*} 下的同名页面全部是只读列表/详情，前端没有任何一处
 * 引用下面这些权限点（grep v-permission 无命中）。
 *
 * <p>它们既不解锁任何功能，又混在机构产品清单里被下发到角色授权树，
 * 让「角色菜单范围 = 被分配产品清单范围」这条口径失真，因此：
 * <ul>
 *   <li>机构产品菜单上限（{@code ProductService.allowedMenuIdsForOrg}）剔除；</li>
 *   <li>角色授权校验（{@code RoleController.enforceProductCap}）静默剔除；</li>
 *   <li>启动时由 {@code DataInitializer} 幂等删除存量菜单行与产品绑定。</li>
 * </ul>
 *
 * <p>按 perm 识别而非硬编码 id：各环境 sys_menu 主键不同，perm 才是稳定契约。
 */
@Component
public class NonGrantableMenus {

    /** 不可授权的按钮权限点（sys_menu.perm）。 */
    public static final List<String> NON_GRANTABLE_PERMS = List.of(
            // 网关管理：查看详情 / 认证记录 / 编辑网关
            "iot:gateway:view", "iot:gateway:records", "iot:gateway:edit",
            // 节点管理：节点新增 / 节点编辑 / 节点删除
            "iot:node:create", "iot:node:edit", "iot:node:delete",
            // 传感器管理：传感器新增 / 传感器编辑 / 传感器删除
            "iot:sensor:create", "iot:sensor:edit", "iot:sensor:delete",
            // 控制设备管理：设备新增 / 设备编辑 / 设备删除 / 设备下发
            "iot:device_ctrl:create", "iot:device_ctrl:edit",
            "iot:device_ctrl:delete", "iot:device_ctrl:issue",
            // 设备控制：组合执行 / 查看记录
            "iot:control:group", "iot:controllog:page",
            // 区域管理：新增区域 / 编辑区域 / 删除区域
            "iot:area:create", "iot:area:edit", "iot:area:delete");

    private final MenuRepository menuRepository;

    @Autowired
    public NonGrantableMenus(MenuRepository menuRepository) {
        this.menuRepository = menuRepository;
    }

    /** 不可授权权限点对应的菜单 id 集合（sys_menu 中 perm 命中的行）。 */
    public Set<String> restrictedMenuIds() {
        Set<String> ids = new LinkedHashSet<String>();
        for (Menu menu : menuRepository.findAll()) {
            String perm = menu.getPerm();
            if (perm != null && NON_GRANTABLE_PERMS.contains(perm)) {
                ids.add(menu.getId());
            }
        }
        return ids;
    }
}
