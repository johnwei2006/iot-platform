package com.iot.admin.org;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class OrgCodeTest {

    @Test
    public void constantsFollowSixTwoTwo() {
        assertEquals(6, OrgCode.ROOT_CODE_LENGTH);
        assertEquals(2, OrgCode.STEP);
        assertEquals(3, OrgCode.MAX_LEVEL);
        assertEquals(10, OrgCode.MAX_CODE_LENGTH);
    }

    @Test
    public void prefixesOnlyContainNewLevels() {
        assertEquals(List.of("000001"), OrgCode.prefixes("000001"));
        assertEquals(List.of("000001", "00000101"), OrgCode.prefixes("00000101"));
        assertEquals(List.of("000001", "00000101", "0000010101"),
                OrgCode.prefixes("0000010101"));

        List<String> prefixes = OrgCode.prefixes("0000010101");
        assertEquals(3, prefixes.size());
        for (String prefix : prefixes) {
            assertEquals(0, prefix.length() % 2);
            assertEquals(true, prefix.length() >= 6);
        }
    }

    @Test
    public void hierarchyUsesSixDigitRoot() {
        assertEquals(1, OrgCode.levelOf("000001"));
        assertEquals(2, OrgCode.levelOf("00000101"));
        assertEquals(3, OrgCode.levelOf("0000010101"));
        assertNull(OrgCode.parentCodeOf("000001"));
        assertEquals("000001", OrgCode.parentCodeOf("00000101"));
        assertEquals("00000101", OrgCode.parentCodeOf("0000010101"));
    }

    @Test
    public void validateAcceptsNewPatternOnly() {
        assertDoesNotThrow(() -> OrgCode.validate("000001"));
        assertDoesNotThrow(() -> OrgCode.validate("00000101"));
        assertDoesNotThrow(() -> OrgCode.validate("0000010101"));

        assertThrows(AppException.class, () -> OrgCode.validate("0001"));
        assertThrows(AppException.class, () -> OrgCode.validate("0001010"));
        assertThrows(AppException.class, () -> OrgCode.validate("000001010101"));
        assertThrows(AppException.class, () -> OrgCode.validate("000a01"));
        assertThrows(AppException.class, () -> OrgCode.validate(null));
    }
}
