package com.iot.admin.access;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.mapper.UserAccessMapper;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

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
    private final MenuRepository menuRepository;
    private final OrgRepository orgRepository;
    private final AuthInternalClient authClient;
    private final IpAddressResolver ipAddressResolver;

    @Autowired
    public AccessService(UserAccessMapper mapper, MenuRepository menuRepository,
                         OrgRepository orgRepository, AuthInternalClient authClient,
                         IpAddressResolver ipAddressResolver) {
        this.mapper = mapper;
        this.menuRepository = menuRepository;
        this.orgRepository = orgRepository;
        this.authClient = authClient;
        this.ipAddressResolver = ipAddressResolver;
    }

    /** 写失败仅告警：访问记录不能影响用户导航。 */
    public void record(String userId, String orgCode, String menuId, String path, String ip) {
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
}
