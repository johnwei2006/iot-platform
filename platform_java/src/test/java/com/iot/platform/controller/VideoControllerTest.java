package com.iot.platform.controller;

import com.iot.platform.model.Video;
import com.iot.platform.security.AdminPermChecker;
import com.iot.platform.security.JwtFilter;
import com.iot.platform.service.video.VideoCloudService;
import com.iot.platform.service.video.VideoService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 视频接口的机构数据权限与凭证缺失降级。
 *
 * <p>排除了 JwtFilter，身份通过 requestAttr 注入（org / roles）。</p>
 */
@ExtendWith(SpringExtension.class)
@WebMvcTest(
        controllers = VideoController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JwtFilter.class))
public class VideoControllerTest {

    private static final String ORG_ADMIN = "ORG_ADMIN_000002";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private VideoService videoService;

    @MockBean
    private VideoCloudService cloudService;

    @MockBean
    private AdminPermChecker adminPermChecker;

    @org.junit.jupiter.api.BeforeEach
    public void grantPerm() {
        // 默认放行权限点校验，个别用例再单独覆盖
        when(adminPermChecker.hasAnyPerm(any(), any())).thenReturn(true);
    }

    private static Video video(String id, String orgCode) {
        Video v = new Video();
        v.setId(id);
        v.setOrgCode(orgCode);
        v.setCameraName("摄像头-" + id);
        v.setFirm(1);
        v.setDeviceSerial("SN-" + id);
        v.setChannel("1");
        return v;
    }

    @Test
    public void listPassesOrgPrefixToService() throws Exception {
        when(videoService.list("000002")).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/videos").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(videoService).list("000002");
    }

    @Test
    public void superAdminListHasNoOrgPrefix() throws Exception {
        when(videoService.list(null)).thenReturn(Collections.emptyList());

        mvc.perform(get("/api/videos").requestAttr("org", "000001").requestAttr("roles", List.of(SUPER_ADMIN)))
                .andExpect(status().isOk());

        verify(videoService).list(null);
    }

    @Test
    public void detailOfOwnOrgIsVisible() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000002")));

        mvc.perform(get("/api/videos/v1").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value("v1"));
    }

    @Test
    public void detailOfOtherOrgReturnsNotFound() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000001")));

        mvc.perform(get("/api/videos/v1").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    public void liveOfOtherOrgReturnsNotFoundAndDoesNotCallCloud() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000001")));

        mvc.perform(get("/api/videos/v1/live").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        verify(cloudService, never()).liveAddress(any(), anyInt());
    }

    @Test
    public void liveReturnsStreamAddress() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000002")));
        when(cloudService.liveAddress(any(Video.class), anyInt()))
                .thenReturn(new VideoCloudService.Stream("https://live.example/flv", "flv"));

        mvc.perform(get("/api/videos/v1/live").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.url").value("https://live.example/flv"))
                .andExpect(jsonPath("$.data.protocol").value("flv"));
    }

    @Test
    public void liveReturnsBadRequestWhenCredentialMissing() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000002")));
        when(cloudService.liveAddress(any(Video.class), anyInt()))
                .thenThrow(new IllegalStateException("萤石云平台凭证未配置，无法取流"));

        mvc.perform(get("/api/videos/v1/live").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("萤石云平台凭证未配置，无法取流"));
    }

    @Test
    public void playbackReturnsBadRequestForUnsupportedFirm() throws Exception {
        when(videoService.get("v1")).thenReturn(Optional.of(video("v1", "000002")));
        when(cloudService.playbackAddress(any(Video.class), anyInt()))
                .thenThrow(new IllegalStateException("乐橙暂不支持云回放"));

        mvc.perform(get("/api/videos/v1/playback").requestAttr("org", "000002").requestAttr("roles", List.of(ORG_ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }
}
