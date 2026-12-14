package com.iot.admin.org;

import com.iot.admin.common.AppException;
import com.iot.admin.parameter.ParameterService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 机构服务：6-2-2 编码规则与层级树。
 * 编码规则：一级 6 位，逐级 +2 位（8/10 位），最深 3 级；
 * 子编码必须以父编码为前缀。层级查询用编码前缀匹配，免递归。
 */
@Service
public class OrgService {

    /** 兼容历史引用；规则权威定义在 OrgCode。 */
    public static final int ROOT_CODE_LENGTH = OrgCode.ROOT_CODE_LENGTH;
    public static final int MAX_LEVEL = OrgCode.MAX_LEVEL;
    public static final int MAX_CODE_LENGTH = OrgCode.MAX_CODE_LENGTH;

    private final OrgRepository orgRepository;
    private final ParameterService parameterService;

    @Autowired
    public OrgService(OrgRepository orgRepository, ParameterService parameterService) {
        this.orgRepository = orgRepository;
        this.parameterService = parameterService;
    }

    /** 单测兼容构造器：不挂载参数复制。 */
    public OrgService(OrgRepository orgRepository) {
        this(orgRepository, null);
    }

    /** 校验编码格式与层级；不校验唯一性/父级存在性（由创建/更新流程负责）。 */
    public void validateCode(String code) {
        OrgCode.validate(code);
    }

    /** 由编码推导层级（1-3）。 */
    public int levelOf(String code) {
        return OrgCode.levelOf(code);
    }

    /** 由编码推导父编码；一级返回 null。 */
    public String parentCodeOf(String code) {
        return OrgCode.parentCodeOf(code);
    }

    /** 创建机构（不含位置信息；微信扫码开通链路沿用该签名）。 */
    public Org create(String code, String name, String leader, String phone, String sort) {
        return create(code, name, leader, phone, sort, null, null);
    }

    /** 创建机构，可同时记录所在位置经纬度（地图选点结果）。 */
    @Transactional
    public Org create(String code, String name, String leader, String phone, String sort,
                       String longitude, String latitude) {
        validateCode(code);
        if (orgRepository.findByCode(code).isPresent()) {
            throw AppException.conflict("org code already exists: " + code);
        }
        String parentCode = parentCodeOf(code);
        if (parentCode != null && !orgRepository.findByCode(parentCode).isPresent()) {
            throw AppException.badRequest("parent org not found: " + parentCode);
        }
        Org org = new Org();
        org.setCode(code);
        org.setName(name);
        org.setParentCode(parentCode);
        org.setLeader(leader);
        org.setPhone(phone);
        org.setLongitude(normalizeCoordinate(longitude, "longitude", -180, 180));
        org.setLatitude(normalizeCoordinate(latitude, "latitude", -90, 90));
        org.setSort(sort == null ? "0" : sort);
        Org saved = orgRepository.save(org);
        if (parameterService != null) {
            parameterService.copyTemplatesToOrg(saved.getId());
        }
        return saved;
    }

    /** 更新机构（不含位置信息）。 */
    public Org update(String id, String name, String leader, String phone, String sort, String status) {
        return update(id, name, leader, phone, sort, status, null, null);
    }

    /**
     * 更新机构（编码不可修改，层级语义绑定编码；改名/联系方式/排序/启停/位置）。
     *
     * <p>经纬度为 null 表示不修改（保持原值），空串表示清空。</p>
     */
    public Org update(String id, String name, String leader, String phone, String sort, String status,
                       String longitude, String latitude) {
        Org org = orgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org not found: " + id));
        if (name != null) {
            org.setName(name);
        }
        if (leader != null) {
            org.setLeader(leader);
        }
        if (phone != null) {
            org.setPhone(phone);
        }
        if (longitude != null) {
            org.setLongitude(normalizeCoordinate(longitude, "longitude", -180, 180));
        }
        if (latitude != null) {
            org.setLatitude(normalizeCoordinate(latitude, "latitude", -90, 90));
        }
        if (sort != null) {
            org.setSort(sort);
        }
        if (status != null && ("ENABLED".equals(status) || "DISABLED".equals(status))) {
            org.setStatus(status);
        }
        return orgRepository.save(org);
    }

    /** 删除机构：无子机构且无用户关联（经 AuthInternalClient 检查）方可删除。 */
    public void delete(String id, UserOrgChecker userOrgChecker) {
        Org org = orgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org not found: " + id));
        String code = org.getCode();
        List<Org> children = orgRepository.findByParentCode(code);
        if (!children.isEmpty()) {
            throw AppException.conflict("org has child orgs: " + code);
        }
        // 同前缀子孙（防御性，正常编码树下一级即子机构）
        List<Org> descendants = orgRepository.findByCodeStartingWith(code);
        if (descendants.size() > 1) {
            throw AppException.conflict("org has descendant orgs: " + code);
        }
        if (userOrgChecker != null && userOrgChecker.hasUsersUnder(code)) {
            throw AppException.conflict("org has bound users: " + code);
        }
        orgRepository.delete(org);
    }

    public List<Org> listAll() {
        List<Org> orgs = orgRepository.findAll();
        orgs.sort(Comparator.comparing(Org::getCode));
        return orgs;
    }

    /** 构建机构树（enabled 优先全量；节点含 children）。 */
    public List<Map<String, Object>> tree() {
        Map<String, Map<String, Object>> nodeByCode = new LinkedHashMap<String, Map<String, Object>>();
        for (Org org : listAll()) {
            Map<String, Object> node = new LinkedHashMap<String, Object>();
            node.put("id", org.getId());
            node.put("code", org.getCode());
            node.put("name", org.getName());
            node.put("parentCode", org.getParentCode());
            node.put("leader", org.getLeader());
            node.put("phone", org.getPhone());
            node.put("longitude", org.getLongitude());
            node.put("latitude", org.getLatitude());
            node.put("sort", org.getSort());
            node.put("status", org.getStatus());
            node.put("level", levelOf(org.getCode()));
            node.put("children", new ArrayList<Map<String, Object>>());
            nodeByCode.put(org.getCode(), node);
        }
        List<Map<String, Object>> roots = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> node : nodeByCode.values()) {
            String parentCode = (String) node.get("parentCode");
            Map<String, Object> parent = parentCode == null ? null : nodeByCode.get(parentCode);
            if (parent == null) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
                children.add(node);
            }
        }
        return roots;
    }

    /** 删除守护：检查某机构（含子机构前缀）下是否仍有用户。 */
    public interface UserOrgChecker {
        boolean hasUsersUnder(String orgCode);
    }

    /** 去除首尾空白；空白串归一为 null（未设置位置）。 */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 归一化经纬度：空白串 → null（未设置位置）；非数字或超出取值范围 → 直接拒绝，
     * 避免把坏坐标写进机构档案、进而让地图初始化报错。
     */
    private static String normalizeCoordinate(String value, String field, double min, double max) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(trimmed);
        } catch (NumberFormatException e) {
            throw AppException.badRequest(field + " 非法: " + trimmed);
        }
        if (parsed < min || parsed > max) {
            throw AppException.badRequest(field + " 超出范围: " + trimmed);
        }
        return trimmed;
    }
}
