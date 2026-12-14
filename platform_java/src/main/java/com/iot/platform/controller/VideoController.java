package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Video;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.video.VideoCloudService;
import com.iot.platform.service.video.VideoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 视频管理接口：设备列表、直播地址、云回放地址。
 *
 * <p>本期只读：不含新增/编辑/删除。取流地址实时向云平台申请，不落库。</p>
 */
@RestController
@RequestMapping("/api/videos")
@RequirePerm({"iot:video:page"})
public class VideoController {

    private final VideoService service;
    private final VideoCloudService cloudService;

    public VideoController(VideoService service, VideoCloudService cloudService) {
        this.service = service;
        this.cloudService = cloudService;
    }

    /** 视频设备列表：含区域名与在线状态（1 在线 / 0 离线 / null 未知）。 */
    @GetMapping
    public ApiResponse<?> list(HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(service.list(ctx.orgPrefix()));
    }

    /** 单条视频设备详情，越权按 404 处理。 */
    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(video.get());
    }

    /**
     * 取直播地址。
     *
     * @param quality 1=高清主码流 2=流畅子码流
     */
    @GetMapping("/{id}/live")
    public ApiResponse<?> live(@PathVariable String id,
                                @RequestParam(value = "quality", defaultValue = "1") int quality,
                                HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            VideoCloudService.Stream stream = cloudService.liveAddress(video.get(), quality);
            return ApiResponse.success(toStreamView(stream));
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /**
     * 取云回放地址（本期仅萤石支持）。
     *
     * @param quality 1=高清主码流 2=流畅子码流
     */
    @GetMapping("/{id}/playback")
    public ApiResponse<?> playback(@PathVariable String id,
                                   @RequestParam(value = "quality", defaultValue = "1") int quality,
                                   HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            VideoCloudService.Stream stream = cloudService.playbackAddress(video.get(), quality);
            return ApiResponse.success(toStreamView(stream));
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 取流地址响应体。 */
    private Map<String, Object> toStreamView(VideoCloudService.Stream stream) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("url", stream.getUrl());
        view.put("protocol", stream.getProtocol());
        return view;
    }

    /** 归属校验：不可见即按不存在处理。 */
    private boolean canAccess(Video video, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ctx.canAccess(video.getOrgCode());
    }
}
