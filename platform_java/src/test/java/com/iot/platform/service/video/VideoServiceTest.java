package com.iot.platform.service.video;

import com.iot.platform.model.Area;
import com.iot.platform.model.Video;
import com.iot.platform.repository.AreaRepository;
import com.iot.platform.repository.VideoPresetRepository;
import com.iot.platform.repository.VideoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 视频列表聚合：机构前缀过滤、区域名回填、在线状态降级。
 */
public class VideoServiceTest {

    private VideoRepository videoRepository;
    private AreaRepository areaRepository;
    private VideoCloudService cloudService;
    private VideoService service;

    @BeforeEach
    public void setUp() {
        videoRepository = mock(VideoRepository.class);
        areaRepository = mock(AreaRepository.class);
        cloudService = mock(VideoCloudService.class);
        service = new VideoService(videoRepository, areaRepository,
                mock(VideoPresetRepository.class), cloudService);
    }

    private static Video video(String id, String orgCode, String areaId, Integer firm) {
        Video v = new Video();
        v.setId(id);
        v.setOrgCode(orgCode);
        v.setAreaId(areaId);
        v.setCameraName("摄像头-" + id);
        v.setFirm(firm);
        v.setDeviceSerial("SN-" + id);
        v.setChannel("1");
        return v;
    }

    @Test
    public void superAdminGetsAllVideosWithoutOrgPrefix() {
        when(videoRepository.findByOrgCodePrefix(null)).thenReturn(
                Arrays.asList(video("v1", "000001", null, 1), video("v2", "000002", null, 2)));
        when(cloudService.queryStatuses(any())).thenReturn(Arrays.asList(1, 0));

        List<VideoService.VideoItem> items = service.list(null);

        assertEquals(2, items.size());
        assertEquals(Integer.valueOf(1), items.get(0).getStatus());
        assertEquals(Integer.valueOf(0), items.get(1).getStatus());
    }

    @Test
    public void orgUserOnlyGetsOwnOrgVideos() {
        when(videoRepository.findByOrgCodePrefix("000002")).thenReturn(
                Collections.singletonList(video("v2", "000002", null, 1)));
        when(cloudService.queryStatuses(any())).thenReturn(Collections.singletonList(1));

        List<VideoService.VideoItem> items = service.list("000002");

        assertEquals(1, items.size());
        assertEquals("v2", items.get(0).getId());
    }

    @Test
    public void areaNameIsFilledFromAreaTable() {
        when(videoRepository.findByOrgCodePrefix(null)).thenReturn(
                Collections.singletonList(video("v1", "000001", "a1", 1)));
        when(areaRepository.findAll()).thenReturn(Collections.singletonList(area("a1", "主粮种植区域")));
        when(cloudService.queryStatuses(any())).thenReturn(Collections.singletonList(1));

        List<VideoService.VideoItem> items = service.list(null);

        assertEquals("主粮种植区域", items.get(0).getAreaName());
    }

    @Test
    public void areaNameFallsBackToNullWhenAreaMissing() {
        when(videoRepository.findByOrgCodePrefix(null)).thenReturn(
                Collections.singletonList(video("v1", "000001", "missing", 1)));
        when(areaRepository.findAll()).thenReturn(new ArrayList<Area>());
        when(cloudService.queryStatuses(any())).thenReturn(Collections.singletonList(1));

        List<VideoService.VideoItem> items = service.list(null);

        assertNull(items.get(0).getAreaName());
    }

    @Test
    public void firmNameIsResolvedForDisplay() {
        when(videoRepository.findByOrgCodePrefix(null)).thenReturn(
                Arrays.asList(video("v1", "000001", null, 1), video("v2", "000001", null, 2),
                        video("v3", "000001", null, 9)));
        when(cloudService.queryStatuses(any())).thenReturn(Arrays.asList(1, 1, 1));

        List<VideoService.VideoItem> items = service.list(null);

        assertEquals("萤石", items.get(0).getFirmName());
        assertEquals("乐橙", items.get(1).getFirmName());
        assertEquals("其他", items.get(2).getFirmName());
    }

    @Test
    public void unknownStatusIsKeptAsNull() {
        when(videoRepository.findByOrgCodePrefix(null)).thenReturn(
                Collections.singletonList(video("v1", "000001", null, 1)));
        // 凭证缺失或云端失败时状态为 null（未知）
        when(cloudService.queryStatuses(any())).thenReturn(Collections.singletonList(null));

        List<VideoService.VideoItem> items = service.list(null);

        assertNull(items.get(0).getStatus());
    }

    @Test
    public void emptyListDoesNotQueryCloud() {
        when(videoRepository.findByOrgCodePrefix(anyString())).thenReturn(Collections.emptyList());
        when(cloudService.queryStatuses(any())).thenReturn(Collections.emptyList());

        List<VideoService.VideoItem> items = service.list("000002");

        assertEquals(0, items.size());
    }

    private static Area area(String id, String name) {
        Area a = new Area();
        a.setId(id);
        a.setAreaName(name);
        return a;
    }
}
