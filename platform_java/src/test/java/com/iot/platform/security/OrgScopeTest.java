package com.iot.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 机构数据范围解析：超管豁免、机构前缀匹配、无机构 fail-closed。 */
public class OrgScopeTest {

    @Test
    public void superAdminIsExemptFromOrgFilter() {
        OrgScope scope = OrgScope.of(Collections.singletonList("SUPER_ADMIN"), "000001");

        assertTrue(scope.isSuperAdmin());
        assertFalse(scope.applies());
        assertNull(scope.orgPrefix());
        assertTrue(scope.canAccess("000002"));
        assertTrue(scope.canAccess(""));
        assertTrue(scope.canAccess(null));
    }

    @Test
    public void orgUserSeesOwnOrgAndSubOrgs() {
        OrgScope scope = OrgScope.of(Arrays.asList("ORG_ADMIN_000002"), "000002");

        assertFalse(scope.isSuperAdmin());
        assertTrue(scope.applies());
        assertEquals("000002", scope.orgCode());
        assertEquals("000002", scope.orgPrefix());
        assertTrue(scope.canAccess("000002"));
        assertTrue(scope.canAccess("0000020101"));
        assertFalse(scope.canAccess("000001"));
        assertFalse(scope.canAccess("000003"));
        assertFalse(scope.canAccess("0000030101"));
    }

    @Test
    public void emptyOrgSeesNothing() {
        OrgScope scope = OrgScope.of(Collections.singletonList("ORG_ADMIN_000002"), "");

        assertEquals("", scope.orgCode());
        assertEquals("", scope.orgPrefix());
        assertTrue(scope.applies());
        assertFalse(scope.canAccess("000002"));
        assertFalse(scope.canAccess(null));
    }

    @Test
    public void nullOrgIsTreatedAsNoOrg() {
        OrgScope scope = OrgScope.of(Collections.emptyList(), null);

        assertEquals("", scope.orgCode());
        assertEquals("", scope.orgPrefix());
        assertFalse(scope.canAccess("000002"));
    }

    @Test
    public void unassignedEntityIsNotVisibleToOrgUser() {
        OrgScope scope = OrgScope.of(Collections.singletonList("ORG_ADMIN_000002"), "000002");

        assertFalse(scope.canAccess(null));
        assertFalse(scope.canAccess(""));
        assertFalse(scope.canAccess("   "));
    }

    @Test
    public void missingRolesMeansNotSuperAdmin() {
        OrgScope scope = OrgScope.of(null, "000002");

        assertFalse(scope.isSuperAdmin());
        assertEquals("000002", scope.orgPrefix());
    }

    @Test
    public void superAdminRoleIsCaseInsensitiveAndSupportsCsv() {
        assertTrue(OrgScope.of(Collections.singletonList("super_admin"), "000002").isSuperAdmin());
        assertTrue(OrgScope.of("ORG_ADMIN_000002,SUPER_ADMIN", "000002").isSuperAdmin());
        assertFalse(OrgScope.of("ORG_ADMIN_000002,ORG_ADMIN_000003", "000002").isSuperAdmin());
    }

    @Test
    public void orgCodeIsTrimmed() {
        OrgScope scope = OrgScope.of(Collections.singletonList("ORG_ADMIN_000002"), "  000002  ");

        assertEquals("000002", scope.orgCode());
        assertEquals("000002", scope.orgPrefix());
    }

    @Test
    public void readsRolesAndOrgFromRequestAttributes() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/gateway");
        request.setAttribute("roles", Collections.singletonList("ORG_ADMIN_000002"));
        request.setAttribute("org", "000002");

        OrgScope scope = OrgScope.of(request);

        assertFalse(scope.isSuperAdmin());
        assertEquals("000002", scope.orgPrefix());
        assertTrue(scope.canAccess("00000201"));
    }

    @Test
    public void requestWithoutOrgAttributeFailsClosed() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/gateway");
        request.setAttribute("roles", Collections.singletonList("ORG_ADMIN_000002"));

        OrgScope scope = OrgScope.of(request);

        assertEquals("", scope.orgPrefix());
        assertFalse(scope.canAccess("000002"));
    }
}
