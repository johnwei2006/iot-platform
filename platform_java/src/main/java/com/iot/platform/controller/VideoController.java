package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Video;
import com.iot.platform.model.VideoCredential;
import com.iot.platform.model.VideoPreset;
import com.iot.platform.repository.VideoCredentialRepository;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.video.VideoCloudService;
import com.iot.platform.service.video.VideoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 视频管理接口：设备 CRUD、机构凭证、直播/回放、抓图、云台与预置点。
 *
 * <p>取流地址实时向云平台申请，不落库；写操作复用 iot:video:page 权限点。</p>
 */
@RestController
@RequestMapping("/api/videos")
@RequirePerm({"iot:video:page"})
public class VideoController {

    private final VideoService service;
    private final VideoCloudService cloudService;
    private final VideoCredentialRepository credentialRepository;

    public VideoController(VideoService service, VideoCloudService cloudService,
                           VideoCredentialRepository credentialRepository) {
        this.service = service;
        this.cloudService = cloudService;
        this.credentialRepository = credentialRepository;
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

    /** 新增视频设备。超管可指定 orgCode，其余用户只能建在自己机构下。 */
    @PostMapping
    public ApiResponse<?> create(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Video input = toVideo(body);
        if (!ctx.isSuperAdmin()) {
            input.setOrgCode(ctx.orgCode);
        }
        try {
            return ApiResponse.success(service.create(input, ctx.subject, ctx.orgCode));
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 修改视频设备。 */
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody Map<String, Object> body,
                                 HttpServletRequest request) {
        Optional<Video> current = service.get(id);
        if (!current.isPresent() || !canAccess(current.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        Video input = toVideo(body);
        input.setId(id);
        try {
            return ApiResponse.success(service.update(input, ScopeContexts.of(request).subject));
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 删除视频设备（软删除）。 */
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        Optional<Video> current = service.get(id);
        if (!current.isPresent() || !canAccess(current.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            service.delete(id, ScopeContexts.of(request).subject);
            return ApiResponse.success(true);
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 移动视频设备到区域。 */
    @PatchMapping("/{id}/move")
    public ApiResponse<?> move(@PathVariable String id, @RequestBody Map<String, Object> body,
                               HttpServletRequest request) {
        Optional<Video> current = service.get(id);
        if (!current.isPresent() || !canAccess(current.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(service.move(id, str(body, "areaId"), ScopeContexts.of(request).subject));
    }

    /** 参考旧系统「分配」：把摄像头复制到目标机构。 */
    @PostMapping("/allocate")
    public ApiResponse<?> allocate(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        String targetOrgCode = str(body, "targetOrgCode");
        if (!ctx.canAccess(targetOrgCode)) {
            return ApiResponse.fail(403, "无权向该机构分配视频设备");
        }
        try {
            List<Video> created = service.allocate(strList(body.get("ids")), targetOrgCode, ctx.subject);
            return ApiResponse.success(created);
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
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
     * @param quality   1=高清主码流 2=流畅子码流
     * @param startTime 回放开始时间，格式 yyyy-MM-dd HH:mm:ss
     * @param endTime   回放结束时间，格式 yyyy-MM-dd HH:mm:ss
     */
    @GetMapping("/{id}/playback")
    public ApiResponse<?> playback(@PathVariable String id,
                                   @RequestParam(value = "quality", defaultValue = "1") int quality,
                                   @RequestParam(value = "startTime", required = false) String startTime,
                                   @RequestParam(value = "endTime", required = false) String endTime,
                                   HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            VideoCloudService.Stream stream = cloudService.playbackAddress(video.get(), quality, startTime, endTime);
            return ApiResponse.success(toStreamView(stream));
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 云台控制：direction 0=左 1=右 2=上 3=下 8=放大 9=缩小。 */
    @PostMapping("/{id}/ptz")
    public ApiResponse<?> ptz(@PathVariable String id, @RequestBody Map<String, Object> body,
                              HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            int direction = intValue(body.get("direction"), 0);
            int speed = intValue(body.get("speed"), 4);
            boolean start = !Boolean.FALSE.equals(body.get("start"));
            cloudService.control(video.get(), direction, speed, start);
            return ApiResponse.success(true);
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 抓图并返回厂商图片 URL。 */
    @PostMapping("/{id}/capture")
    public ApiResponse<?> capture(@PathVariable String id, HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(cloudService.capture(video.get()));
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 预置点列表。 */
    @GetMapping("/{id}/presets")
    public ApiResponse<?> presets(@PathVariable String id, HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(service.presets(id));
    }

    /** 新增预置点：先调用云平台生成序号，再落库。 */
    @PostMapping("/{id}/presets")
    public ApiResponse<?> addPreset(@PathVariable String id, @RequestBody Map<String, Object> body,
                                    HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            String name = str(body, "presetName");
            Integer index = body.get("index") == null ? null : intValue(body.get("index"), -1);
            if (index != null && index < 0) index = null;
            int actualIndex = cloudService.addPreset(video.get(), name, index);
            if (actualIndex < 0) {
                throw new IllegalStateException("新增预置点失败：云平台未返回序号");
            }
            VideoPreset preset = new VideoPreset();
            preset.setVideoId(id);
            preset.setOrgCode(video.get().getOrgCode());
            preset.setPresetIndex(actualIndex);
            preset.setPresetName(name);
            preset.setImageurl(str(body, "imageurl"));
            return ApiResponse.success(service.savePreset(preset, ScopeContexts.of(request).subject));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 调用预置点。 */
    @PostMapping("/{id}/presets/{index}/move")
    public ApiResponse<?> movePreset(@PathVariable String id, @PathVariable int index,
                                     HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            cloudService.movePreset(video.get(), index);
            return ApiResponse.success(true);
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 删除预置点：先清云平台，再软删除本地记录。 */
    @DeleteMapping("/{id}/presets/{presetId}")
    public ApiResponse<?> deletePreset(@PathVariable String id, @PathVariable String presetId,
                                       HttpServletRequest request) {
        Optional<Video> video = service.get(id);
        if (!video.isPresent() || !canAccess(video.get(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        Optional<VideoPreset> preset = service.presets(id).stream()
                .filter(p -> presetId.equals(p.getId())).findFirst();
        if (!preset.isPresent()) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            cloudService.clearPreset(video.get(), preset.get().getPresetIndex() == null
                    ? 0 : preset.get().getPresetIndex());
            service.deletePreset(presetId, ScopeContexts.of(request).subject);
            return ApiResponse.success(true);
        } catch (IllegalStateException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 机构凭证列表。 */
    @GetMapping("/credentials")
    public ApiResponse<?> credentials(HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        List<VideoCredential> rows = credentialRepository.findByOrgCodePrefix(ctx.orgPrefix());
        List<Map<String, Object>> views = new ArrayList<Map<String, Object>>();
        for (VideoCredential row : rows) {
            views.add(toCredentialView(row));
        }
        return ApiResponse.success(views);
    }

    /** 新增机构凭证：保存前调用云平台验证有效性。 */
    @PostMapping("/credentials")
    public ApiResponse<?> createCredential(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        VideoCredential credential = toCredential(body);
        if (!ctx.isSuperAdmin()) {
            credential.setOrgCode(ctx.orgCode);
        }
        try {
            cloudService.validateCredential(credential.getFirm(), credential.getAppKey(), credential.getAppSecret());
            credential.setId(null);
            credential.setCreateBy(ctx.subject);
            credential.setCreateTime(new java.util.Date());
            credential.setIsDeleted(0);
            return ApiResponse.success(toCredentialView(credentialRepository.save(credential)));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 修改机构凭证。appSecret 留空表示不修改。 */
    @PutMapping("/credentials/{id}")
    public ApiResponse<?> updateCredential(@PathVariable String id, @RequestBody Map<String, Object> body,
                                           HttpServletRequest request) {
        VideoCredential current = credentialRepository.findById(id).orElse(null);
        if (current == null || !canAccess(current.getOrgCode(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            Integer firm = body.get("firm") == null ? current.getFirm() : intValue(body.get("firm"), 0);
            String appKey = body.get("appKey") == null ? current.getAppKey() : str(body, "appKey");
            String appSecret = body.get("appSecret") == null || str(body, "appSecret").isEmpty()
                    ? current.getAppSecret() : str(body, "appSecret");
            cloudService.validateCredential(firm, appKey, appSecret);
            current.setFirm(firm);
            current.setAppKey(appKey);
            current.setAppSecret(appSecret);
            current.setUpdateBy(ScopeContexts.of(request).subject);
            current.setUpdateTime(new java.util.Date());
            return ApiResponse.success(toCredentialView(credentialRepository.save(current)));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 删除机构凭证。 */
    @DeleteMapping("/credentials/{id}")
    public ApiResponse<?> deleteCredential(@PathVariable String id, HttpServletRequest request) {
        VideoCredential current = credentialRepository.findById(id).orElse(null);
        if (current == null || !canAccess(current.getOrgCode(), request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        credentialRepository.delete(id, ScopeContexts.of(request).subject);
        return ApiResponse.success(true);
    }

    /** 取流地址响应体。 */
    private Map<String, Object> toStreamView(VideoCloudService.Stream stream) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("url", stream.getUrl());
        view.put("protocol", stream.getProtocol());
        return view;
    }

    /** 凭证响应体：不回传完整密钥。 */
    private Map<String, Object> toCredentialView(VideoCredential row) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", row.getId());
        view.put("orgCode", row.getOrgCode());
        view.put("firm", row.getFirm());
        view.put("firmName", VideoCloudService.firmName(row.getFirm()));
        view.put("appKey", row.getAppKey());
        String secret = row.getAppSecret();
        view.put("appSecretMask", secret == null || secret.length() <= 4
                ? "******" : "******" + secret.substring(secret.length() - 4));
        return view;
    }

    /** 归属校验：不可见即按不存在处理。 */
    private boolean canAccess(Video video, HttpServletRequest request) {
        return canAccess(video.getOrgCode(), request);
    }

    /** 归属校验：不可见即按不存在处理。 */
    private boolean canAccess(String orgCode, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ctx.canAccess(orgCode);
    }

    /** 请求体转视频实体。 */
    private Video toVideo(Map<String, Object> body) {
        Video video = new Video();
        video.setOrgCode(str(body, "orgCode"));
        video.setAreaId(str(body, "areaId"));
        video.setCameraId(str(body, "cameraId"));
        video.setCameraName(str(body, "cameraName"));
        video.setSourceCode(str(body, "sourceCode"));
        video.setFirm(body.get("firm") == null ? null : intValue(body.get("firm"), 0));
        video.setDeviceSerial(str(body, "deviceSerial"));
        video.setChannel(str(body, "channel"));
        video.setIsCameraTask(body.get("isCameraTask") == null ? null : intValue(body.get("isCameraTask"), 0));
        video.setImageurl(str(body, "imageurl"));
        video.setIsHide(body.get("isHide") == null ? null : intValue(body.get("isHide"), 0));
        video.setLongitude(str(body, "longitude"));
        video.setLatitude(str(body, "latitude"));
        video.setAppkey(str(body, "appkey"));
        video.setSort(body.get("sort") == null ? null : intValue(body.get("sort"), 0));
        return video;
    }

    /** 请求体转凭证实体。 */
    private VideoCredential toCredential(Map<String, Object> body) {
        VideoCredential credential = new VideoCredential();
        credential.setOrgCode(str(body, "orgCode"));
        credential.setFirm(intValue(body.get("firm"), 0));
        credential.setAppKey(str(body, "appKey"));
        credential.setAppSecret(str(body, "appSecret"));
        credential.setSort(body.get("sort") == null ? 0 : intValue(body.get("sort"), 0));
        return credential;
    }

    private static String str(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : value.toString().trim();
    }

    private static int intValue(Object value, int defaultValue) {
        if (value == null) return defaultValue;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object value) {
        if (!(value instanceof List)) return new ArrayList<String>();
        List<String> result = new ArrayList<String>();
        for (Object item : (List<Object>) value) {
            if (item != null && !item.toString().trim().isEmpty()) {
                result.add(item.toString().trim());
            }
        }
        return result;
    }
}
