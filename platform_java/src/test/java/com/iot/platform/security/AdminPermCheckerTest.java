package com.iot.platform.security;

import com.iot.platform.mapper.AdminPermMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 权限点判定器单测：角色集合 → 菜单权限点的解析与 fail-closed 行为。
 */
public class AdminPermCheckerTest {

    private AdminPermMapper permMapper;
    private AdminPermChecker checker;

    @BeforeEach
    public void setUp() {
        permMapper = mock(AdminPermMapper.class);
        checker = new AdminPermChecker(permMapper);
    }

    @Test
    public void grantedPermPasses() {
        when(permMapper.findPermsByRoles(eq(Arrays.asList("produce_role")),
                eq(Arrays.asList("production:gateway:page"))))
                .thenReturn(Arrays.asList("production:gateway:page"));

        assertTrue(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void missingPermIsRejected() {
        when(permMapper.findPermsByRoles(any(), any())).thenReturn(Collections.emptyList());

        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void anyOfMultiplePermsPasses() {
        when(permMapper.findPermsByRoles(eq(Arrays.asList("produce_role")), any()))
                .thenReturn(Arrays.asList("production:node:page"));

        assertTrue(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("production:gateway:page", "production:node:page")));
    }

    @Test
    public void emptyRolesIsRejectedWithoutQuery() {
        assertFalse(checker.hasAnyPerm(Collections.emptyList(),
                Arrays.asList("production:gateway:page")));
        assertFalse(checker.hasAnyPerm(null, Arrays.asList("production:gateway:page")));
    }

    @Test
    public void emptyPermsIsRejectedWithoutQuery() {
        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"), Collections.emptyList()));
        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"), null));
        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("  ", "")));
    }

    @Test
    public void commaSeparatedRolesAreSupported() {
        when(permMapper.findPermsByRoles(eq(Arrays.asList("produce_role", "org_operator_000002")), any()))
                .thenReturn(Arrays.asList("production:gateway:page"));

        assertTrue(checker.hasAnyPerm("produce_role,org_operator_000002",
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void duplicatedRolesAreDeduplicated() {
        when(permMapper.findPermsByRoles(eq(Arrays.asList("produce_role")), any()))
                .thenReturn(Arrays.asList("production:gateway:page"));

        assertTrue(checker.hasAnyPerm(Arrays.asList("produce_role", "produce_role"),
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void mapperFailureIsRejectedFailClosed() {
        when(permMapper.findPermsByRoles(any(), any()))
                .thenThrow(new RuntimeException("db down"));

        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void nullResultIsRejected() {
        when(permMapper.findPermsByRoles(any(), any())).thenReturn(null);

        assertFalse(checker.hasAnyPerm(Arrays.asList("produce_role"),
                Arrays.asList("production:gateway:page")));
    }

    @Test
    public void roleCodesAreTrimmed() {
        List<String> roles = Arrays.asList(" produce_role ");
        when(permMapper.findPermsByRoles(eq(Arrays.asList("produce_role")), any()))
                .thenReturn(Arrays.asList("production:gateway:page"));

        assertTrue(checker.hasAnyPerm(roles, Arrays.asList("production:gateway:page")));
    }
}
