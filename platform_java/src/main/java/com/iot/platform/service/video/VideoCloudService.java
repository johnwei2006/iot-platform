package com.iot.platform.service.video;

import com.iot.platform.model.Video;
import com.iot.platform.model.VideoCredential;
import com.iot.platform.repository.VideoCredentialRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 视频云平台统一入口：屏蔽萤石/乐橙的接口差异，对上只暴露"状态"与"取流"两件事。
 *
 * <p>在线状态实时查云平台并由 {@link VideoCloudCache} 缓存 5 分钟；多设备并发查询，
 * 单台失败降级为"未知"，不会让整个列表失败。</p>
 */
@Service
public class VideoCloudService {

    private static final Logger log = LoggerFactory.getLogger(VideoCloudService.class);

    /** 厂商：萤石。 */
    public static final int FIRM_YS = 1;
    /** 厂商：乐橙。 */
    public static final int FIRM_LC = 2;

    /** 萤石流协议：flv（浏览器用 flv.js 播放）。 */
    public static final int PROTOCOL_FLV = 4;
    /** 萤石流协议：hls。 */
    public static final int PROTOCOL_HLS = 2;
    /** 取流类型：实时预览。 */
    public static final int TYPE_LIVE = 1;
    /** 取流类型：云回放。 */
    public static final int TYPE_CLOUD_PLAYBACK = 3;

    /** 并行查询设备状态的线程数。 */
    private static final int STATUS_THREADS = 8;
    /** 单次列表查询等待状态返回的最长时间（毫秒）。 */
    private static final long STATUS_TIMEOUT_MS = 15000L;

    private final YsCloudClient ysClient;
    private final LcCloudClient lcClient;
    private final VideoCloudProperties properties;
    private final VideoCloudCache cache;
    private final VideoCredentialRepository credentialRepository;

    public VideoCloudService(YsCloudClient ysClient, LcCloudClient lcClient,
                             VideoCloudProperties properties, VideoCloudCache cache,
                             VideoCredentialRepository credentialRepository) {
        this.ysClient = ysClient;
        this.lcClient = lcClient;
        this.properties = properties;
        this.cache = cache;
        this.credentialRepository = credentialRepository;
    }

    /** 取流结果：地址与协议标识。 */
    public static class Stream {
        private final String url;
        private final String protocol;

        public Stream(String url, String protocol) {
            this.url = url;
            this.protocol = protocol;
        }

        public String getUrl() { return url; }
        public String getProtocol() { return protocol; }
    }

    /** 厂商名称（前端展示）。 */
    public static String firmName(Integer firm) {
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            return "萤石";
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            return "乐橙";
        }
        return "其他";
    }

    /** 该厂商是否已配置凭证。 */
    public boolean isConfigured(Integer firm) {
        return properties.of(firm).isConfigured();
    }

    /** 凭证缺失时统一的提示。 */
    public String credentialMissingMessage(Integer firm) {
        return firmName(firm) + "云平台凭证未配置，无法取流";
    }

    /**
     * 批量查询在线状态。
     *
     * @return 与入参等长的状态数组：1 在线 / 0 离线 / null 未知（凭证缺失或查询失败）
     */
    public List<Integer> queryStatuses(List<Video> videos) {
        List<Integer> result = new ArrayList<Integer>(java.util.Collections.nCopies(videos.size(), null));
        if (videos.isEmpty()) {
            return result;
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(STATUS_THREADS, videos.size()));
        try {
            List<CompletableFuture<Integer>> futures = new ArrayList<CompletableFuture<Integer>>();
            for (final Video video : videos) {
                futures.add(CompletableFuture.supplyAsync(() -> safeStatus(video), pool));
            }
            CompletableFuture<Void> all = CompletableFuture.allOf(
                    futures.toArray(new CompletableFuture[0]));
            all.get(STATUS_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            for (int i = 0; i < futures.size(); i++) {
                result.set(i, futures.get(i).getNow(null));
            }
        } catch (Exception e) {
            log.warn("批量查询视频在线状态超时或失败，部分设备状态未知: {}", e.getMessage());
        } finally {
            pool.shutdownNow();
        }
        return result;
    }

    /** 单设备状态查询，任何异常都降级为未知。 */
    private Integer safeStatus(Video video) {
        try {
            return statusOf(video);
        } catch (Exception e) {
            log.warn("查询视频设备在线状态失败 deviceSerial={} err={}",
                    video.getDeviceSerial(), e.getMessage());
            return null;
        }
    }

    /** 单设备状态查询（先查缓存再查云平台）。 */
    public Integer statusOf(Video video) {
        Integer firm = video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            return null;
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            return null;
        }
        Integer cached = cache.getStatus(serial);
        if (cached != null) {
            return cached;
        }
        int status;
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            String token = tokenOf(video, true);
            status = ysClient.fetchDeviceStatus(token, serial);
        } else if (Integer.valueOf(FIRM_LC).equals(firm)) {
            String token = tokenOf(video, true);
            status = lcClient.fetchDeviceStatus(vendor.getAppKey(), vendor.getAppSecret(),
                    token, serial, video.getChannel());
        } else {
            return null;
        }
        cache.putStatus(serial, status);
        return status;
    }

    /** 当前设备实际使用的凭证是否完整（机构凭证优先）。 */
    public boolean isConfigured(Video video) {
        return vendorOf(video).isConfigured();
    }

    /**
     * 取直播地址（不落库，每次实时向云平台申请）。
     *
     * @param quality 1=高清主码流 2=流畅子码流
     */
    public Stream liveAddress(Video video, int quality) {
        Integer firm = video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法取流");
        }
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            String token = tokenOf(video, true);
            String url = ysClient.fetchLiveAddress(token, serial, video.getChannel(),
                    PROTOCOL_FLV, quality, TYPE_LIVE);
            return new Stream(url, "flv");
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            String token = tokenOf(video, true);
            String url = lcClient.fetchLiveAddress(vendor.getAppKey(), vendor.getAppSecret(),
                    token, serial, video.getChannel(), quality);
            return new Stream(url, "hls");
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }

    /** 取云回放地址（默认最近一段，可由前端传时间段）。 */
    public Stream playbackAddress(Video video, int quality) {
        return playbackAddress(video, quality, null, null);
    }

    /**
     * 取云回放地址，可指定时间段。本期仅萤石支持。
     *
     * @param startTime yyyy-MM-dd HH:mm:ss，空表示平台默认
     * @param endTime   yyyy-MM-dd HH:mm:ss，空表示平台默认
     */
    public Stream playbackAddress(Video video, int quality, String startTime, String endTime) {
        Integer firm = video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        if (!Integer.valueOf(FIRM_YS).equals(firm)) {
            throw new IllegalStateException(firmName(firm) + "暂不支持云回放");
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法取回放");
        }
        String token = tokenOf(video, true);
        String url = ysClient.fetchLiveAddress(token, serial, video.getChannel(),
                PROTOCOL_HLS, quality, TYPE_CLOUD_PLAYBACK, startTime, endTime);
        return new Stream(url, "hls");
    }

    /**
     * 云台控制。direction：0=左 1=右 2=上 3=下 8=放大 9=缩小；
     * 萤石还支持 4-7 斜向与 10/11 焦距，乐橙仅支持左右上下与变焦。
     */
    public void control(Video video, int direction, int speed, boolean start) {
        Integer firm = video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法控制云台");
        }
        String token = tokenOf(video, true);
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            ysClient.controlPtz(token, serial, video.getChannel(), start, direction, speed);
            return;
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            lcClient.controlPtz(vendor.getAppKey(), vendor.getAppSecret(), token,
                    serial, video.getChannel(), lcOperation(direction),
                    start ? Math.max(100, speed * 100) : 0);
            return;
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }

    /** 抓图，返回厂商图片 URL。 */
    public String capture(Video video) {
        Integer firm = video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法抓图");
        }
        String token = tokenOf(video, true);
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            return ysClient.capture(token, serial, video.getChannel());
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            return lcClient.capture(vendor.getAppKey(), vendor.getAppSecret(), token,
                    serial, video.getChannel());
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }

    /** 新增预置点；仅萤石开放平台支持。 */
    public int addPreset(Video video, String presetName, Integer index) {
        requireYs(video);
        return ysClient.addPreset(tokenOf(video, true), video.getDeviceSerial(),
                video.getChannel(), presetName, index);
    }

    /** 调用预置点；仅萤石开放平台支持。 */
    public void movePreset(Video video, int index) {
        requireYs(video);
        ysClient.movePreset(tokenOf(video, true), video.getDeviceSerial(), video.getChannel(), index);
    }

    /** 清除预置点；仅萤石开放平台支持。 */
    public void clearPreset(Video video, int index) {
        requireYs(video);
        ysClient.clearPreset(tokenOf(video, true), video.getDeviceSerial(), video.getChannel(), index);
    }

    /** 校验一组凭证是否有效（保存机构凭证前调用，不写缓存）。 */
    public void validateCredential(Integer firm, String appKey, String appSecret) {
        if (appKey == null || appKey.trim().isEmpty() || appSecret == null || appSecret.trim().isEmpty()) {
            throw new IllegalStateException("appKey/appSecret 不能为空");
        }
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            ysClient.fetchToken(appKey.trim(), appSecret.trim());
            return;
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            lcClient.fetchToken(appKey.trim(), appSecret.trim());
            return;
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }

    /** 乐橙云台方向码映射。 */
    private String lcOperation(int direction) {
        if (direction == 0) return "left";
        if (direction == 1) return "right";
        if (direction == 2) return "up";
        if (direction == 3) return "down";
        if (direction == 8) return "zoomIn";
        if (direction == 9) return "zoomOut";
        throw new IllegalStateException("乐橙暂不支持该云台方向：" + direction);
    }

    /** 仅萤石支持的预置点能力前置校验。 */
    private void requireYs(Video video) {
        Integer firm = video.getFirm();
        if (!Integer.valueOf(FIRM_YS).equals(firm)) {
            throw new IllegalStateException(firmName(firm) + "暂不支持预置点");
        }
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
    }

    /** 机构凭证优先，未配置时回退到全局配置。 */
    private VideoCloudProperties.Vendor vendorOf(Video video) {
        if (video != null) {
            VideoCredential credential = credentialRepository.findByOrgCodeAndFirm(
                    video.getOrgCode(), video.getFirm());
            if (credential != null && credential.getAppKey() != null
                    && !credential.getAppKey().trim().isEmpty()
                    && credential.getAppSecret() != null
                    && !credential.getAppSecret().trim().isEmpty()) {
                VideoCloudProperties.Vendor vendor = new VideoCloudProperties.Vendor();
                vendor.setAppKey(credential.getAppKey().trim());
                vendor.setAppSecret(credential.getAppSecret().trim());
                return vendor;
            }
        }
        return properties.of(video == null ? null : video.getFirm());
    }

    /**
     * 取访问令牌（优先读缓存）。
     *
     * @param refresh false 时只用缓存，缓存缺失返回 null
     */
    private String tokenOf(Video video, boolean refresh) {
        Integer firm = video == null ? null : video.getFirm();
        VideoCloudProperties.Vendor vendor = vendorOf(video);
        if (!vendor.isConfigured()) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        String cached = cache.getToken(String.valueOf(firm), vendor.getAppKey());
        if (cached != null) {
            return cached;
        }
        if (!refresh) {
            return null;
        }
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            YsCloudClient.Token token = ysClient.fetchToken(vendor.getAppKey(), vendor.getAppSecret());
            cache.putToken(String.valueOf(firm), vendor.getAppKey(),
                    token.getAccessToken(), token.getExpireTime());
            return token.getAccessToken();
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            LcCloudClient.Token token = lcClient.fetchToken(vendor.getAppKey(), vendor.getAppSecret());
            cache.putToken(String.valueOf(firm), vendor.getAppKey(),
                    token.getAccessToken(), token.getExpireTime());
            return token.getAccessToken();
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }
}
