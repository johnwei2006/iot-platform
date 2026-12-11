package com.iot.admin.role;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class RoleServiceTest {

    @Mock
    private RoleRepository roleRepository;

    private RoleService roleService;

    @BeforeEach
    public void setUp() {
        roleService = new RoleService(roleRepository);
    }

    private Role role(String code) {
        Role role = new Role();
        role.setCode(code);
        role.setName(code);
        return role;
    }

    @Test
    public void createWritesOrgCode() {
        when(roleRepository.findByCode("ORG_ROLE")).thenReturn(Optional.empty());

        roleService.create("ORG_ROLE", "机构角色", Arrays.asList("m1"), "000002");

        ArgumentCaptor<Role> captor = ArgumentCaptor.forClass(Role.class);
        verify(roleRepository).save(captor.capture());
        assertEquals("000002", captor.getValue().getOrgCode());
        assertEquals("ORG_ROLE", captor.getValue().getCode());
    }

    @Test
    public void createRejectsDuplicateCode() {
        when(roleRepository.findByCode("R1")).thenReturn(Optional.of(role("R1")));

        try {
            roleService.create("R1", "测试角色", null, null);
            fail("duplicate code should be rejected");
        } catch (AppException e) {
            assertEquals(409, e.getResultCode().getCode());
        }
    }

    @Test
    public void updateLocksBuiltInRole() {
        Role builtIn = role("SUPER_ADMIN");
        builtIn.setBuiltIn(true);
        builtIn.setId("r-super");
        when(roleRepository.findById("r-super")).thenReturn(Optional.of(builtIn));

        try {
            roleService.update("r-super", "改名", Arrays.asList("m1"), null);
            fail("built-in role menu change should be rejected");
        } catch (AppException e) {
            assertEquals(403, e.getResultCode().getCode());
        }
    }

    @Test
    public void deleteRejectsBuiltInRole() {
        Role builtIn = role("SUPER_ADMIN");
        builtIn.setBuiltIn(true);
        builtIn.setId("r-super");
        when(roleRepository.findById("r-super")).thenReturn(Optional.of(builtIn));

        try {
            roleService.delete("r-super");
            fail("built-in role delete should be rejected");
        } catch (AppException e) {
            assertEquals(403, e.getResultCode().getCode());
        }
    }

    @Test
    public void syncOrgAdminRoleWritesOrgCodeAndUpserts() {
        when(roleRepository.findByCode("ORG_ADMIN_000003")).thenReturn(Optional.empty());
        when(roleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Role saved = roleService.syncOrgAdminRole("000003", "测试机构", Set.of("m-1"));

        assertNotNull(saved);
        assertEquals("ORG_ADMIN_000003", saved.getCode());
        assertEquals("000003", saved.getOrgCode());
        assertEquals("测试机构管理员", saved.getName());
        verify(roleRepository).save(saved);
    }

    @Test
    public void findOrgAdminRoleUsesPrefixCode() {
        roleService.findOrgAdminRole("000003");
        verify(roleRepository).findByCode("ORG_ADMIN_000003");
    }
}
