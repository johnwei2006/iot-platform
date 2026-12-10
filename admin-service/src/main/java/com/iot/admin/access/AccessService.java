package com.iot.admin.access;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.mapper.UserAccessMapper;
import com.iot.admin.mapper.UserTokenSessionMapper;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 访问记录写入与分页查询；展示名称在查询时关联已有用户/机构/菜单数据补齐。 */
@Service
public class AccessService {

    private static final Logger log = LoggerFactory.getLogger(AccessService.class);

    private final UserAccessMapper mapper;
    private final UserTokenSessionMapper sessionMapper;
    private final MenuRepository menuRepository;
    private final OrgRepository orgRepository;
    private final AuthInternalClient authClient;
    private final IpAddressResolver ipAddressResolver;

    @Autowired
    public AccessService(UserAccessMapper mapper, UserTokenSessionMapper sessionMapper,
                         MenuRepository menuRepository, OrgRepository orgRepository,
                         AuthInternalClient authClient, IpAddressResolver ipAddressResolver) {
        this.mapper = mapper;
        this.sessionMapper = sessionMapper;
        this.menuRepository = menuRepository;
        this.orgRepository = orgRepository;
        this.authClient = authClient;
        this.ipAddressResolver = ipAddressResolver;
    }

    public void record(String userId, String orgCode, String menuId, String path, String ip) {
        record(userId, orgCode, menuId, path, ip, null);
    }

    /** 写失败仅告警：访问记录不能影响用户导航。 */
    public void record(String userId, String orgCode, String menuId, String path, String ip, String jti) {
        if (jti != null && !jti.isEmpty()) {
            try {
                authClient.touchSession(jti);
            } catch (Exception e) {
                log.warn("Touch token session failed: jti={} error={}", jti, e.getMessage());
            }
        }
        try {
            String resolvedMenuId = menuId;
            if ((resolvedMenuId == null || resolvedMenuId.isEmpty()) && path != null && !path.isEmpty()) {
                Optional<Menu> menu = menuRepository.findByPath(path);
                resolvedMenuId = menu.map(Menu::getId).orElse(null);
            }
            UserAccess access = new UserAccess();
            access.setId(UUID.randomUUID().toString());
            access.setUserId(userId);
            access.setOrgCode(orgCode);
            access.setMenuId(resolvedMenuId);
            access.setUserIp(ip);
            access.setAddress(ipAddressResolver.resolve(ip));
            access.setUpdatedTime(new Date());
            mapper.insert(access);
        } catch (Exception e) {
            log.warn("Persist user access failed: userId={} path={} error={}", userId, path, e.getMessage());
        }
    }

    public PageResult query(String menuId, String userId, Date from, Date to,
                            String orgScope, int pageNum, int pageSize) {
        LambdaQueryWrapper<UserAccess> wrapper = Wrappers.<UserAccess>lambdaQuery();
        if (menuId != null && !menuId.isEmpty()) {
            wrapper.eq(UserAccess::getMenuId, menuId);
        }
        if (userId != null && !userId.isEmpty()) {
            wrapper.eq(UserAccess::getUserId, userId);
        }
        if (from != null) {
            wrapper.ge(UserAccess::getUpdatedTime, from);
        }
        if (to != null) {
            wrapper.le(UserAccess::getUpdatedTime, to);
        }
        if (orgScope != null && !orgScope.isEmpty()) {
            wrapper.likeRight(UserAccess::getOrgCode, orgScope);
        }
        wrapper.orderByDesc(UserAccess::getUpdatedTime);

        Page<UserAccess> page = mapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<UserAccess> records = page.getRecords();
        enrich(records);
        return new PageResult(records, page.getTotal());
    }

    /** 强制退出列表：有效 JWT 会话一行一条，按机构范围隔离。 */
    public SessionsResult querySessions(String username, String orgScope, int pageNum, int pageSize) {
        long offset = (long) (Math.max(pageNum, 1) - 1) * pageSize;
        List<ForceLogoutSession> records = sessionMapper.selectSessions(username, orgScope, offset, pageSize);
        for (ForceLogoutSession session : records) {
            session.setAddress(ipAddressResolver.resolve(session.getUserIp()));
            if (session.getOrgCode() != null && !session.getOrgCode().isEmpty()) {
                session.setOrgName(orgRepository.findByCode(session.getOrgCode())
                        .map(Org::getName).orElse(null));
            }
        }
        return new SessionsResult(records, sessionMapper.countSessions(username, orgScope));
    }

    /** 整账号撤销：机构管理员只能踢本机构用户；经 HMAC 内部 API 递增 tokenVersion。 */
    public void forceLogout(String userId, HttpServletRequest http) {
        if (userId == null || userId.isEmpty()) {
            throw AppException.badRequest("userId is required");
        }
        if (!Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            String scope = (String) http.getAttribute("org");
            boolean allowed = false;
            for (AuthInternalClient.UserSummary user : authClient.listUsers()) {
                if (userId.equals(user.getId()) && scope != null && user.getOrgCode() != null
                        && user.getOrgCode().startsWith(scope)) {
                    allowed = true;
                    break;
                }
            }
            if (!allowed) {
                throw AppException.forbidden("用户超出当前机构管理范围");
            }
        }
        authClient.revoke(userId);
        AdminAuditLogger.success(http, "user.forceLogout", userId, "tokenVersion bumped");
    }

    /** 单会话撤销：机构管理员只能撤销本机构用户持有的会话。 */
    public void forceLogoutSession(String jti, HttpServletRequest http) {
        if (jti == null || jti.isEmpty()) {
            throw AppException.badRequest("jti is required");
        }
        UserTokenSession session = sessionMapper.selectById(jti);
        if (session == null) {
            throw AppException.notFound("token session not found: " + jti);
        }
        if (!Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            String scope = (String) http.getAttribute("org");
            if (scope == null || session.getOrgCode() == null || !session.getOrgCode().startsWith(scope)) {
                throw AppException.forbidden("用户超出当前机构管理范围");
            }
        }
        authClient.revokeSession(jti);
        AdminAuditLogger.success(http, "user.forceLogoutSession", session.getUserId(), "jti=" + jti);
    }

    private void enrich(List<UserAccess> records) {
        if (records.isEmpty()) {
            return;
        }
        Map<String, String> usernames = new HashMap<String, String>();
        try {
            for (AuthInternalClient.UserSummary user : authClient.listUsers()) {
                usernames.put(user.getId(), user.getUsername());
            }
        } catch (Exception e) {
            log.warn("Enrich access users failed: {}", e.getMessage());
        }

        Set<String> menuIds = new HashSet<String>();
        Set<String> orgCodes = new HashSet<String>();
        for (UserAccess record : records) {
            if (record.getUserId() != null) {
                record.setUsername(usernames.get(record.getUserId()));
            }
            if (record.getMenuId() != null && !record.getMenuId().isEmpty()) {
                menuIds.add(record.getMenuId());
            }
            if (record.getOrgCode() != null && !record.getOrgCode().isEmpty()) {
                orgCodes.add(record.getOrgCode());
            }
        }

        Map<String, String> menuNames = new HashMap<String, String>();
        for (Menu menu : menuRepository.findByIdIn(menuIds)) {
            menuNames.put(menu.getId(), menu.getName());
        }
        Map<String, String> orgNames = new HashMap<String, String>();
        for (String code : orgCodes) {
            Optional<Org> org = orgRepository.findByCode(code);
            orgNames.put(code, org.map(Org::getName).orElse(null));
        }
        for (UserAccess record : records) {
            record.setMenuName(menuNames.get(record.getMenuId()));
            record.setOrgName(orgNames.get(record.getOrgCode()));
        }
    }

    public static class PageResult {
        private final List<UserAccess> records;
        private final long total;

        public PageResult(List<UserAccess> records, long total) {
            this.records = records == null ? new ArrayList<UserAccess>() : records;
            this.total = total;
        }

        public List<UserAccess> getRecords() { return records; }
        public long getTotal() { return total; }
    }

    public static class SessionsResult {
        private final List<ForceLogoutSession> records;
        private final long total;

        public SessionsResult(List<ForceLogoutSession> records, long total) {
            this.records = records == null ? new ArrayList<ForceLogoutSession>() : records;
            this.total = total;
        }

        public List<ForceLogoutSession> getRecords() { return records; }
        public long getTotal() { return total; }
    }
}
