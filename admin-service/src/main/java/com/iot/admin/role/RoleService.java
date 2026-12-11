package com.iot.admin.role;

import com.iot.admin.common.AppException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 角色服务：菜单授权。
 * 角色归属机构由 org_code 列表达（NULL = 平台级角色，如内置 SUPER_ADMIN）；
 * 机构管理员角色以 code = ORG_ADMIN_<机构编码> + org_code 双写标识，见 syncOrgAdminRole。
 */
@Service
public class RoleService {

    /** 内置平台超管角色编码。 */
    public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";
    /** 机构管理员角色编码：ORG_ADMIN_<机构编码>（每机构一个，org_code 双写归属）。 */
    public static final String ROLE_ORG_ADMIN = "ORG_ADMIN";
    public static final String ORG_ADMIN_ROLE_PREFIX = ROLE_ORG_ADMIN + "_";

    private final RoleRepository roleRepository;

    @Autowired
    public RoleService(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    /** 创建角色；orgCode 为归属机构编码（NULL = 平台级角色）。 */
    public Role create(String code, String name, List<String> menuIds, String orgCode) {
        if (roleRepository.findByCode(code).isPresent()) {
            throw AppException.conflict("role code already exists: " + code);
        }
        Role role = new Role();
        role.setCode(code);
        role.setName(name);
        role.setMenuIds(menuIds);
        role.setOrgCode(orgCode);
        return roleRepository.save(role);
    }

    /** 更新角色：内置角色仅允许改名与启停（菜单授权锁定）；orgCode 创建后不可变。 */
    public Role update(String id, String name, List<String> menuIds, String status) {
        Role role = requireRole(id);
        if (role.isBuiltIn() && menuIds != null) {
            throw AppException.forbidden("built-in role is locked: " + role.getCode());
        }
        if (menuIds != null) {
            role.setMenuIds(menuIds);
        }
        if (name != null) {
            role.setName(name);
        }
        if (status != null && ("ENABLED".equals(status) || "DISABLED".equals(status))) {
            role.setStatus(status);
        }
        return roleRepository.save(role);
    }

    /** 删除角色（内置角色不可删）。 */
    public void delete(String id) {
        Role role = requireRole(id);
        if (role.isBuiltIn()) {
            throw AppException.forbidden("built-in role cannot be deleted: " + role.getCode());
        }
        roleRepository.delete(role);
    }

    public List<Role> listAll() {
        return roleRepository.findAll();
    }

    public Optional<Role> findById(String id) {
        return roleRepository.findById(id);
    }

    public List<Role> findByCodes(List<String> codes) {
        return roleRepository.findByCodes(codes);
    }

    /** 查找机构专属管理员角色（ORG_ADMIN_<机构编码>）；不存在返回 empty。 */
    public Optional<Role> findOrgAdminRole(String orgCode) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            return Optional.empty();
        }
        return roleRepository.findByCode(ORG_ADMIN_ROLE_PREFIX + orgCode.trim());
    }

    /**
     * 机构专属管理员角色 upsert（幂等）：code = ORG_ADMIN_<机构编码>、org_code = 机构编码，
     * 菜单权限 = 机构已分配产品的菜单并集；重复调用更新菜单与名称。
     */
    public Role syncOrgAdminRole(String orgCode, String orgName, Set<String> menuIds) {
        if (orgCode == null || orgCode.trim().isEmpty()) {
            throw AppException.badRequest("org code is required to sync org admin role");
        }
        String trimmed = orgCode.trim();
        String code = ORG_ADMIN_ROLE_PREFIX + trimmed;
        Role role = roleRepository.findByCode(code).orElseGet(Role::new);
        if (role.getId() == null || role.getId().isEmpty()) {
            role.setCode(code);
            role.setOrgCode(trimmed);
            role.setBuiltIn(false);
            role.setStatus("ENABLED");
        }
        role.setName(orgAdminRoleName(trimmed, orgName));
        role.setMenuIds(menuIds == null ? new ArrayList<String>() : new ArrayList<String>(menuIds));
        return roleRepository.save(role);
    }

    private String orgAdminRoleName(String orgCode, String orgName) {
        String base = orgName == null || orgName.trim().isEmpty() ? "机构" + orgCode : orgName.trim();
        return base + "管理员";
    }

    private Role requireRole(String id) {
        return roleRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("role not found: " + id));
    }
}
