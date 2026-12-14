package com.iot.platform.security;

import com.iot.platform.mapper.AdminPermMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 菜单权限点判定：按调用者的角色集合（JWT roles 声明）解析其授权菜单的权限标识，
 * 判断是否持有其中任一所需权限点。
 *
 * <p>数据口径与 admin-service 的 /me 一致（同一份 sys_role/sys_menu）：
 * 角色 → menu_ids → sys_menu.perm。功能授权（菜单是否可见、按钮是否可点）由 admin-service
 * 负责裁剪，本类只回答「这个角色集合是否持有某权限点」。</p>
 *
 * <p>查库异常时按拒绝处理（fail-closed），避免权限系统故障时误放行。</p>
 */
@Component
public class AdminPermChecker {

    private static final Logger log = LoggerFactory.getLogger(AdminPermChecker.class);

    private final AdminPermMapper permMapper;

    @Autowired
    public AdminPermChecker(AdminPermMapper permMapper) {
        this.permMapper = permMapper;
    }

    /**
     * 角色集合是否持有任一所需权限点。
     *
     * @param roles 调用者角色（JWT roles 声明，可为 null）
     * @param perms 所需权限点，任一命中即通过
     */
    public boolean hasAnyPerm(Object roles, Collection<String> perms) {
        List<String> roleCodes = toRoleCodes(roles);
        List<String> wanted = new ArrayList<String>();
        if (perms != null) {
            for (String perm : perms) {
                if (perm != null && !perm.trim().isEmpty()) {
                    wanted.add(perm.trim());
                }
            }
        }
        if (roleCodes.isEmpty() || wanted.isEmpty()) {
            return false;
        }
        try {
            List<String> found = permMapper.findPermsByRoles(roleCodes, wanted);
            return found != null && !found.isEmpty();
        } catch (RuntimeException e) {
            log.warn("Permission lookup failed for roles {} perms {}: {}",
                    roleCodes, wanted, e.getMessage());
            return false;
        }
    }

    /**
     * 判断某角色是否为调用者本人机构的管理员角色。
     *
     * <p>口径与 admin-service 的 AdminRoleInterceptor 一致：角色编码以 ORG_ADMIN_ 开头，
     * 且 sys_role.org_code 等于调用者机构码 —— 防止持有他机构管理员角色时越权命中。</p>
     *
     * <p>查库异常按拒绝处理（fail-closed）。</p>
     */
    public boolean isOrgAdminOf(String roleCode, String userOrgCode) {
        if (roleCode == null || userOrgCode == null) {
            return false;
        }
        String code = roleCode.trim();
        String org = userOrgCode.trim();
        if (code.isEmpty() || org.isEmpty()) {
            return false;
        }
        try {
            String roleOrg = permMapper.findOrgCodeByCode(code);
            return roleOrg != null && org.equals(roleOrg.trim());
        } catch (RuntimeException e) {
            log.warn("Org admin lookup failed for role {} org {}: {}", code, org, e.getMessage());
            return false;
        }
    }

    /** roles 属性转角色编码列表；支持 List 与逗号分隔字符串。 */
    private List<String> toRoleCodes(Object roles) {
        List<String> codes = new ArrayList<String>();
        if (roles instanceof Iterable<?> iterable) {
            for (Object role : iterable) {
                addCode(codes, role);
            }
        } else if (roles instanceof String text) {
            for (String part : text.split(",")) {
                addCode(codes, part);
            }
        }
        return codes;
    }

    private void addCode(List<String> codes, Object role) {
        if (role == null) {
            return;
        }
        String code = String.valueOf(role).trim();
        if (!code.isEmpty() && !codes.contains(code)) {
            codes.add(code);
        }
    }
}
