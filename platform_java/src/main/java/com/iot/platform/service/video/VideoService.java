package com.iot.platform.service.video;

import com.iot.platform.model.Area;
import com.iot.platform.model.Video;
import com.iot.platform.repository.AreaRepository;
import com.iot.platform.repository.VideoRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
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
    private final VideoCloudService cloudService;

    public VideoService(VideoRepository videoRepository, AreaRepository areaRepository,
                        VideoCloudService cloudService) {
        this.videoRepository = videoRepository;
        this.areaRepository = areaRepository;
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
