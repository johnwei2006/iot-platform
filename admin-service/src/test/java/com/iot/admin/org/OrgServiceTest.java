package com.iot.admin.org;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class OrgServiceTest {

    @Mock
    private OrgRepository orgRepository;
    @Mock
    private OrgService.UserOrgChecker userOrgChecker;

    private OrgService orgService;

    @BeforeEach
    public void setUp() {
        orgService = new OrgService(orgRepository);
    }

    private Org org(String code, String name) {
        Org o = new Org();
        o.setId("id-" + code);
        o.setCode(code);
        o.setName(name);
        o.setParentCode(orgService.parentCodeOf(code));
        return o;
    }

    @Test
    public void codeValidationAndHierarchy() {
        orgService.validateCode("000001");
        orgService.validateCode("00000101");
        orgService.validateCode("0000010103");
        orgService.validateCode("0000010105");

        assertEquals(1, orgService.levelOf("000001"));
        assertEquals(2, orgService.levelOf("00000101"));
        assertEquals(3, orgService.levelOf("0000010103"));
        assertEquals(3, orgService.levelOf("0000010105"));
        assertNull(orgService.parentCodeOf("000001"));
        assertEquals("000001", orgService.parentCodeOf("00000101"));
        assertEquals("00000101", orgService.parentCodeOf("0000010103"));

        try {
            orgService.validateCode("001");
            fail("too short should be rejected");
        } catch (AppException e) { /* expected */ }
        try {
            orgService.validateCode("0001");
            fail("old 4-digit root should be rejected");
        } catch (AppException e) { /* expected */ }
        // 格式合法但父级未创建的情况由 create 流程校验（见 createRejectsMissingParent）
        orgService.validateCode("00000112");
        try {
            orgService.validateCode("000001010101");
            fail("exceeds max depth should be rejected");
        } catch (AppException e) { /* expected */ }
        try {
            orgService.validateCode("000a01");
            fail("non-digit should be rejected");
        } catch (AppException e) { /* expected */ }
    }

    @Test
    public void createRequiresParentExistence() {
        when(orgRepository.findByCode("000001"))
                .thenReturn(Optional.of(org("000001", "总部")));
        when(orgRepository.findByCode("00000102")).thenReturn(Optional.empty());
        when(orgRepository.save(any(Org.class))).thenAnswer(inv -> inv.getArgument(0));

        Org created = orgService.create("00000102", "研发部", null, null, null);

        assertEquals("00000102", created.getCode());
        assertEquals("000001", created.getParentCode());
        verify(orgRepository).save(any(Org.class));
    }

    @Test
    public void createRejectsMissingParent() {
        when(orgRepository.findByCode("99999901")).thenReturn(Optional.empty());
        when(orgRepository.findByCode("999999")).thenReturn(Optional.empty());

        try {
            orgService.create("99999901", "幽灵部门", null, null, null);
            fail("missing parent should be rejected");
        } catch (AppException e) {
            assertEquals(400, e.getResultCode().getCode());
        }
        verify(orgRepository, never()).save(any(Org.class));
    }

    @Test
    public void createRejectsDuplicateCode() {
        when(orgRepository.findByCode("000001")).thenReturn(Optional.of(org("000001", "总部")));

        try {
            orgService.create("000001", "重复编码", null, null, null);
            fail("duplicate code should be rejected");
        } catch (AppException e) {
            assertEquals(409, e.getResultCode().getCode());
        }
    }

    @Test
    public void deleteRejectsWhenChildOrgsExist() {
        Org root = org("000001", "总部");
        when(orgRepository.findById("id-000001")).thenReturn(Optional.of(root));
        when(orgRepository.findByParentCode("000001")).thenReturn(Arrays.asList(org("00000101", "研发部")));

        try {
            orgService.delete("id-000001", userOrgChecker);
            fail("org with children should not be deletable");
        } catch (AppException e) {
            assertEquals(409, e.getResultCode().getCode());
        }
    }

    @Test
    public void deleteRejectsWhenUsersBound() {
        Org leaf = org("00000101", "研发部");
        when(orgRepository.findById("id-00000101")).thenReturn(Optional.of(leaf));
        when(orgRepository.findByParentCode("00000101")).thenReturn(new ArrayList<Org>());
        List<Org> descendants = new ArrayList<Org>();
        descendants.add(leaf);
        when(orgRepository.findByCodeStartingWith("00000101")).thenReturn(descendants);
        when(userOrgChecker.hasUsersUnder("00000101")).thenReturn(true);

        try {
            orgService.delete("id-00000101", userOrgChecker);
            fail("org with bound users should not be deletable");
        } catch (AppException e) {
            assertEquals(409, e.getResultCode().getCode());
        }
    }

    @Test
    public void deleteLeafWithoutUsersSucceeds() {
        Org leaf = org("00000101", "研发部");
        when(orgRepository.findById("id-00000101")).thenReturn(Optional.of(leaf));
        when(orgRepository.findByParentCode("00000101")).thenReturn(new ArrayList<Org>());
        List<Org> descendants = new ArrayList<Org>();
        descendants.add(leaf);
        when(orgRepository.findByCodeStartingWith("00000101")).thenReturn(descendants);
        when(userOrgChecker.hasUsersUnder("00000101")).thenReturn(false);

        orgService.delete("id-00000101", userOrgChecker);

        verify(orgRepository).delete(leaf);
    }
}
