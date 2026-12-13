package com.iot.admin.parameter;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.admin.common.AppException;
import com.iot.admin.mapper.OrgParameterMapper;
import com.iot.admin.mapper.ParameterMapper;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgCode;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.product.Product;
import com.iot.admin.product.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 参数模板、机构参数复制/编辑与按机构继承链解析有效值。 */
@Service
public class ParameterService {

    private static final Logger log = LoggerFactory.getLogger(ParameterService.class);

    /** 截图预置参数；旧产品名映射到当前 sys_product 编码 */
    private static final String[][] SEED = {
            {"SYS", "010001", "是否支持创建下级机构", "0", "是", "1"},
            {"SYS", "010002", "是否可切换下级机构", "0", "是", "1"},
            {"SYS", "010005", "传感器数据显示精度", "1", "2", "0"},
            {"SYS", "010006", "平台名称", "2", "物联网管理平台", "0"},
            {"SYS", "010007", "系统图标", "4", "defaultLogo.png", "0"},
            {"SYS", "010009", "是否支持下级机构修改参数", "0", "是", "1"},
            {"SYS", "010010", "定制页面-种植一张图", "2", "/page-plant", "0"},
            {"SYS", "010011", "定制页面-遥感一张图", "2", "/standard-page", "0"},
            {"SCREEN", "010012", "气象详情地址", "2", "/weather", "0"},
            {"SCREEN", "010013", "是否支持手机号注册", "0", "是", "0"},
            {"SCREEN", "010014", "是否必须使用邀请码", "0", "是", "0"},
            {"SCREEN", "010015", "是否显示传感器告警", "0", "是", "0"},
            {"PRODUCTION", "020001", "地图缩放级别", "5", "16", "0"},
    };

    private final ParameterMapper parameterMapper;
    private final OrgParameterMapper orgParameterMapper;
    private final OrgRepository orgRepository;
    private final ProductRepository productRepository;

    @Autowired
    public ParameterService(ParameterMapper parameterMapper, OrgParameterMapper orgParameterMapper,
                            OrgRepository orgRepository, ProductRepository productRepository) {
        this.parameterMapper = parameterMapper;
        this.orgParameterMapper = orgParameterMapper;
        this.orgRepository = orgRepository;
        this.productRepository = productRepository;
    }

    /** 参数模板分页（名称模糊 + 产品精确）；产品名在 Java 侧补齐，避免跨表排序规则问题。 */
    public PageResult<Parameter> listTemplates(String name, String module, int pageNum, int pageSize) {
        LambdaQueryWrapper<Parameter> wrapper = Wrappers.<Parameter>lambdaQuery();
        if (name != null && !name.isEmpty()) {
            wrapper.like(Parameter::getName, name);
        }
        if (module != null && !module.isEmpty()) {
            wrapper.eq(Parameter::getModule, module);
        }
        wrapper.orderByAsc(Parameter::getCode);
        Page<Parameter> page = parameterMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        enrichModuleNames(page.getRecords());
        return new PageResult<Parameter>(page.getRecords(), page.getTotal());
    }

    public Parameter createTemplate(String module, String code, String name, Integer type,
                                    String defaultValue, Integer isSystem) {
        if (code == null || code.trim().isEmpty() || name == null || name.trim().isEmpty()
                || defaultValue == null || module == null || module.trim().isEmpty()) {
            throw AppException.badRequest("module, code, name and defaultValue are required");
        }
        if (findTemplate(code).isPresent()) {
            throw AppException.conflict("parameter code already exists: " + code);
        }
        Parameter parameter = new Parameter();
        parameter.setId(UUID.randomUUID().toString());
        parameter.setModule(module.trim());
        parameter.setCode(code.trim());
        parameter.setName(name.trim());
        parameter.setType(type == null ? Integer.valueOf(0) : type);
        parameter.setDefaultValue(defaultValue);
        parameter.setIsSystem(isSystem == null ? Integer.valueOf(0) : isSystem);
        parameterMapper.insert(parameter);
        return parameter;
    }

    public Parameter updateTemplate(String id, String module, String name, Integer type,
                                    String defaultValue, Integer isSystem) {
        Parameter parameter = parameterMapper.selectById(id);
        if (parameter == null) {
            throw AppException.notFound("parameter not found: " + id);
        }
        if (module != null && !module.isEmpty()) parameter.setModule(module);
        if (name != null && !name.isEmpty()) parameter.setName(name);
        if (type != null) parameter.setType(type);
        if (defaultValue != null) parameter.setDefaultValue(defaultValue);
        if (isSystem != null) parameter.setIsSystem(isSystem);
        parameterMapper.updateById(parameter);
        return parameter;
    }

    /** 删除模板时同时清掉机构副本，防止孤儿行。 */
    @Transactional
    public void deleteTemplate(String id) {
        Parameter parameter = parameterMapper.selectById(id);
        if (parameter == null) {
            return;
        }
        orgParameterMapper.delete(new LambdaQueryWrapper<OrgParameter>()
                .eq(OrgParameter::getParameterCode, parameter.getCode()));
        parameterMapper.deleteById(id);
    }

    /** 幂等补种截图示例参数。 */
    public void ensureSeed() {
        for (String[] row : SEED) {
            try {
                if (findTemplate(row[1]).isPresent()) {
                    continue;
                }
                Parameter parameter = new Parameter();
                parameter.setId("param-" + row[1]);
                parameter.setModule(row[0]);
                parameter.setCode(row[1]);
                parameter.setName(row[2]);
                parameter.setType(Integer.valueOf(row[3]));
                parameter.setDefaultValue(row[4]);
                parameter.setIsSystem(Integer.valueOf(row[5]));
                parameterMapper.insert(parameter);
                log.info("Bootstrap parameter seeded: code={}", row[1]);
            } catch (Exception e) {
                log.warn("Bootstrap parameter seed failed: code={} error={}", row[1], e.getMessage());
            }
        }
    }

    /** 新建机构时复制全部模板；已有副本跳过。 */
    @Transactional
    public void copyTemplatesToOrg(String orgId) {
        if (orgId == null || orgId.isEmpty()) {
            return;
        }
        Org org = orgRepository.findById(orgId).orElse(null);
        String orgCode = org == null ? null : org.getCode();
        for (Parameter parameter : parameterMapper.selectList(null)) {
            Long exists = orgParameterMapper.selectCount(new LambdaQueryWrapper<OrgParameter>()
                    .eq(OrgParameter::getOrgId, orgId)
                    .eq(OrgParameter::getParameterCode, parameter.getCode()));
            if (exists != null && exists > 0L) {
                continue;
            }
            OrgParameter copy = new OrgParameter();
            copy.setId(UUID.randomUUID().toString());
            copy.setOrgId(orgId);
            copy.setOrgCode(orgCode);
            copy.setParameterCode(parameter.getCode());
            copy.setModule(parameter.getModule());
            copy.setValue(parameter.getDefaultValue() == null ? "" : parameter.getDefaultValue());
            orgParameterMapper.insert(copy);
        }
    }

    /** 删除机构时清理其机构参数副本（sys_parameter_org 无外键，需应用层级联删除）。 */
    @Transactional
    public void clearOrgParameters(String orgId) {
        if (orgId == null || orgId.isEmpty()) {
            return;
        }
        orgParameterMapper.delete(new LambdaQueryWrapper<OrgParameter>()
                .eq(OrgParameter::getOrgId, orgId));
    }

    /** 存量机构补齐参数副本（启动幂等）。 */
    public void ensureAllOrgs() {
        for (Org org : orgRepository.findAll()) {
            try {
                copyTemplatesToOrg(org.getId());
            } catch (Exception e) {
                log.warn("Bootstrap org parameter copy failed: orgId={} error={}", org.getId(), e.getMessage());
            }
        }
    }

    /** 机构参数分页；orgScope 为 null 表示平台超管，否则仅本机构及下级编码前缀。 */
    public PageResult<OrgParameterView> listOrgParameters(String orgScope, String module,
                                                           String name, int pageNum, int pageSize) {
        long offset = (long) Math.max(pageNum, 1) - 1;
        List<OrgParameterView> records = orgParameterMapper.selectOrgPage(
                orgScope, module, name, offset * pageSize, pageSize);
        long total = orgParameterMapper.countOrgPage(orgScope, module, name);
        enrichModuleNames(records);
        return new PageResult<OrgParameterView>(records, total);
    }

    /** 修改机构参数值：跨机构拒绝；系统级参数锁定不可改。 */
    @Transactional
    public void updateOrgValue(String orgId, String code, String value, String actor, String orgScope) {
        Org org = orgRepository.findById(orgId)
                .orElseThrow(() -> AppException.notFound("org not found: " + orgId));
        if (orgScope != null && !orgScope.isEmpty()
                && (org.getCode() == null || !org.getCode().startsWith(orgScope))) {
            throw AppException.forbidden("org is outside current scope");
        }
        Parameter parameter = findTemplate(code)
                .orElseThrow(() -> AppException.notFound("parameter not found: " + code));
        if (Integer.valueOf(1).equals(parameter.getIsSystem())) {
            throw AppException.conflict("system parameter is locked: " + code);
        }
        OrgParameter row = orgParameterMapper.selectOne(new LambdaQueryWrapper<OrgParameter>()
                .eq(OrgParameter::getOrgId, orgId)
                .eq(OrgParameter::getParameterCode, code));
        if (row == null) {
            throw AppException.notFound("org parameter not found: " + orgId + "/" + code);
        }
        row.setValue(value == null ? "" : value);
        row.setUpdatedBy(actor);
        orgParameterMapper.updateById(row);
    }

    /**
     * 按机构编码继承链解析有效值：从根到当前机构逐级查找最近覆盖值，
     * 系统级参数强制使用模板默认值；未命中时回退模板默认值。
     */
    public Map<String, String> resolveEffective(String orgCode, List<String> codes) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        if (codes == null || codes.isEmpty()) {
            return result;
        }
        List<String> prefixes = prefixes(orgCode);
        List<String> orgIds = prefixes.isEmpty()
                ? Collections.<String>emptyList()
                : orgIdsByCodes(prefixes);
        for (String code : codes) {
            Optional<Parameter> template = findTemplate(code);
            if (!template.isPresent()) {
                continue;
            }
            Parameter definition = template.get();
            if (Integer.valueOf(1).equals(definition.getIsSystem())) {
                result.put(code, definition.getDefaultValue());
                continue;
            }
            String effective = definition.getDefaultValue();
            if (!orgIds.isEmpty()) {
                List<OrgParameter> rows = orgParameterMapper.selectList(
                        new LambdaQueryWrapper<OrgParameter>()
                                .in(OrgParameter::getOrgId, orgIds)
                                .eq(OrgParameter::getParameterCode, code));
                Map<String, String> valueByOrgId = new HashMap<String, String>();
                for (OrgParameter row : rows) {
                    valueByOrgId.put(row.getOrgId(), row.getValue());
                }
                // prefixes 由短到长，后者覆盖前者
                for (String orgId : orgIds) {
                    if (valueByOrgId.containsKey(orgId)) {
                        effective = valueByOrgId.get(orgId);
                    }
                }
            }
            result.put(code, effective == null ? "" : effective);
        }
        return result;
    }

    private Optional<Parameter> findTemplate(String code) {
        if (code == null || code.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(parameterMapper.selectOne(new LambdaQueryWrapper<Parameter>()
                .eq(Parameter::getCode, code)));
    }

    /** 6/8/10 位机构编码前缀，按继承顺序由短到长。 */
    private List<String> prefixes(String orgCode) {
        return OrgCode.prefixes(orgCode);
    }

    private List<String> orgIdsByCodes(List<String> codes) {
        Map<String, String> idByCode = new HashMap<String, String>();
        for (Org org : orgRepository.findByCodeIn(codes)) {
            idByCode.put(org.getCode(), org.getId());
        }
        List<String> ids = new ArrayList<String>();
        for (String code : codes) {
            String id = idByCode.get(code);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    private void enrichModuleNames(List<? extends Object> rows) {
        Map<String, String> names = new HashMap<String, String>();
        for (Product product : productRepository.findAll()) {
            names.put(product.getCode(), product.getName());
        }
        for (Object row : rows) {
            if (row instanceof Parameter) {
                Parameter parameter = (Parameter) row;
                parameter.setModuleName(names.get(parameter.getModule()));
            } else if (row instanceof OrgParameterView) {
                OrgParameterView view = (OrgParameterView) row;
                view.setModuleName(names.get(view.getModule()));
            }
        }
    }

    public static class PageResult<T> {
        private final List<T> records;
        private final long total;

        public PageResult(List<T> records, long total) {
            this.records = records == null ? new ArrayList<T>() : records;
            this.total = total;
        }

        public List<T> getRecords() { return records; }
        public long getTotal() { return total; }
    }
}
