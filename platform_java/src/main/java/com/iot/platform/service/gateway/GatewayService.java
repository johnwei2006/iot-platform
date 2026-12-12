package com.iot.platform.service.gateway;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.iot.platform.model.Gateway;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GatewayService {

    private static final Logger log = LoggerFactory.getLogger(GatewayService.class);

    /** 预共享密钥占位掩码，更新接口收到该值视为"未修改" */
    public static final String SECRET_MASK = "******";
    private static final int SECRET_MIN_LENGTH = 8;
    private static final int SECRET_MAX_LENGTH = 64;

    @Autowired
    private GatewayRepository deviceRepository;

    /** auth-service 小程序码客户端（网关绑定码优先走小程序码，回退 H5 URL 二维码）。 */
    @Autowired(required = false)
    private com.iot.platform.security.WxaQrCodeClient wxaQrCodeClient;

    /** 绑定短码生成器：小程序码 scene 使用不可猜测短码而非真实网关编码。 */
    @Autowired(required = false)
    private com.iot.platform.security.GatewayBindTokenService bindTokenService;

    /** H5 绑定页基地址（二维码内容 {h5-base-url}/m/gw.html?g={gateway_code}）；部署时注入 IOT_H5_BASE_URL */
    @Value("${app.h5.base-url:}")
    private String h5BaseUrl;

    private final SecureRandom secureRandom = new SecureRandom();

    /** 全量列表（内部/网关路径使用）。 */
    public List<Gateway> list() {
        return deviceRepository.findAll();
    }

    /** 按安装区域过滤列表；areaId 为空时返回全量。 */
    public List<Gateway> listByArea(String areaId) {
        boolean hasArea = areaId != null && !areaId.trim().isEmpty();
        if (!hasArea) {
            return deviceRepository.findAll();
        }
        return deviceRepository.findAll(Wrappers.<Gateway>lambdaQuery()
                .eq(Gateway::getAreaId, areaId.trim()));
    }

    /**
     * 按区域 + 机构过滤列表（机构维度数据权限）。
     *
     * @param areaId   安装区域过滤，为空时不限区域
     * @param orgPrefix 机构码前缀；null 表示不限机构（超级管理员），空串表示账号未绑定机构
     * @return 可见网关列表；未绑定机构时返回空列表（fail-closed）
     */
    public List<Gateway> listByAreaAndOrg(String areaId, String orgPrefix) {
        if (orgPrefix == null) {
            return listByArea(areaId);
        }
        String prefix = orgPrefix.trim();
        if (prefix.isEmpty()) {
            return List.of();
        }
        boolean hasArea = areaId != null && !areaId.trim().isEmpty();
        if (!hasArea) {
            return deviceRepository.findByOrgCodePrefix(prefix);
        }
        return deviceRepository.findAll(Wrappers.<Gateway>lambdaQuery()
                .eq(Gateway::getAreaId, areaId.trim())
                .likeRight(Gateway::getOrgCode, prefix));
    }

    public Optional<Gateway> get(String id) {
        return deviceRepository.findById(id);
    }

    public Optional<Gateway> getByDeviceId(String deviceId) {
        return deviceRepository.findByDeviceId(deviceId);
    }

    /** 创建设备并绑定归属（ownerUserId=创建者；orgCode 未指定时回落创建者机构）。 */
    public Gateway create(Gateway d, String subject, String creatorOrgCode) {
        Date now = new Date();
        d.setCreatedAt(now);
        d.setUpdatedAt(now);
        if (d.getStatus() == null) {
            d.setStatus("OFFLINE");
        }
        if (d.getOrgCode() == null || d.getOrgCode().trim().isEmpty()) {
            d.setOrgCode(creatorOrgCode);
        }
        d.setOwnerUserId(subject);
        if (d.getAuthSecret() != null) {
            validateSecret(d.getAuthSecret());
        }
        return deviceRepository.save(d);
    }

    public Gateway update(String id, Gateway src) {
        Gateway d = deviceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("device not found: " + id));
        if (src.getName() != null) {
            d.setName(src.getName());
        }
        if (src.getIdentifierType() != null) {
            d.setIdentifierType(src.getIdentifierType());
        }
        if (src.getStatus() != null) {
            d.setStatus(src.getStatus());
        }
        if (src.getOrgCode() != null) {
            d.setOrgCode(src.getOrgCode());
        }
        if (src.getAddress() != null) {
            d.setAddress(src.getAddress());
        }
        if (src.getAreaId() != null) {
            d.setAreaId(src.getAreaId());
        }
        if (src.getLongitude() != null) {
            d.setLongitude(src.getLongitude());
        }
        if (src.getLatitude() != null) {
            d.setLatitude(src.getLatitude());
        }
        if (src.getGatewayType() != null) {
            d.setGatewayType(src.getGatewayType());
        }
        if (src.getPic() != null) {
            d.setPic(src.getPic());
        }
        // 掩码值或空值不覆盖已有密钥；显式传入新密钥时校验后更新
        if (src.getAuthSecret() != null && !SECRET_MASK.equals(src.getAuthSecret())) {
            validateSecret(src.getAuthSecret());
            d.setAuthSecret(src.getAuthSecret().trim());
        }
        d.setUpdatedAt(new Date());
        return deviceRepository.save(d);
    }

    /**
     * 更新预共享密钥；secret 为空时自动生成 32 位十六进制随机密钥。
     * @return 更新后的设备（authSecret 为掩码）
     */
    public Gateway updateSecret(String id, String secret) {
        Gateway d = deviceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("device not found: " + id));
        String newSecret = (secret == null || secret.trim().isEmpty())
                ? generateSecret() : secret.trim();
        validateSecret(newSecret);
        d.setAuthSecret(newSecret);
        d.setUpdatedAt(new Date());
        deviceRepository.save(d);
        d.setAuthSecret(SECRET_MASK);
        return d;
    }

    private void validateSecret(String secret) {
        if (secret == null) {
            return;
        }
        String s = secret.trim();
        if (s.length() < SECRET_MIN_LENGTH || s.length() > SECRET_MAX_LENGTH) {
            throw new RuntimeException("authSecret length must be between "
                    + SECRET_MIN_LENGTH + " and " + SECRET_MAX_LENGTH);
        }
    }

    private String generateSecret() {
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            sb.append(Character.toUpperCase(Character.forDigit(secureRandom.nextInt(16), 16)));
        }
        return sb.toString();
    }

    public void delete(String id) {
        deviceRepository.deleteById(id);
    }

    /** 绑定页二维码内容（{h5-base-url}/m/gw.html?g={gateway_code}），H5 回退路径使用。 */
    public String qrContent(Gateway gateway) {
        if (h5BaseUrl == null || h5BaseUrl.trim().isEmpty()) {
            throw new RuntimeException("h5 base url not configured (app.h5.base-url / IOT_H5_BASE_URL)");
        }
        String base = h5BaseUrl.trim().replaceAll("/+$", "");
        return base + "/m/gw.html?g="
                + URLEncoder.encode(gateway.getDeviceId(), StandardCharsets.UTF_8);
    }

    /**
     * 生成网关绑定二维码 PNG：优先小程序码（scene=g={gateway_code}，微信扫码直达小程序完成绑定），
     * auth-service 不可用/未配置微信时回退 H5 URL 二维码（320x320，白边 2）。
     */
    public byte[] generateQrCode(String id) {
        Gateway gateway = deviceRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("device not found: " + id));
        if (wxaQrCodeClient != null) {
            try {
                // 小程序码只携带不可猜测短码（scene=g=<token>）；真实编码仅存 Redis 映射，
                // 由 admin-service 扫码时解析，避免顺序网关编码被枚举抢占。回退 H5 仍用真实编码。
                String sceneValue = bindTokenService == null
                        ? gateway.getDeviceId() : bindTokenService.issue(gateway.getDeviceId());
                return wxaQrCodeClient.generateGatewayQrCode(sceneValue);
            } catch (RuntimeException e) {
                log.warn("wxa qrcode unavailable, fallback to H5 url qrcode: gateway={} reason={}",
                        gateway.getDeviceId(), e.getMessage());
            }
        }
        String content = qrContent(gateway);
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 320, 320,
                    Map.of(EncodeHintType.MARGIN, 2));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("generate qr code failed: " + e.getMessage(), e);
        }
    }

    public void markOnline(String deviceId) {
        Gateway d = deviceRepository.findByDeviceId(deviceId).orElseGet(() -> {
            Gateway n = new Gateway();
            n.setDeviceId(deviceId);
            n.setCreatedAt(new Date());
            return n;
        });
        d.setStatus("ONLINE");
        d.setLastSeen(new Date());
        d.setUpdatedAt(new Date());
        deviceRepository.save(d);
    }
}
