package com.iot.platform.service.video;

import com.iot.platform.model.Area;
import com.iot.platform.model.Video;
import com.iot.platform.model.VideoPreset;
import com.iot.platform.repository.AreaRepository;
import com.iot.platform.repository.VideoPresetRepository;
import com.iot.platform.repository.VideoRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 视频设备业务：列表聚合（区域名 + 在线状态）。
 */
@Service
public class VideoService {

    private final VideoRepository videoRepository;
    private final AreaRepository areaRepository;
    private final VideoPresetRepository presetRepository;
    private final VideoCloudService cloudService;

    public VideoService(VideoRepository videoRepository, AreaRepository areaRepository,
                        VideoPresetRepository presetRepository, VideoCloudService cloudService) {
        this.videoRepository = videoRepository;
        this.areaRepository = areaRepository;
        this.presetRepository = presetRepository;
        this.cloudService = cloudService;
    }

    /** 列表项：视频设备 + 区域名 + 在线状态。 */
    public static class VideoItem {
        private String id;
        private String orgCode;
        private String areaId;
        private String areaName;
        private String cameraId;
        private String cameraName;
        private Integer firm;
        private String firmName;
        private String deviceSerial;
        private String channel;
        private String imageurl;
        private Integer isHide;
        private Integer status;
        private String longitude;
        private String latitude;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
        public String getAreaId() { return areaId; }
        public void setAreaId(String areaId) { this.areaId = areaId; }
        public String getAreaName() { return areaName; }
        public void setAreaName(String areaName) { this.areaName = areaName; }
        public String getCameraId() { return cameraId; }
        public void setCameraId(String cameraId) { this.cameraId = cameraId; }
        public String getCameraName() { return cameraName; }
        public void setCameraName(String cameraName) { this.cameraName = cameraName; }
        public Integer getFirm() { return firm; }
        public void setFirm(Integer firm) { this.firm = firm; }
        public String getFirmName() { return firmName; }
        public void setFirmName(String firmName) { this.firmName = firmName; }
        public String getDeviceSerial() { return deviceSerial; }
        public void setDeviceSerial(String deviceSerial) { this.deviceSerial = deviceSerial; }
        public String getChannel() { return channel; }
        public void setChannel(String channel) { this.channel = channel; }
        public String getImageurl() { return imageurl; }
        public void setImageurl(String imageurl) { this.imageurl = imageurl; }
        public Integer getIsHide() { return isHide; }
        public void setIsHide(Integer isHide) { this.isHide = isHide; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
        public String getLongitude() { return longitude; }
        public void setLongitude(String longitude) { this.longitude = longitude; }
        public String getLatitude() { return latitude; }
        public void setLatitude(String latitude) { this.latitude = latitude; }
    }

    /**
     * 列表：按机构前缀取可见设备，聚合区域名与在线状态。
     *
     * @param orgPrefix 机构前缀，null 表示不限机构（超管）
     */
    public List<VideoItem> list(String orgPrefix) {
        List<Video> videos = videoRepository.findByOrgCodePrefix(orgPrefix);
        Map<String, String> areaNames = areaNameMap();
        List<Integer> statuses = cloudService.queryStatuses(videos);

        List<VideoItem> items = new ArrayList<VideoItem>();
        for (int i = 0; i < videos.size(); i++) {
            Video video = videos.get(i);
            VideoItem item = new VideoItem();
            item.setId(video.getId());
            item.setOrgCode(video.getOrgCode());
            item.setAreaId(video.getAreaId());
            item.setAreaName(video.getAreaId() == null ? null : areaNames.get(video.getAreaId()));
            item.setCameraId(video.getCameraId());
            item.setCameraName(video.getCameraName());
            item.setFirm(video.getFirm());
            item.setFirmName(VideoCloudService.firmName(video.getFirm()));
            item.setDeviceSerial(video.getDeviceSerial());
            item.setChannel(video.getChannel());
            item.setImageurl(video.getImageurl());
            item.setIsHide(video.getIsHide());
            item.setLongitude(video.getLongitude());
            item.setLatitude(video.getLatitude());
            item.setStatus(i < statuses.size() ? statuses.get(i) : null);
            items.add(item);
        }
        return items;
    }

    /** 按主键取单条。 */
    public Optional<Video> get(String id) {
        return videoRepository.findById(id);
    }

    /** 新增视频设备。 */
    public Video create(Video input, String subject, String defaultOrgCode) {
        validate(input);
        Video video = new Video();
        copyEditable(input, video);
        video.setId(null);
        video.setOrgCode(input.getOrgCode() == null || input.getOrgCode().trim().isEmpty()
                ? defaultOrgCode : input.getOrgCode().trim());
        video.setCreateBy(subject);
        video.setCreateTime(new Date());
        video.setIsDeleted(0);
        ensureSourceCodeUnique(video);
        return videoRepository.save(video);
    }

    /** 修改视频设备（归属机构与创建信息保持不变）。 */
    public Video update(Video input, String subject) {
        Video current = videoRepository.findById(input.getId())
                .orElseThrow(() -> new IllegalArgumentException("视频设备不存在"));
        validate(input);
        copyEditable(input, current);
        current.setUpdateBy(subject);
        current.setUpdateTime(new Date());
        ensureSourceCodeUnique(current);
        return videoRepository.save(current);
    }

    /** 软删除视频设备。 */
    public void delete(String id, String subject) {
        Video current = videoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("视频设备不存在"));
        current.setIsDeleted(1);
        current.setUpdateBy(subject);
        current.setUpdateTime(new Date());
        videoRepository.save(current);
    }

    /** 移动设备到区域。 */
    public Video move(String id, String areaId, String subject) {
        Video current = videoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("视频设备不存在"));
        current.setAreaId(areaId == null || areaId.trim().isEmpty() ? null : areaId.trim());
        current.setUpdateBy(subject);
        current.setUpdateTime(new Date());
        return videoRepository.save(current);
    }

    /** 参考旧系统「分配」：把摄像头复制到目标机构。 */
    public List<Video> allocate(List<String> ids, String targetOrgCode, String subject) {
        if (targetOrgCode == null || targetOrgCode.trim().isEmpty()) {
            throw new IllegalArgumentException("目标机构不能为空");
        }
        List<Video> created = new ArrayList<Video>();
        if (ids == null) {
            return created;
        }
        for (String id : ids) {
            Video source = videoRepository.findById(id).orElse(null);
            if (source == null || Integer.valueOf(1).equals(source.getIsDeleted())) {
                continue;
            }
            Video copy = new Video();
            copyEditable(source, copy);
            copy.setId(null);
            copy.setOrgCode(targetOrgCode.trim());
            copy.setSourceCode(source.getSourceCode() == null
                    ? null : source.getSourceCode() + "_" + targetOrgCode.trim());
            copy.setCreateBy(subject);
            copy.setCreateTime(new Date());
            copy.setIsDeleted(0);
            copy.setOwnerUserId(null);
            ensureSourceCodeUnique(copy);
            created.add(videoRepository.save(copy));
        }
        return created;
    }

    /** 预置点列表。 */
    public List<VideoPreset> presets(String videoId) {
        return presetRepository.findByVideoId(videoId);
    }

    /** 保存预置点。 */
    public VideoPreset savePreset(VideoPreset preset, String subject) {
        if (preset.getPresetIndex() == null || preset.getPresetIndex() < 0) {
            throw new IllegalArgumentException("预置点序号无效");
        }
        if (preset.getId() == null || preset.getId().isEmpty()) {
            preset.setCreateBy(subject);
            preset.setCreateTime(new Date());
        }
        preset.setUpdateBy(subject);
        preset.setUpdateTime(new Date());
        return presetRepository.save(preset);
    }

    /** 删除预置点。 */
    public void deletePreset(String id, String subject) {
        presetRepository.delete(id, subject);
    }

    /** 可编辑字段拷贝。 */
    private void copyEditable(Video from, Video to) {
        to.setAreaId(from.getAreaId());
        to.setCameraId(from.getCameraId());
        to.setCameraName(from.getCameraName());
        to.setSourceCode(from.getSourceCode());
        to.setFirm(from.getFirm());
        to.setDeviceSerial(from.getDeviceSerial());
        to.setChannel(from.getChannel());
        to.setIsCameraTask(from.getIsCameraTask());
        to.setImageurl(from.getImageurl());
        to.setIsHide(from.getIsHide());
        to.setLongitude(from.getLongitude());
        to.setLatitude(from.getLatitude());
        to.setAppkey(from.getAppkey());
        to.setSort(from.getSort());
    }

    /** 新增/修改的必填校验与默认值。 */
    private void validate(Video video) {
        if (video.getCameraName() == null || video.getCameraName().trim().isEmpty()) {
            throw new IllegalArgumentException("设备名称不能为空");
        }
        if (video.getDeviceSerial() == null || video.getDeviceSerial().trim().isEmpty()) {
            throw new IllegalArgumentException("设备序列号不能为空");
        }
        Integer firm = video.getFirm();
        if (firm == null || (firm != 1 && firm != 2)) {
            throw new IllegalArgumentException("厂商必须为 1=萤石 或 2=乐橙");
        }
        if (video.getChannel() == null || video.getChannel().trim().isEmpty()) {
            video.setChannel("1");
        }
        if (video.getIsCameraTask() == null) video.setIsCameraTask(0);
        if (video.getIsHide() == null) video.setIsHide(0);
        if (video.getSort() == null) video.setSort(0);
    }

    /** 来源编码唯一（同一编码可能用于外部系统联动）。 */
    private void ensureSourceCodeUnique(Video video) {
        if (video.getSourceCode() == null || video.getSourceCode().trim().isEmpty()) {
            return;
        }
        Video existing = videoRepository.findBySourceCode(video.getSourceCode());
        if (existing != null && !existing.getId().equals(video.getId())) {
            throw new IllegalArgumentException("来源编码已存在：" + video.getSourceCode());
        }
    }

    /** 区域 ID -> 区域名。 */
    private Map<String, String> areaNameMap() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        try {
            for (Area area : areaRepository.findAll()) {
                names.put(area.getId(), area.getAreaName());
            }
        } catch (Exception e) {
            // 区域名取不到不影响列表本身，退化为显示区域 ID
            return names;
        }
        return names;
    }
}
