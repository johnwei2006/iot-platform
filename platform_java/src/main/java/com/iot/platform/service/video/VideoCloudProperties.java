package com.iot.platform.service.video;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 视频云平台凭证配置。
 *
 * <p>凭证只从环境变量注入（部署时由 systemd EnvironmentFile 提供），不落库、不进代码库。
 * 缺失时列表接口仍可用（在线状态返回"未知"），只有取流接口会明确报错。</p>
 */
@Component
@ConfigurationProperties(prefix = "video.cloud")
public class VideoCloudProperties {

    /** 萤石（firm=1，海康系）。 */
    private Vendor ys = new Vendor();
    /** 乐橙（firm=2，大华系）。 */
    private Vendor lc = new Vendor();

    public Vendor getYs() { return ys; }
    public void setYs(Vendor ys) { this.ys = ys; }
    public Vendor getLc() { return lc; }
    public void setLc(Vendor lc) { this.lc = lc; }

    /** 按厂商取凭证；未知厂商返回空凭证。 */
    public Vendor of(Integer firm) {
        if (firm == null) {
            return new Vendor();
        }
        if (Integer.valueOf(1).equals(firm)) {
            return ys;
        }
        if (Integer.valueOf(2).equals(firm)) {
            return lc;
        }
        return new Vendor();
    }

    /** 单厂商凭证。 */
    public static class Vendor {
        /** 开放平台 appKey / appId。 */
        private String appKey = "";
        /** 开放平台 appSecret。 */
        private String appSecret = "";

        public String getAppKey() { return appKey; }
        public void setAppKey(String appKey) { this.appKey = appKey; }
        public String getAppSecret() { return appSecret; }
        public void setAppSecret(String appSecret) { this.appSecret = appSecret; }

        /** 凭证是否完整。 */
        public boolean isConfigured() {
            return appKey != null && !appKey.trim().isEmpty()
                    && appSecret != null && !appSecret.trim().isEmpty();
        }
    }
}
