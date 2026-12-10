package com.iot.admin.parameter;

import com.iot.admin.common.AppException;
import com.iot.admin.mapper.OrgParameterMapper;
import com.iot.admin.mapper.ParameterMapper;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.product.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParameterServiceTest {

    @Mock
    private ParameterMapper parameterMapper;
    @Mock
    private OrgParameterMapper orgParameterMapper;
    @Mock
    private OrgRepository orgRepository;
    @Mock
    private ProductRepository productRepository;

    private ParameterService service;

    @BeforeEach
    void setUp() {
        service = new ParameterService(parameterMapper, orgParameterMapper, orgRepository, productRepository);
    }

    @Test
    void copyTemplatesToOrgInsertsOneRowPerTemplate() {
        when(parameterMapper.selectList(null)).thenReturn(Arrays.asList(template("010001", "1"),
                template("010006", "0")));
        when(orgParameterMapper.selectCount(any())).thenReturn(0L);

        service.copyTemplatesToOrg("org-1");

        verify(orgParameterMapper, times(2)).insert(any(OrgParameter.class));
    }

    @Test
    void copyTemplatesSkipsExistingRows() {
        when(parameterMapper.selectList(null)).thenReturn(Collections.singletonList(template("010001", "1")));
        when(orgParameterMapper.selectCount(any())).thenReturn(1L);

        service.copyTemplatesToOrg("org-1");

        verify(orgParameterMapper, never()).insert(any(OrgParameter.class));
    }

    @Test
    void lockedParameterCannotBeChanged() {
        Org org = org("org-1", "0001");
        when(orgRepository.findById("org-1")).thenReturn(java.util.Optional.of(org));
        when(parameterMapper.selectOne(any())).thenReturn(template("010001", "1"));

        assertThrows(AppException.class,
                () -> service.updateOrgValue("org-1", "010001", "否", "actor", null));
    }

    @Test
    void orgAdminCannotChangeOtherOrg() {
        Org org = org("org-2", "0002");
        when(orgRepository.findById("org-2")).thenReturn(java.util.Optional.of(org));

        assertThrows(AppException.class,
                () -> service.updateOrgValue("org-2", "010006", "x", "actor", "0001"));
        verify(orgParameterMapper, never()).updateById(any(OrgParameter.class));
    }

    @Test
    void effectiveValuePrefersDeepestOrgOverride() {
        Parameter parameter = template("010006", "0");
        when(parameterMapper.selectOne(any())).thenReturn(parameter);
        when(orgRepository.findByCodeIn(any())).thenReturn(Arrays.asList(
                org("org-1", "0001"), org("org-2", "000101")));
        OrgParameter root = row("org-1", "010006", "root-name");
        OrgParameter child = row("org-2", "010006", "child-name");
        when(orgParameterMapper.selectList(any())).thenReturn(Arrays.asList(root, child));

        Map<String, String> values = service.resolveEffective("000101", Collections.singletonList("010006"));

        assertEquals("child-name", values.get("010006"));
    }

    @Test
    void lockedParameterAlwaysUsesTemplateDefault() {
        Parameter locked = template("010001", "1");
        when(parameterMapper.selectOne(any())).thenReturn(locked);

        Map<String, String> values = service.resolveEffective("0001", Collections.singletonList("010001"));

        assertEquals("是", values.get("010001"));
    }

    @Test
    void missingParameterIsIgnored() {
        when(parameterMapper.selectOne(any())).thenReturn(null);

        Map<String, String> values = service.resolveEffective("0001", Collections.singletonList("missing"));

        assertTrue(values.isEmpty());
    }

    private Parameter template(String code, String isSystem) {
        Parameter parameter = new Parameter();
        parameter.setId("param-" + code);
        parameter.setCode(code);
        parameter.setModule("SYS");
        parameter.setName("name-" + code);
        parameter.setType(2);
        parameter.setDefaultValue("是");
        parameter.setIsSystem(Integer.valueOf(isSystem));
        return parameter;
    }

    private Org org(String id, String code) {
        Org org = new Org();
        org.setId(id);
        org.setCode(code);
        org.setName("org-" + code);
        return org;
    }

    private OrgParameter row(String orgId, String code, String value) {
        OrgParameter row = new OrgParameter();
        row.setId("row-" + orgId + "-" + code);
        row.setOrgId(orgId);
        row.setParameterCode(code);
        row.setValue(value);
        return row;
    }
}
