package com.iot.messagemanager.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageAdminScopeTest {

    private final MessageAdminScope scope = new MessageAdminScope();

    @Test
    void nonSuperAdminRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("roles", List.of("ORG_ADMIN"));

        assertFalse(scope.isSuperAdmin(request));
        assertThrows(ResponseStatusException.class, () -> scope.requireSuperAdmin(request));
    }

    @Test
    void superAdminAllowed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("roles", List.of("ORG_ADMIN", "SUPER_ADMIN"));

        assertTrue(scope.isSuperAdmin(request));
        assertDoesNotThrow(() -> scope.requireSuperAdmin(request));
    }
}
