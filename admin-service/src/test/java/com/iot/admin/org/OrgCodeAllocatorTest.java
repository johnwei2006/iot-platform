package com.iot.admin.org;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 机构编码自动分配单测：首码、顺延、冲突重试、耗尽。 */
public class OrgCodeAllocatorTest {

    private OrgRepository orgRepository;
    private OrgCodeAllocator allocator;

    @BeforeEach
    public void setUp() {
        orgRepository = mock(OrgRepository.class);
        allocator = new OrgCodeAllocator(orgRepository);
    }

    private Org org(String code) {
        Org org = new Org();
        org.setCode(code);
        return org;
    }

    private void stubAll(String... codes) {
        List<Org> all = new ArrayList<Org>();
        for (String code : codes) {
            all.add(org(code));
        }
        when(orgRepository.findAll()).thenReturn(all);
    }

    @Test
    public void emptyRepoAllocatesFirstCode() {
        stubAll();
        when(orgRepository.findByCode("000001")).thenReturn(java.util.Optional.empty());
        assertEquals("000001", allocator.allocate());
    }

    @Test
    public void incrementsMaxRootCode() {
        stubAll("000001", "000005", "00000101");
        when(orgRepository.findByCode("000006")).thenReturn(java.util.Optional.empty());
        // 8 位编码不是一级编码，不参与
        assertEquals("000006", allocator.allocate());
    }

    @Test
    public void skipsOccupiedCandidate() {
        stubAll("000005", "000006");
        when(orgRepository.findByCode("000006")).thenReturn(java.util.Optional.of(org("000006")));
        when(orgRepository.findByCode("000007")).thenReturn(java.util.Optional.empty());
        assertEquals("000007", allocator.allocate());
    }

    @Test
    public void exhaustedCodeSpaceThrows() {
        stubAll("999999");
        when(orgRepository.findByCode(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(java.util.Optional.empty());
        assertThrows(AppException.class, () -> allocator.allocate());
    }

    @Test
    public void allocatesFirstChildUnderParent() {
        when(orgRepository.findByCodeStartingWith("000002")).thenReturn(List.of());
        when(orgRepository.findByCode("00000201")).thenReturn(java.util.Optional.empty());
        assertEquals("00000201", allocator.allocateChild("000002"));
    }

    @Test
    public void childAllocationIncrementsMaxAndSkipsOccupied() {
        when(orgRepository.findByCodeStartingWith("000002"))
                .thenReturn(List.of(org("00000201"), org("00000203"), org("0000020101")));
        when(orgRepository.findByCode("00000204")).thenReturn(java.util.Optional.of(org("00000204")));
        when(orgRepository.findByCode("00000205")).thenReturn(java.util.Optional.empty());
        // 10 位孙机构不参与 8 位子编码计算；04 被占用则顺延
        assertEquals("00000205", allocator.allocateChild("000002"));
    }

    @Test
    public void childAllocationRejectsMaxDepthAndInvalidParent() {
        assertThrows(AppException.class, () -> allocator.allocateChild("0000020101"));
        assertThrows(AppException.class, () -> allocator.allocateChild("ABCDEF"));
    }
}
