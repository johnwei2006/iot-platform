package com.iot.admin.bootstrap;

import com.iot.admin.config.AdminProperties;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.menu.NonGrantableMenus;
import com.iot.admin.product.Product;
import com.iot.admin.product.ProductMenu;
import com.iot.admin.product.ProductMenuRepository;
import com.iot.admin.product.ProductRepository;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;

/**
 * 幂等初始化：根机构、SUPER_ADMIN 内置角色、系统管理菜单树、初始管理员账号
 * （经 auth-service 内部 API 创建，存在即跳过）。任一步失败仅告警，不阻断启动。
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";
    /** 历史内置机构管理员角色编码；已废除，启动时幂等清理（存量机构管理员需重新分配 ORG_ADMIN_<机构> 角色）。 */
    private static final String LEGACY_ROLE_ORG_ADMIN = "ORG_ADMIN";

    private final AdminProperties properties;
    private final OrgRepository orgRepository;
    private final MenuRepository menuRepository;
    private final RoleRepository roleRepository;
    private final AuthInternalClient authClient;
    private final ProductRepository productRepository;
    private final ProductMenuRepository productMenuRepository;
    private final ParameterService parameterService;

    @Autowired
    public DataInitializer(AdminProperties properties, OrgRepository orgRepository,
                           MenuRepository menuRepository, RoleRepository roleRepository,
                           AuthInternalClient authClient, ProductRepository productRepository,
                           ProductMenuRepository productMenuRepository,
                           ParameterService parameterService) {
        this.properties = properties;
        this.orgRepository = orgRepository;
        this.menuRepository = menuRepository;
        this.roleRepository = roleRepository;
        this.authClient = authClient;
        this.productRepository = productRepository;
        this.productMenuRepository = productMenuRepository;
        this.parameterService = parameterService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            initRootOrg();
            initMenus();
            ensureUserDeleteButton();
            ensureUserAccessMenus();
            ensureParameterMenus();
            ensureParameterCatalog();
            ensureSystemProductMenu();
            initIotMenus();
            ensureMessageManageMenus();
            initThreeLayerMenus();
            ensureStaticMenus();
            removeDataQueryMenu();
            removeAlarmMenus();
            removeGatewayRecordsMenu();
            removeTaskAndConflictMenus();
            initGatewayMenu();
            initSensorDataMenu();
            initAreaMenu();
            initVideoMenu();
            initProductionMenus();
            removeGatewaySensorDeviceMenus();
            enforceControlMenuComponent();
            consolidateControlMenus();
            reorderIotMenus();
            initAiProduct();
            initProductCatalog();
            removeLegacyIotButtons();
            ensureMenuIcons();
            initSuperAdminRole();
            removeLegacyOrgAdminRole();
            initAdminUser();
        } catch (Exception e) {
            log.warn("Bootstrap incomplete (will retry on next startup): {}", e.getMessage());
        }
    }

    private void initIotMenus() {
        if (menuRepository.findByPath("/iot").isPresent()) {
            return;
        }
        Menu iotDir = menu("物联网", Menu.TYPE_DIR, null, "/iot", null, null, "10");
        // 设备控制
        Menu controlMenu = menu("设备控制", Menu.TYPE_MENU, iotDir.getId(), "/iot/control",
                "iot/control/index", "iot:control:page", "76");
        button(controlMenu.getId(), "手动下发", "iot:control:issue");
        button(controlMenu.getId(), "规则新增", "iot:rule:create");
        button(controlMenu.getId(), "规则编辑", "iot:rule:edit");
        button(controlMenu.getId(), "规则启停", "iot:rule:toggle");
        button(controlMenu.getId(), "冲突校验", "iot:rule:check");
        // 消息中心
        menu("消息中心", Menu.TYPE_MENU, iotDir.getId(), "/iot/messages",
                "iot/messages/index", "iot:message:page", "90");
        log.info("Bootstrap iot menus created");
    }

    /** 消息管理：平台超管专属目录，含消息监控与消息统计两个二级菜单。 */
    private void ensureMessageManageMenus() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        java.util.Optional<Menu> dir = menuRepository.findByPath("/iot/message-manage");
        if (!dir.isPresent()) {
            dir = java.util.Optional.of(menu("消息管理", Menu.TYPE_DIR, iotDir.get().getId(),
                    "/iot/message-manage", null, null, "91"));
        }
        Menu messageManageDir = dir.get();
        String parentId = messageManageDir.getId();
        if (!menuRepository.findByPath("/iot/message-monitor").isPresent()) {
            menu("消息监控", Menu.TYPE_MENU, parentId, "/iot/message-monitor",
                    "iot/messages/monitor", "iot:message:monitor:page", "10");
        }
        if (!menuRepository.findByPath("/iot/message-statistics").isPresent()) {
            menu("消息统计", Menu.TYPE_MENU, parentId, "/iot/message-statistics",
                    "iot/messages/statistics", "iot:message:statistics:page", "20");
        }
        productRepository.findByCode("IOT").ifPresent(product -> bindMenuSubtree(product, messageManageDir));
    }

    /**
     * 用户访问管理：系统管理产品下的一级目录，排在产品管理之后，含两个二级菜单。
     * 旧 /system/access 迁移到新位置，角色与产品授权同步改指，幂等。
     */
    private void ensureUserAccessMenus() {
        java.util.Optional<Menu> systemDir = menuRepository.findByPath("/system");
        String systemDirId = systemDir.map(Menu::getId).orElse(null);
        java.util.Optional<Menu> dir = menuRepository.findByPath("/user-access");
        if (!dir.isPresent()) {
            dir = java.util.Optional.of(menu("用户访问管理", Menu.TYPE_DIR, systemDirId,
                    "/user-access", null, null, "60"));
            log.info("Bootstrap user-access directory created under system product");
        } else {
            Menu node = dir.get();
            boolean changed = false;
            if (systemDirId != null && !systemDirId.equals(node.getParentId())) {
                node.setParentId(systemDirId);
                changed = true;
            }
            if (!"60".equals(node.getSort())) {
                node.setSort("60");
                changed = true;
            }
            if (changed) {
                menuRepository.save(node);
                log.info("Bootstrap user-access directory moved under system product after product management");
            }
        }
        String parentId = dir.get().getId();
        java.util.Optional<Menu> records = menuRepository.findByPath("/user-access/records");
        if (!records.isPresent()) {
            records = java.util.Optional.of(menu("用户访问记录", Menu.TYPE_MENU, parentId,
                    "/user-access/records", "user-access/records/index",
                    "user-access:records:page", "10"));
            log.info("Bootstrap user access records menu created");
        }
        if (!menuRepository.findByPath("/user-access/logout").isPresent()) {
            menu("用户强制退出", Menu.TYPE_MENU, parentId, "/user-access/logout",
                    "user-access/force-logout/index", "user-access:logout:page", "20");
            log.info("Bootstrap force logout menu created");
        }

        java.util.Optional<Menu> old = menuRepository.findByPath("/system/access");
        if (!old.isPresent()) {
            return;
        }
        String oldId = old.get().getId();
        String newId = records.get().getId();
        if (!oldId.equals(newId)) {
            for (com.iot.admin.role.Role role : roleRepository.findAll()) {
                if (role.getMenuIds() != null && role.getMenuIds().contains(oldId)) {
                    java.util.List<String> ids = role.getMenuIds();
                    ids.replaceAll(id -> oldId.equals(id) ? newId : id);
                    roleRepository.save(role);
                }
            }
            for (com.iot.admin.product.ProductMenu relation
                    : productMenuRepository.findByMenuIds(java.util.List.of(oldId))) {
                if (productMenuRepository.findByProductIdAndMenuId(relation.getProductId(), newId).isPresent()) {
                    productMenuRepository.delete(relation);
                } else {
                    relation.setMenuId(newId);
                    productMenuRepository.save(relation);
                }
            }
        }
        menuRepository.delete(old.get());
        log.info("Bootstrap migrated legacy /system/access menu");
    }

    /** 参数管理：系统管理产品下的一级目录，排用户访问管理之后，含参数列表与机构参数。 */
    private void ensureParameterMenus() {
        java.util.Optional<Menu> systemDir = menuRepository.findByPath("/system");
        if (!systemDir.isPresent()) {
            return;
        }
        java.util.Optional<Menu> dir = menuRepository.findByPath("/system/parameter");
        if (!dir.isPresent()) {
            dir = java.util.Optional.of(menu("参数管理", Menu.TYPE_DIR, systemDir.get().getId(),
                    "/system/parameter", null, null, "70"));
            log.info("Bootstrap parameter directory created under system product");
        }
        String parentId = dir.get().getId();
        if (!menuRepository.findByPath("/system/parameter/list").isPresent()) {
            Menu listMenu = menu("参数列表", Menu.TYPE_MENU, parentId, "/system/parameter/list",
                    "system/parameter/list/index", "system:parameter:list:page", "10");
            buttonOnce(listMenu.getId(), "参数新增", "system:parameter:create");
            buttonOnce(listMenu.getId(), "参数编辑", "system:parameter:edit");
            buttonOnce(listMenu.getId(), "参数删除", "system:parameter:delete");
        }
        if (!menuRepository.findByPath("/system/parameter/org").isPresent()) {
            Menu orgMenu = menu("机构参数", Menu.TYPE_MENU, parentId, "/system/parameter/org",
                    "system/parameter/org/index", "system:parameter:org:page", "20");
            buttonOnce(orgMenu.getId(), "机构参数编辑", "system:parameter:org:edit");
        }
    }

    /** 参数模板与存量机构参数副本幂等补齐。 */
    private void ensureParameterCatalog() {
        parameterService.ensureSeed();
        parameterService.ensureAllOrgs();
    }

    /** 三层架构管理菜单（节点/传感器/控制设备），幂等：按 path 存在即跳过。 */
    private void initThreeLayerMenus() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        String parentId = iotDir.get().getId();
        if (menuRepository.findByPath("/iot/nodes").isPresent()) {
            return;
        }
        // 注意：此处不创建节点/传感器/控制设备的增删改按钮——增删改已迁到生产管理产品
        // （production:node:* / production:sensor:* / production:ctrldev:*），
        // 这里的历史按钮是僵尸权限点，由 removeLegacyIotButtons() 幂等清理。
        menu("节点管理", Menu.TYPE_MENU, parentId, "/iot/nodes",
                "iot/node/nodes", "iot:node:page", "72");
        menu("传感器管理", Menu.TYPE_MENU, parentId, "/iot/sensors",
                "iot/sensor/sensors", "iot:sensor:page", "73");
        menu("控制设备管理", Menu.TYPE_MENU, parentId, "/iot/control-devices",
                "iot/device/devices", "iot:device_ctrl:page", "74");
        log.info("Bootstrap three-layer menus created");
    }

    /** 网关管理菜单（列表 + 详情静态路由），幂等：按 path 存在即跳过菜单。 */
    private void initGatewayMenu() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        menuRepository.findByPath("/iot/gateways").orElseGet(() ->
                menu("网关管理", Menu.TYPE_MENU, iotDir.get().getId(), "/iot/gateways",
                        "iot/gateway/gateways", "iot:gateway:page", "71"));
        // 查看详情/认证记录/编辑网关为僵尸权限点，不创建（由 removeLegacyIotButtons() 清理存量）。
        log.info("Bootstrap gateway menu created");
    }

    /** 传感器数据菜单：图表/表格两个 Tab，组合管理为页面内隐藏路由。 */
    private void initSensorDataMenu() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        Menu dataMenu = menuRepository.findByPath("/iot/sensor-data").orElseGet(() ->
                menu("传感器数据", Menu.TYPE_MENU, iotDir.get().getId(), "/iot/sensor-data",
                        "iot/sensor-data/index", "iot:sensor_data:page", "75"));
        buttonOnce(dataMenu.getId(), "导出数据", "iot:sensor_data:export");
        buttonOnce(dataMenu.getId(), "组合管理", "iot:sensor_data:group");
        log.info("Bootstrap sensor-data menu created");
    }

    /** 兼容旧数据：设备控制菜单统一指向双 Tab 入口页。 */
    private void enforceControlMenuComponent() {
        menuRepository.findByPath("/iot/control").ifPresent(menu -> {
            if (!"iot/control/index".equals(menu.getComponent())) {
                menu.setComponent("iot/control/index");
                menuRepository.save(menu);
                log.info("Bootstrap control menu component migrated to iot/control/index");
            }
        });
    }

    /** 合并控制菜单：自动控制/控制记录并入设备控制，按钮权限迁移，幂等。 */
    private void consolidateControlMenus() {
        java.util.Optional<Menu> controlOpt = menuRepository.findByPath("/iot/control");
        if (!controlOpt.isPresent()) {
            return;
        }
        String controlId = controlOpt.get().getId();
        java.util.List<String> removedIds = new java.util.ArrayList<String>();
        for (String path : new String[] {"/iot/control/rules", "/iot/control/logs"}) {
            java.util.Optional<Menu> old = menuRepository.findByPath(path);
            if (!old.isPresent()) {
                continue;
            }
            String oldId = old.get().getId();
            removedIds.add(oldId);
            for (Menu child : menuRepository.findByParentId(oldId)) {
                child.setParentId(controlId);
                menuRepository.save(child);
            }
            for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(oldId))) {
                productMenuRepository.delete(relation);
            }
            menuRepository.delete(old.get());
            log.info("Bootstrap merged control menu: {}", path);
        }
        // 清理所有角色 menu_ids 中对已删除菜单的引用
        if (!removedIds.isEmpty()) {
            for (com.iot.admin.role.Role role : roleRepository.findAll()) {
                java.util.List<String> ids = role.getMenuIds();
                if (ids != null && ids.removeAll(removedIds)) {
                    roleRepository.save(role);
                }
            }
        }
    }

    /** 区域管理菜单：卫星地图多边形地块，幂等。 */
    private void initAreaMenu() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        menuRepository.findByPath("/iot/area").orElseGet(() ->
                menu("区域管理", Menu.TYPE_MENU, iotDir.get().getId(), "/iot/area",
                        "iot/area/index", "iot:area:page", "77"));
        // 新增/编辑/删除区域为僵尸权限点（页面未接权限控制），不创建（由 removeLegacyIotButtons() 清理存量）。
        log.info("Bootstrap area menu created");
    }

    /**
     * 视频管理菜单：视频设备列表 / 视频监控两个 Tab 的单页入口，幂等。
     *
     * <p>侧栏只渲染「产品目录 → 一级菜单」两级，做成 DIR 会让子菜单在侧栏点不到，
     * 故这里建成 /iot 的直接 MENU，页面内用 Tab 切换两个视图。
     */
    private void initVideoMenu() {
        java.util.Optional<Menu> iotDir = menuRepository.findByPath("/iot");
        if (!iotDir.isPresent()) {
            return;
        }
        menuRepository.findByPath("/iot/video").orElseGet(() ->
                menu("视频管理", Menu.TYPE_MENU, iotDir.get().getId(), "/iot/video",
                        "iot/video/index", "iot:video:page", "78"));
        log.info("Bootstrap video menu created");
    }

    /** 兼容旧数据：顶级 DIR 仍作为产品菜单树根节点保留。 */
    private void initProductDirs() {
        menuRepository.findByPath("/iot").ifPresent(existing -> {
            if ("云田".equals(existing.getName())) {
                existing.setName("物联网");
                menuRepository.save(existing);
            }
        });
        ensureProductDir("大屏", "/screen", "5");
        ensureProductDir("农事管理", "/farm", "20");
    }

    private void ensureProductDir(String name, String path, String sort) {
        if (!menuRepository.findByPath(path).isPresent()) {
            menu(name, Menu.TYPE_DIR, null, path, null, null, sort);
            log.info("Bootstrap product dir created: {}", name);
        }
    }

    /** 系统管理产品下的产品管理目录：原页面迁入“产品列表”，新增“机构产品”。 */
    private void ensureSystemProductMenu() {
        Menu systemDir = menuRepository.findByPath("/system").orElse(null);
        if (systemDir == null) {
            return;
        }
        java.util.Optional<Menu> existing = menuRepository.findByPath("/system/product");
        Menu dir;
        if (!existing.isPresent()) {
            dir = menu("产品管理", Menu.TYPE_DIR, systemDir.getId(), "/system/product",
                    null, null, "50");
            log.info("Bootstrap product directory created under system product");
        } else {
            dir = existing.get();
            if (!Menu.TYPE_DIR.equals(dir.getType())
                    || dir.getComponent() != null || dir.getPerm() != null) {
                // updateById 会忽略 null，必须用显式 SET 才能释放页面权限码。
                menuRepository.convertToDirectory(dir.getId());
                dir.setType(Menu.TYPE_DIR);
                dir.setComponent(null);
                dir.setPerm(null);
                log.info("Bootstrap product menu converted to directory");
            }
            if (!"50".equals(dir.getSort())) {
                dir.setSort("50");
                menuRepository.save(dir);
            }
        }
        String parentId = dir.getId();

        Menu listMenu = menuRepository.findByPath("/system/product/list").orElse(null);
        if (listMenu == null) {
            // 兼容其它残留页面仍占用 system:product:page 的情况，直接迁移该记录。
            java.util.Optional<Menu> permOwner = menuRepository.findByPerm("system:product:page");
            if (permOwner.isPresent() && !parentId.equals(permOwner.get().getId())) {
                listMenu = permOwner.get();
                listMenu.setName("产品列表");
                listMenu.setType(Menu.TYPE_MENU);
                listMenu.setParentId(parentId);
                listMenu.setPath("/system/product/list");
                listMenu.setComponent("system/product/list/index");
                listMenu.setPerm("system:product:page");
                listMenu.setSort("10");
            } else {
                listMenu = menu("产品列表", Menu.TYPE_MENU, parentId, "/system/product/list",
                        "system/product/list/index", "system:product:page", "10");
            }
            menuRepository.save(listMenu);
        } else if (!Menu.TYPE_MENU.equals(listMenu.getType())
                || !parentId.equals(listMenu.getParentId())
                || !"system/product/list/index".equals(listMenu.getComponent())
                || !"system:product:page".equals(listMenu.getPerm())) {
            listMenu.setType(Menu.TYPE_MENU);
            listMenu.setParentId(parentId);
            listMenu.setComponent("system/product/list/index");
            listMenu.setPerm("system:product:page");
            menuRepository.save(listMenu);
        }

        // 原产品页面按钮挂在目录上会被侧栏当成二级菜单：迁移到“产品列表”下。
        java.util.Map<String, String> legacyButtons = new java.util.LinkedHashMap<String, String>();
        legacyButtons.put("system:product:create", "产品新增");
        legacyButtons.put("system:product:edit", "产品编辑");
        legacyButtons.put("system:product:delete", "产品删除");
        legacyButtons.put("system:product:bind-menu", "产品菜单配置");
        for (java.util.Map.Entry<String, String> entry : legacyButtons.entrySet()) {
            java.util.Optional<Menu> button = menuRepository.findByPerm(entry.getKey());
            if (button.isPresent()) {
                Menu target = button.get();
                if (!listMenu.getId().equals(target.getParentId())) {
                    target.setParentId(listMenu.getId());
                    menuRepository.save(target);
                }
            } else {
                buttonOnce(listMenu.getId(), entry.getValue(), entry.getKey());
            }
        }

        Menu orgMenu = menuRepository.findByPath("/system/product/org").orElseGet(() ->
                menu("机构产品", Menu.TYPE_MENU, parentId, "/system/product/org",
                        "system/product/org/index", "system:product:org:page", "20"));
        buttonOnce(orgMenu.getId(), "机构产品编辑", "system:product:org:edit");
        buttonOnce(orgMenu.getId(), "机构产品删除", "system:product:org:delete");

        // 旧角色/产品授权指向原页面 id：补入两个子菜单，保持授权不丢失
        java.util.List<String> childIds = java.util.List.of(listMenu.getId(), orgMenu.getId());
        for (Role role : roleRepository.findAll()) {
            if (role.getMenuIds() == null || !role.getMenuIds().contains(parentId)) {
                continue;
            }
            java.util.List<String> ids = role.getMenuIds();
            for (String childId : childIds) {
                if (!ids.contains(childId)) {
                    ids.add(childId);
                }
            }
            roleRepository.save(role);
        }
        for (ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(parentId))) {
            for (String childId : childIds) {
                if (productMenuRepository.findByProductIdAndMenuId(relation.getProductId(), childId).isPresent()) {
                    continue;
                }
                ProductMenu childRelation = new ProductMenu();
                childRelation.setProductId(relation.getProductId());
                childRelation.setMenuId(childId);
                productMenuRepository.save(childRelation);
            }
        }
    }

    private void buttonOnce(String parentId, String name, String perm) {
        if (!menuRepository.findByPerm(perm).isPresent()) {
            button(parentId, name, perm);
        }
    }

    /**
     * AI 助手：独立产品（code=AI）+ 顶级目录 /ai + 两个一级菜单（AI 对话 / 知识库管理），幂等。
     *
     * <p>必须在 initProductCatalog() 之前调用：在其之后创建的菜单不会被 bindMenuSubtree 绑定到产品。
     * 与 sql/migrations/2026-12-15-iot-ai.sql 的种子数据等价。
     */
    private void initAiProduct() {
        if (!productRepository.findByCode("AI").isPresent()) {
            Product product = new Product();
            product.setId(java.util.UUID.randomUUID().toString());
            product.setCode("AI");
            product.setName("AI 助手");
            product.setDescription("按机构查询传感器与设备数据、控制设备，并基于企业知识库问答");
            product.setSort("40");
            product.setStatus("ENABLED");
            product.setBuiltIn(true);
            productRepository.save(product);
            log.info("Bootstrap AI product created");
        }
        ensureProductDir("AI 助手", "/ai", "40");
        java.util.Optional<Menu> dir = menuRepository.findByPath("/ai");
        if (!dir.isPresent()) {
            return;
        }
        menuRepository.findByPath("/ai/chat").orElseGet(() ->
                menu("AI 对话", Menu.TYPE_MENU, dir.get().getId(), "/ai/chat",
                        "ai/chat/index", "ai:chat:page", "10"));
        menuRepository.findByPath("/ai/knowledge").orElseGet(() ->
                menu("知识库管理", Menu.TYPE_MENU, dir.get().getId(), "/ai/knowledge",
                        "ai/knowledge/index", "ai:knowledge:page", "20"));
    }

    /**
     * 产品目录来自 006 changeset 的预置数据；这里幂等维护"产品 → 菜单树"范围。
     * 系统管理/物联网绑定对应 DIR 整棵子树；大屏/农事管理暂无菜单，保留产品空态。
     */
    private void initProductCatalog() {
        initProductDirs();
        java.util.Map<String, String> rootPathByCode = new java.util.HashMap<String, String>();
        rootPathByCode.put("SYS", "/system");
        rootPathByCode.put("IOT", "/iot");
        rootPathByCode.put("PRODUCTION", "/production");
        rootPathByCode.put("AI", "/ai");
        for (Product product : productRepository.findAll()) {
            java.util.Optional<Menu> root = menuRepository.findByPath(rootPathByCode.getOrDefault(product.getCode(), ""));
            if (!root.isPresent()) {
                continue;
            }
            bindMenuSubtree(product, root.get());
        }
    }

    /**
     * 静态业务页面同样登记为菜单节点（无 component，不生成动态路由），
     * 使侧栏图标统一来源于 sys_menu.icon。
     */
    private void ensureStaticMenus() {
        java.util.Optional<Menu> iot = menuRepository.findByPath("/iot");
        if (!iot.isPresent()) {
            return;
        }
        staticMenu(iot.get().getId(), "首页", "/home", "House", "5");
    }

    /** 生产管理：独立产品 + 生产入库菜单 + 网关管理目录及六个子菜单，幂等。 */
    private void initProductionMenus() {
        if (!productRepository.findByCode("PRODUCTION").isPresent()) {
            Product product = new Product();
            product.setId(java.util.UUID.randomUUID().toString());
            product.setCode("PRODUCTION");
            product.setName("生产管理");
            product.setDescription("设备生产入库、归属绑定与机构分配");
            product.setSort("30");
            product.setStatus("ENABLED");
            product.setBuiltIn(true);
            productRepository.save(product);
            log.info("Bootstrap production product created");
        }
        ensureProductDir("生产管理", "/production", "30");
        java.util.Optional<Menu> dir = menuRepository.findByPath("/production");
        if (!dir.isPresent()) {
            return;
        }
        Menu gatewayMenu = menuRepository.findByPath("/production/gateways").orElseGet(() ->
                menu("生产网关", Menu.TYPE_MENU, dir.get().getId(), "/production/gateways",
                        "production/gateway/gateways", "production:gateway:page", "10"));
        buttonOnce(gatewayMenu.getId(), "生产新增", "production:gateway:create");
        buttonOnce(gatewayMenu.getId(), "生产编辑", "production:gateway:edit");
        buttonOnce(gatewayMenu.getId(), "生产删除", "production:gateway:delete");
        buttonOnce(gatewayMenu.getId(), "分配机构", "production:gateway:assign");

        Menu nodeMenu = menuRepository.findByPath("/production/nodes").orElseGet(() ->
                menu("生产节点", Menu.TYPE_MENU, dir.get().getId(), "/production/nodes",
                        "production/node/nodes", "production:node:page", "20"));
        buttonOnce(nodeMenu.getId(), "生产新增", "production:node:create");
        buttonOnce(nodeMenu.getId(), "生产编辑", "production:node:edit");
        buttonOnce(nodeMenu.getId(), "生产删除", "production:node:delete");

        Menu sensorMenu = menuRepository.findByPath("/production/sensors").orElseGet(() ->
                menu("生产传感器", Menu.TYPE_MENU, dir.get().getId(), "/production/sensors",
                        "production/sensor/sensors", "production:sensor:page", "30"));
        buttonOnce(sensorMenu.getId(), "生产新增", "production:sensor:create");
        buttonOnce(sensorMenu.getId(), "生产编辑", "production:sensor:edit");
        buttonOnce(sensorMenu.getId(), "生产删除", "production:sensor:delete");

        Menu ctrlMenu = menuRepository.findByPath("/production/control-devices").orElseGet(() ->
                menu("生产控制设备", Menu.TYPE_MENU, dir.get().getId(), "/production/control-devices",
                        "production/device/control-devices", "production:ctrldev:page", "40"));
        buttonOnce(ctrlMenu.getId(), "生产新增", "production:ctrldev:create");
        buttonOnce(ctrlMenu.getId(), "生产编辑", "production:ctrldev:edit");
        buttonOnce(ctrlMenu.getId(), "生产删除", "production:ctrldev:delete");

        menuRepository.findByPath("/production/sensor-data").orElseGet(() ->
                menu("传感器数据", Menu.TYPE_MENU, dir.get().getId(), "/production/sensor-data",
                        "production/sensor/sensor-data", "production:sensor_data:page", "50"));

        Menu deviceControlMenu = menuRepository.findByPath("/production/device-control").orElseGet(() ->
                menu("设备控制", Menu.TYPE_MENU, dir.get().getId(), "/production/device-control",
                        "production/device/device-control", "production:device_control:page", "60"));
        buttonOnce(deviceControlMenu.getId(), "一键控制", "production:device_control:issue");

        Menu gwDir = menuRepository.findByPath("/production/gateway-manage").orElseGet(() ->
                menu("网关管理", Menu.TYPE_DIR, dir.get().getId(), "/production/gateway-manage", null, null, "25"));
        ensureGatewayMenu(gwDir, "生产网关", "/production/gateways", "production/gateway/gateways", "production:gateway:page", "10");
        ensureGatewayMenu(gwDir, "网关信息", "/production/gateway/info-config", "production/gateway/info-config", "gateway:info:page", "20");
        ensureGatewayMenu(gwDir, "网关配置", "/production/gateway/config", "production/gateway/config", "gateway:config:page", "25");
        ensureGatewayMenu(gwDir, "网关节点", "/production/gateway/nodes", "production/gateway/nodes", "gateway:node:page", "30");
        ensureGatewayMenu(gwDir, "网关任务", "/production/gateway/tasks", "production/gateway/tasks", "gateway:task:page", "60");

        Menu equipmentDir = menuRepository.findByPath("/production/equipment-manage").orElseGet(() ->
                menu("装备管理", Menu.TYPE_DIR, dir.get().getId(), "/production/equipment-manage", null, null, "35"));
        Menu equipmentTypeMenu = menuRepository.findByPath("/production/equipment-types").orElseGet(() ->
                menu("装备类型管理", Menu.TYPE_MENU, equipmentDir.getId(), "/production/equipment-types",
                        "production/equipment/equipment-types", "production:equipment_type:page", "10"));
        buttonOnce(equipmentTypeMenu.getId(), "查看", "production:equipment_type:view");
        buttonOnce(equipmentTypeMenu.getId(), "新增", "production:equipment_type:create");
        buttonOnce(equipmentTypeMenu.getId(), "编辑", "production:equipment_type:edit");
        buttonOnce(equipmentTypeMenu.getId(), "删除", "production:equipment_type:delete");
        Menu equipmentMenu = menuRepository.findByPath("/production/equipments").orElseGet(() ->
                menu("装备管理", Menu.TYPE_MENU, equipmentDir.getId(), "/production/equipments",
                        "production/equipment/equipments", "production:equipment:page", "20"));
        buttonOnce(equipmentMenu.getId(), "查看", "production:equipment:view");
        buttonOnce(equipmentMenu.getId(), "新增", "production:equipment:create");
        buttonOnce(equipmentMenu.getId(), "编辑", "production:equipment:edit");
        buttonOnce(equipmentMenu.getId(), "删除", "production:equipment:delete");
        initGatewayFirmwareUpgradeMenus(dir.get().getId());
        log.info("Bootstrap gateway management menus ensured");
    }

    /** 网关固件升级：/production 下的 DIR + 固件管理/升级管理/升级历史三个 MENU，幂等。 */
    private void initGatewayFirmwareUpgradeMenus(String productionRootId) {
        Menu upgradeDir = menuRepository.findByPath("/production/gateway-firmware-upgrade").orElseGet(() ->
                menu("网关固件升级", Menu.TYPE_DIR, productionRootId,
                        "/production/gateway-firmware-upgrade", null, null, "27"));

        Menu firmwareMenu = menuOnce(upgradeDir, "固件管理", "/production/gateway/firmware/firmwares",
                "production/gateway/firmware/firmwares", "production:gateway_firmware:firmware:page", "10");
        buttonOnce(firmwareMenu.getId(), "查看", "production:gateway_firmware:firmware:view");
        buttonOnce(firmwareMenu.getId(), "新增", "production:gateway_firmware:firmware:create");
        buttonOnce(firmwareMenu.getId(), "编辑", "production:gateway_firmware:firmware:edit");
        buttonOnce(firmwareMenu.getId(), "删除", "production:gateway_firmware:firmware:delete");

        Menu upgradeMenu = menuOnce(upgradeDir, "升级管理", "/production/gateway/firmware/upgrades",
                "production/gateway/firmware/upgrades", "production:gateway_firmware:upgrade:page", "20");
        buttonOnce(upgradeMenu.getId(), "升级下发", "production:gateway_firmware:upgrade:issue");

        Menu historyMenu = menuOnce(upgradeDir, "升级历史", "/production/gateway/firmware/upgrade-history",
                "production/gateway/firmware/upgrade-history", "production:gateway_firmware:history:page", "30");
        buttonOnce(historyMenu.getId(), "查看步骤", "production:gateway_firmware:history:view");
    }

    private Menu menuOnce(Menu parent, String name, String path, String component, String perm, String sort) {
        return menuRepository.findByPath(path).orElseGet(() ->
                menu(name, Menu.TYPE_MENU, parent.getId(), path, component, perm, sort));
    }

    private void ensureGatewayMenu(Menu parent, String name, String path, String component, String perm, String sort) {
        java.util.Optional<Menu> existing = menuRepository.findByPath(path);
        Menu node;
        if (existing.isPresent()) {
            node = existing.get();
            boolean dirty = false;
            if (!parent.getId().equals(node.getParentId())) {
                node.setParentId(parent.getId());
                dirty = true;
            }
            if (!name.equals(node.getName())) {
                node.setName(name);
                dirty = true;
            }
            if (dirty) {
                menuRepository.save(node);
            }
        } else {
            node = menu(name, Menu.TYPE_MENU, parent.getId(), path, component, perm, sort);
        }
        if (perm.endsWith(":page")) {
            String prefix = perm.substring(0, perm.length() - ":page".length());
            buttonOnce(node.getId(), "查看", prefix + ":view");
            buttonOnce(node.getId(), "下发配置", prefix + ":config");
            buttonOnce(node.getId(), "远程重启", prefix + ":reboot");
        }
    }

    /** 兼容旧数据：移除网关传感器/网关设备菜单及其授权，幂等。 */
    private void removeGatewaySensorDeviceMenus() {
        java.util.List<String> targets = new java.util.ArrayList<String>();
        for (String path : java.util.List.of("/production/gateway/sensors", "/production/gateway/devices")) {
            java.util.Optional<Menu> old = menuRepository.findByPath(path);
            if (!old.isPresent()) {
                continue;
            }
            targets.add(old.get().getId());
            for (Menu child : menuRepository.findByParentId(old.get().getId())) {
                targets.add(child.getId());
            }
        }
        for (String perm : java.util.List.of(
                "gateway:sensor:page", "gateway:sensor:view", "gateway:sensor:config", "gateway:sensor:reboot",
                "gateway:device:page", "gateway:device:view", "gateway:device:config", "gateway:device:reboot")) {
            menuRepository.findByPerm(perm).ifPresent(m -> {
                if (!targets.contains(m.getId())) {
                    targets.add(m.getId());
                }
            });
        }
        if (targets.isEmpty()) {
            return;
        }
        for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(targets)) {
            productMenuRepository.delete(relation);
        }
        for (com.iot.admin.role.Role role : roleRepository.findAll()) {
            if (role.getMenuIds() != null && role.getMenuIds().removeAll(targets)) {
                roleRepository.save(role);
            }
        }
        for (String id : targets) {
            menuRepository.findById(id).ifPresent(menuRepository::delete);
        }
        log.info("Bootstrap removed gateway sensor/device menus: {}", targets.size());
    }

    /** 兼容旧数据：移除已下线的数据查询菜单及其授权，幂等。 */
    private void removeDataQueryMenu() {
        java.util.Optional<Menu> old = menuRepository.findByPath("/data");
        if (!old.isPresent()) {
            return;
        }
        String oldId = old.get().getId();
        for (Menu child : menuRepository.findByParentId(oldId)) {
            menuRepository.delete(child);
        }
        for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(oldId))) {
            productMenuRepository.delete(relation);
        }
        for (com.iot.admin.role.Role role : roleRepository.findAll()) {
            if (role.getMenuIds() != null && role.getMenuIds().remove(oldId)) {
                roleRepository.save(role);
            }
        }
        menuRepository.delete(old.get());
        log.info("Bootstrap removed data query menu");
    }

    /** 兼容旧数据：移除告警中心与告警看板菜单及其授权，幂等。 */
    private void removeAlarmMenus() {
        for (String path : new String[] {"/iot/alarm", "/alarms"}) {
            java.util.Optional<Menu> old = menuRepository.findByPath(path);
            if (!old.isPresent()) {
                continue;
            }
            String oldId = old.get().getId();
            for (Menu child : menuRepository.findByParentId(oldId)) {
                menuRepository.delete(child);
            }
            for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(oldId))) {
                productMenuRepository.delete(relation);
            }
            for (com.iot.admin.role.Role role : roleRepository.findAll()) {
                if (role.getMenuIds() != null && role.getMenuIds().remove(oldId)) {
                    roleRepository.save(role);
                }
            }
            menuRepository.delete(old.get());
            log.info("Bootstrap removed alarm menu: {}", path);
        }
    }

    /** 兼容旧数据：网关认证记录并入网关管理，移除独立菜单及其授权，幂等。 */
    private void removeGatewayRecordsMenu() {
        java.util.Optional<Menu> old = menuRepository.findByPath("/gateway-records");
        if (!old.isPresent()) {
            return;
        }
        String oldId = old.get().getId();
        for (Menu child : menuRepository.findByParentId(oldId)) {
            menuRepository.delete(child);
        }
        for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(oldId))) {
            productMenuRepository.delete(relation);
        }
        for (com.iot.admin.role.Role role : roleRepository.findAll()) {
            if (role.getMenuIds() != null && role.getMenuIds().remove(oldId)) {
                roleRepository.save(role);
            }
        }
        menuRepository.delete(old.get());
        log.info("Bootstrap removed gateway records menu");
    }

    /** 兼容旧数据：移除任务按钮与冲突校验工具菜单及其授权，幂等。 */
    private void removeTaskAndConflictMenus() {
        java.util.List<String> targets = new java.util.ArrayList<String>();
        for (String perm : new String[] {"iot:task:assign", "iot:task:complete", "iot:conflict:check"}) {
            menuRepository.findByPerm(perm).ifPresent(m -> targets.add(m.getId()));
        }
        if (targets.isEmpty()) {
            return;
        }
        for (String id : targets) {
            for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(java.util.List.of(id))) {
                productMenuRepository.delete(relation);
            }
        }
        for (com.iot.admin.role.Role role : roleRepository.findAll()) {
            if (role.getMenuIds() != null && role.getMenuIds().removeAll(targets)) {
                roleRepository.save(role);
            }
        }
        for (String id : targets) {
            menuRepository.findById(id).ifPresent(menuRepository::delete);
        }
        log.info("Bootstrap removed task buttons and conflict-check menu: {}", targets.size());
    }

    /**
     * 清理物联网产品下的僵尸按钮权限点（菜单行 + 产品绑定 + 角色授权），幂等。
     *
     * <p>这批按钮是增删改功能迁到「生产管理」产品后遗留的历史节点，前端无任何引用，
     * 勾选也不解锁任何功能，却混在机构产品清单里被下发到角色授权树，
     * 使「角色菜单范围 = 被分配产品清单范围」失真。名单见 {@link NonGrantableMenus}。
     */
    private void removeLegacyIotButtons() {
        java.util.List<String> targets = new java.util.ArrayList<String>();
        for (Menu menu : menuRepository.findAll()) {
            String perm = menu.getPerm();
            if (perm != null && NonGrantableMenus.NON_GRANTABLE_PERMS.contains(perm)) {
                targets.add(menu.getId());
            }
        }
        if (targets.isEmpty()) {
            return;
        }
        for (com.iot.admin.product.ProductMenu relation : productMenuRepository.findByMenuIds(targets)) {
            productMenuRepository.delete(relation);
        }
        for (com.iot.admin.role.Role role : roleRepository.findAll()) {
            if (role.getMenuIds() != null && role.getMenuIds().removeAll(targets)) {
                roleRepository.save(role);
            }
        }
        for (String id : targets) {
            menuRepository.findById(id).ifPresent(menuRepository::delete);
        }
        log.info("Bootstrap removed legacy non-grantable iot buttons: {}", targets.size());
    }

    /** 兼容旧数据：设备控制紧跟传感器数据，区域管理顺延，消息中心置底，幂等。 */
    private void reorderIotMenus() {
        setMenuSort("/iot/control", "76");
        setMenuSort("/iot/area", "77");
        setMenuSort("/iot/video", "78");
        setMenuSort("/iot/messages", "90");
    }

    private void setMenuSort(String path, String sort) {
        menuRepository.findByPath(path).ifPresent(menu -> {
            if (!sort.equals(menu.getSort())) {
                menu.setSort(sort);
                menuRepository.save(menu);
            }
        });
    }

    private void staticMenu(String parentId, String name, String path, String icon, String sort) {
        if (menuRepository.findByPath(path).isPresent()) {
            return;
        }
        Menu node = new Menu();
        node.setParentId(parentId);
        node.setName(name);
        node.setType(Menu.TYPE_MENU);
        node.setPath(path);
        node.setIcon(icon);
        node.setSort(sort);
        menuRepository.save(node);
    }

    /** 预置图标仅在未配置时写入，超管可通过菜单管理随时覆盖。 */
    private void ensureMenuIcons() {
        java.util.Map<String, String> icons = new java.util.LinkedHashMap<String, String>();
        icons.put("/system", "Setting");
        icons.put("/system/org", "OfficeBuilding");
        icons.put("/system/user", "User");
        icons.put("/system/role", "Avatar");
        icons.put("/system/menu", "Menu");
        icons.put("/system/product", "Grid");
        icons.put("/system/product/list", "List");
        icons.put("/system/product/org", "OfficeBuilding");
        icons.put("/system/parameter", "Tickets");
        icons.put("/system/parameter/list", "Document");
        icons.put("/system/parameter/org", "OfficeBuilding");
        icons.put("/screen", "Monitor");
        icons.put("/iot", "Monitor");
        icons.put("/production", "Box");
        icons.put("/production/gateways", "Connection");
        icons.put("/production/nodes", "Cpu");
        icons.put("/production/sensors", "Odometer");
        icons.put("/production/control-devices", "SwitchButton");
        icons.put("/production/device-control", "SwitchButton");
        icons.put("/production/equipment-manage", "Tools");
        icons.put("/production/equipment-types", "Files");
        icons.put("/production/equipments", "Box");
        icons.put("/iot/control", "Cpu");
        icons.put("/iot/control/rules", "Timer");
        icons.put("/iot/control/logs", "Document");
        icons.put("/iot/messages", "ChatDotRound");
        icons.put("/iot/message-manage", "Monitor");
        icons.put("/iot/message-monitor", "DataLine");
        icons.put("/iot/message-statistics", "TrendCharts");
        icons.put("/iot/gateways", "Connection");
        icons.put("/iot/sensor-data", "DataLine");
        icons.put("/iot/area", "Location");
        icons.put("/iot/video", "VideoCamera");
        icons.put("/ai", "ChatDotRound");
        icons.put("/ai/chat", "ChatLineRound");
        icons.put("/ai/knowledge", "Collection");
        icons.put("/farm", "Sunny");
        icons.put("/home", "House");
        for (java.util.Map.Entry<String, String> entry : icons.entrySet()) {
            menuRepository.findByPath(entry.getKey()).ifPresent(menu -> {
                if (menu.getIcon() == null || menu.getIcon().trim().isEmpty()) {
                    menu.setIcon(entry.getValue());
                    menuRepository.save(menu);
                }
            });
        }
    }

    private void bindMenuSubtree(Product product, Menu menu) {
        if (!productMenuRepository.findByProductIdAndMenuId(product.getId(), menu.getId()).isPresent()) {
            ProductMenu relation = new ProductMenu();
            relation.setProductId(product.getId());
            relation.setMenuId(menu.getId());
            productMenuRepository.save(relation);
        }
        for (Menu child : menuRepository.findByParentId(menu.getId())) {
            bindMenuSubtree(product, child);
        }
    }

    private void initRootOrg() {
        String code = properties.getBootstrap().getRootOrgCode();
        if (!orgRepository.findByCode(code).isPresent()) {
            Org root = new Org();
            root.setCode(code);
            root.setName(properties.getBootstrap().getRootOrgName());
            orgRepository.save(root);
            log.info("Bootstrap root org created: {} {}", code, root.getName());
        }
    }

    private void initMenus() {
        if (menuRepository.findByPath("/system").isPresent()) {
            return;
        }
        Menu systemDir = menu("系统管理", Menu.TYPE_DIR, null, "/system", null, null, "99");
        // 机构管理
        Menu orgMenu = menu("机构管理", Menu.TYPE_MENU, systemDir.getId(), "/system/org",
                "system/org/index", "system:org:page", "10");
        button(orgMenu.getId(), "机构新增", "system:org:create");
        button(orgMenu.getId(), "机构编辑", "system:org:edit");
        button(orgMenu.getId(), "机构删除", "system:org:delete");
        // 用户管理
        Menu userMenu = menu("用户管理", Menu.TYPE_MENU, systemDir.getId(), "/system/user",
                "system/user/index", "system:user:page", "20");
        button(userMenu.getId(), "用户新增", "system:user:create");
        button(userMenu.getId(), "用户编辑", "system:user:edit");
        button(userMenu.getId(), "分配机构角色", "system:user:assign");
        button(userMenu.getId(), "重置密码", "system:user:reset-password");
        // 角色管理
        Menu roleMenu = menu("角色管理", Menu.TYPE_MENU, systemDir.getId(), "/system/role",
                "system/role/index", "system:role:page", "30");
        button(roleMenu.getId(), "角色新增", "system:role:create");
        button(roleMenu.getId(), "角色编辑", "system:role:edit");
        button(roleMenu.getId(), "角色删除", "system:role:delete");
        // 菜单管理
        Menu menuMenu = menu("菜单管理", Menu.TYPE_MENU, systemDir.getId(), "/system/menu",
                "system/menu/index", "system:menu:page", "40");
        button(menuMenu.getId(), "菜单新增", "system:menu:create");
        button(menuMenu.getId(), "菜单编辑", "system:menu:edit");
        button(menuMenu.getId(), "菜单删除", "system:menu:delete");
        log.info("Bootstrap system menus created");
    }

    /** 兼容旧库：用户管理页删除按钮幂等补齐，产品绑定由后续 initProductCatalog 完成。 */
    private void ensureUserDeleteButton() {
        java.util.Optional<Menu> userMenu = menuRepository.findByPath("/system/user");
        if (!userMenu.isPresent()) {
            return;
        }
        buttonOnce(userMenu.get().getId(), "删除用户", "system:user:delete");
    }

    private Menu menu(String name, String type, String parentId, String path,
                      String component, String perm, String sort) {
        Menu menu = new Menu();
        menu.setParentId(parentId);
        menu.setName(name);
        menu.setType(type);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setPerm(perm);
        menu.setSort(sort);
        return menuRepository.save(menu);
    }

    private void button(String parentId, String name, String perm) {
        Menu button = new Menu();
        button.setParentId(parentId);
        button.setName(name);
        button.setType(Menu.TYPE_BUTTON);
        button.setPerm(perm);
        menuRepository.save(button);
    }

    private void initSuperAdminRole() {
        Role role = roleRepository.findByCode(ROLE_SUPER_ADMIN).orElseGet(Role::new);
        role.setCode(ROLE_SUPER_ADMIN);
        role.setName("平台超级管理员");
        role.setOrgCode(null);
        role.setBuiltIn(true);
        ArrayList<String> allMenuIds = new ArrayList<String>();
        for (Menu m : menuRepository.findAll()) {
            allMenuIds.add(m.getId());
        }
        role.setMenuIds(allMenuIds);
        roleRepository.save(role);
    }

    /** 幂等清理历史内置 ORG_ADMIN 角色（机构归属现已由 org_code 列表达，每机构一个 ORG_ADMIN_<机构> 角色）。 */
    private void removeLegacyOrgAdminRole() {
        roleRepository.findByCode(LEGACY_ROLE_ORG_ADMIN)
                .filter(Role::isBuiltIn)
                .ifPresent((role) -> {
                    roleRepository.delete(role);
                    log.info("Bootstrap removed legacy built-in ORG_ADMIN role (reassign org admins to ORG_ADMIN_<org> roles)");
                });
    }

    private void initAdminUser() {
        String username = properties.getBootstrap().getAdminUsername();
        try {
            AuthInternalClient.UserSummary existing = null;
            AuthInternalClient.UserSummary legacy = null;
            for (AuthInternalClient.UserSummary user : authClient.listUsers()) {
                if (username.equals(user.getUsername())) {
                    existing = user;
                } else if (properties.getBootstrap().getLegacyAdminUsername().equals(user.getUsername())) {
                    legacy = user;
                }
            }
            // 旧 admin 账号幂等改名为 sysadmin：保留原口令与 token_version
            if (existing == null && legacy != null) {
                existing = authClient.updateUser(legacy.getId(), username, null, null);
                log.info("Bootstrap legacy admin renamed to {}", username);
            }
            if (existing == null) {
                existing = authClient.createUserWithSource(username, properties.getBootstrap().getAdminPassword(),
                        new ArrayList<String>(), "system", "SYSTEM");
                log.info("Bootstrap admin user created: {} (please change password at first login)",
                        username);
            }
            // 首次创建与后续启动都收敛角色/机构/数据权限，避免首启管理员无权限
            grantAdminIdentity(existing);
        } catch (Exception e) {
            log.warn("Bootstrap admin user not ready (auth-service unreachable?): {}", e.getMessage());
        }
    }

    /** 幂等确保初始管理员具备 SUPER_ADMIN 角色与根机构归属。 */
    private void grantAdminIdentity(AuthInternalClient.UserSummary user) {
        if (user.getRoles().contains(ROLE_SUPER_ADMIN) && user.getOrgId() != null) {
            return;
        }
        String rootOrgId = null;
        for (Org org : orgRepository.findAll()) {
            if (properties.getBootstrap().getRootOrgCode().equals(org.getCode())) {
                rootOrgId = org.getId();
            }
        }
        ArrayList<String> roles = new ArrayList<String>(user.getRoles());
        if (!roles.contains(ROLE_SUPER_ADMIN)) {
            roles.add(ROLE_SUPER_ADMIN);
        }
        authClient.updateUser(user.getId(), null, roles, null);
        authClient.syncIdentity(user.getId(), rootOrgId,
                properties.getBootstrap().getRootOrgCode());
        log.info("Bootstrap admin user synced: {}", user.getUsername());
    }
}
