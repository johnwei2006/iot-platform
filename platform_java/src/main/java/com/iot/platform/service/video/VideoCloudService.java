package com.iot.platform.service.video;

import com.iot.platform.model.Video;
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

    public VideoCloudService(YsCloudClient ysClient, LcCloudClient lcClient,
                             VideoCloudProperties properties, VideoCloudCache cache) {
        this.ysClient = ysClient;
        this.lcClient = lcClient;
        this.properties = properties;
        this.cache = cache;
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
        if (!isConfigured(firm)) {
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
            String token = tokenOf(firm, true);
            status = ysClient.fetchDeviceStatus(token, serial);
        } else if (Integer.valueOf(FIRM_LC).equals(firm)) {
            VideoCloudProperties.Vendor vendor = properties.of(firm);
            String token = tokenOf(firm, true);
            status = lcClient.fetchDeviceStatus(vendor.getAppKey(), vendor.getAppSecret(),
                    token, serial, video.getChannel());
        } else {
            return null;
        }
        cache.putStatus(serial, status);
        return status;
    }

    /**
     * 取直播地址（不落库，每次实时向云平台申请）。
     *
     * @param quality 1=高清主码流 2=流畅子码流
     */
    public Stream liveAddress(Video video, int quality) {
        Integer firm = video.getFirm();
        if (!isConfigured(firm)) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法取流");
        }
        if (Integer.valueOf(FIRM_YS).equals(firm)) {
            String token = tokenOf(firm, true);
            String url = ysClient.fetchLiveAddress(token, serial, video.getChannel(),
                    PROTOCOL_FLV, quality, TYPE_LIVE);
            return new Stream(url, "flv");
        }
        if (Integer.valueOf(FIRM_LC).equals(firm)) {
            VideoCloudProperties.Vendor vendor = properties.of(firm);
            String token = tokenOf(firm, true);
            String url = lcClient.fetchLiveAddress(vendor.getAppKey(), vendor.getAppSecret(),
                    token, serial, video.getChannel(), quality);
            return new Stream(url, "hls");
        }
        throw new IllegalStateException("不支持的厂商：" + firm);
    }

    /**
     * 取云回放地址。本期仅萤石支持（乐橙未接入云回放接口）。
     */
    public Stream playbackAddress(Video video, int quality) {
        Integer firm = video.getFirm();
        if (!isConfigured(firm)) {
            throw new IllegalStateException(credentialMissingMessage(firm));
        }
        if (!Integer.valueOf(FIRM_YS).equals(firm)) {
            throw new IllegalStateException(firmName(firm) + "暂不支持云回放");
        }
        String serial = video.getDeviceSerial();
        if (serial == null || serial.trim().isEmpty()) {
            throw new IllegalStateException("设备序列号为空，无法取回放");
        }
        String token = tokenOf(firm, true);
        String url = ysClient.fetchLiveAddress(token, serial, video.getChannel(),
                PROTOCOL_HLS, quality, TYPE_CLOUD_PLAYBACK);
        return new Stream(url, "hls");
    }

    /**
     * 取访问令牌（优先读缓存）。
     *
     * @param refresh false 时只用缓存，缓存缺失返回 null
     */
    private String tokenOf(Integer firm, boolean refresh) {
        VideoCloudProperties.Vendor vendor = properties.of(firm);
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
