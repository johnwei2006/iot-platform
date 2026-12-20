package com.iot.platform.service.upgrade;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mapper.GatewayMapper;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.model.UpgradeHardware;
import com.iot.platform.model.UpgradeRecord;
import com.iot.platform.service.gateway.GatewayConfigDownlinkService;
import com.iot.platform.service.gateway.GatewayService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 固件上传、升级指令下发与升级管理网关分页。 */
@Service
public class FirmwareUpgradeService {

    private static final String FIRMWARE_URL_PREFIX = "/firmware/";

    private final UpgradeHardwareService hardwareService;
    private final UpgradeRecordService recordService;
    private final GatewayService gatewayService;
    private final GatewayConfigDownlinkService downlinkService;
    private final GatewayMapper gatewayMapper;

    @Value("${app.firmware.dir:/opt/iot-platform/firmware}")
    private String firmwareDir;

    @Value("${app.firmware.base-url:}")
    private String firmwareBaseUrl;

    public FirmwareUpgradeService(UpgradeHardwareService hardwareService,
                                  UpgradeRecordService recordService,
                                  GatewayService gatewayService,
                                  GatewayConfigDownlinkService downlinkService,
                                  GatewayMapper gatewayMapper) {
        this.hardwareService = hardwareService;
        this.recordService = recordService;
        this.gatewayService = gatewayService;
        this.downlinkService = downlinkService;
        this.gatewayMapper = gatewayMapper;
    }

    /** 上传固件文件并创建固件定义。md5、文件路径、文件大小由服务端计算回填。 */
    public UpgradeHardware upload(MultipartFile file, Integer firmwareType, String version,
                                  String transferProtocol, Integer differential, String baseVersion,
                                  String description, String subject, String orgCode) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择固件文件");
        if (firmwareType == null || firmwareType < 1 || firmwareType > 4) {
            throw new IllegalArgumentException("固件类型必须为 1-4");
        }
        if (version == null || version.isBlank()) throw new IllegalArgumentException("版本号不能为空");

        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        String year = String.format("%04d", today.getYear());
        String month = String.format("%02d", today.getMonthValue());
        Path dir = Paths.get(firmwareDir, year, month);
        Files.createDirectories(dir);

        String extension = extensionOf(file.getOriginalFilename());
        Path target = dir.resolve(UUID.randomUUID().toString() + extension);
        MessageDigest digest = md5Digest();
        try (InputStream in = new DigestInputStream(file.getInputStream(), digest);
             OutputStream out = Files.newOutputStream(target)) {
            in.transferTo(out);
        }
        String md5 = hex(digest.digest());
        long fileSize = Files.size(target);
        String filePath = FIRMWARE_URL_PREFIX + year + "/" + month + "/" + target.getFileName();
        String fileUrl = (firmwareBaseUrl == null || firmwareBaseUrl.isBlank())
                ? filePath : trimTrailingSlash(firmwareBaseUrl) + filePath;

        UpgradeHardware hardware = new UpgradeHardware();
        hardware.setOrgCode(orgCode);
        hardware.setFirmwareType(firmwareType);
        hardware.setAppType(firmwareType);
        hardware.setTransferProtocol(transferProtocol == null || transferProtocol.isBlank()
                ? "http" : transferProtocol.trim());
        hardware.setVersion(version.trim());
        hardware.setDifferential(differential != null && differential == 1 ? 1 : 0);
        hardware.setBaseVersion(baseVersion);
        hardware.setDescription(description);
        hardware.setFilePath(filePath);
        hardware.setFileUrl(fileUrl);
        hardware.setMd5(md5);
        hardware.setFileSize(fileSize);
        hardware.setStatus(UpgradeHardware.ENABLED);
        return hardwareService.save(hardware, subject);
    }

    public byte[] download(String id) throws IOException {
        UpgradeHardware hardware = hardwareService.get(id);
        if (hardware == null || hardware.getFilePath() == null || hardware.getFilePath().isBlank()) {
            throw new IllegalArgumentException("固件文件不存在");
        }
        Path root = Paths.get(firmwareDir).toAbsolutePath().normalize();
        String relative = hardware.getFilePath();
        if (!relative.startsWith(FIRMWARE_URL_PREFIX)) throw new IllegalArgumentException("非法的固件路径");
        Path target = root.resolve(relative.substring(FIRMWARE_URL_PREFIX.length())).normalize();
        if (!target.startsWith(root) || !Files.isRegularFile(target)) {
            throw new IllegalArgumentException("固件文件不存在");
        }
        return Files.readAllBytes(target);
    }

    /** 校验网关与固件类型后下发 0x5B 升级指令，并写入升级记录。 */
    public UpgradeRecord issue(String gatewayCode, String firmwareId, String requestId,
                               String subject, String orgPrefix, boolean superAdmin) {
        Gateway gateway = gatewayService.getByDeviceId(gatewayCode)
                .orElseThrow(() -> new IllegalArgumentException("网关不存在: " + gatewayCode));
        assertOrgAccess(gateway.getOrgCode(), orgPrefix, superAdmin);

        UpgradeHardware hardware = hardwareService.get(firmwareId);
        if (hardware == null || !UpgradeHardware.ENABLED.equals(hardware.getStatus())) {
            throw new IllegalArgumentException("固件不存在或已停用");
        }
        Integer gatewayType = gateway.getGatewayType();
        if (gatewayType == null || !gatewayType.equals(hardware.getFirmwareType())) {
            throw new IllegalArgumentException("固件类型与网关类型不匹配");
        }
        if (hardware.getAppType() == null) hardware.setAppType(gatewayType);
        if (hardware.getFileUrl() == null || hardware.getFileUrl().isBlank()) {
            throw new IllegalArgumentException("固件下载地址未生成");
        }

        String effectiveRequestId = requestId == null || requestId.isBlank()
                ? UUID.randomUUID().toString() : requestId.trim();
        UpgradeRecord existing = recordService.findByRequestId(effectiveRequestId);
        if (existing != null) return existing;

        String upgradeId = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", upgradeId);
        payload.put("appType", hardware.getAppType());
        payload.put("upgradeType", hardware.getDifferential() != null && hardware.getDifferential() == 1 ? 1 : 0);
        payload.put("version", hardware.getVersion());
        payload.put("url", hardware.getFileUrl());
        payload.put("packageSize", hardware.getFileSize() == null ? 0L : hardware.getFileSize());
        payload.put("md5", hardware.getMd5() == null ? "" : hardware.getMd5());

        GatewayCommandLog command = downlinkService.send(gatewayCode, gatewayCode,
                ServiceType.GATEWAY_UPGRADE.getCode(), "UPGRADE", payload, effectiveRequestId, subject);

        Date now = new Date();
        UpgradeRecord record = new UpgradeRecord();
        record.setOrgCode(gateway.getOrgCode());
        record.setGatewayCode(gatewayCode);
        record.setGatewayName(gateway.getName());
        record.setFirmwareId(hardware.getId());
        record.setUpgradeId(upgradeId);
        record.setFirmwareType(hardware.getFirmwareType());
        record.setAppType(hardware.getAppType());
        record.setUpgradeType(payload.get("upgradeType") == null ? 0 : (Integer) payload.get("upgradeType"));
        record.setSourceVersion(gateway.getFirmwareVersion());
        record.setTargetVersion(hardware.getVersion());
        record.setTransferProtocol(hardware.getTransferProtocol());
        record.setUrl(hardware.getFileUrl());
        record.setMd5(hardware.getMd5());
        record.setFileSize(hardware.getFileSize());
        record.setStatusText("待上报");
        record.setPercent(0);
        record.setEventId(command.getEventId());
        record.setRequestId(effectiveRequestId);
        record.setCommandLogId(command.getId());
        record.setStartedAt(now);
        return recordService.save(record, subject);
    }

    /** 升级管理的网关分页列表（服务端分页）。 */
    public Map<String, Object> gateways(int pageNo, int pageSize, String orgKeyword, String version,
                                        Integer gatewayType, String status, List<String> orgCodes,
                                        String orgPrefix, boolean superAdmin) {
        int safePage = Math.max(1, pageNo);
        int safeSize = Math.max(1, Math.min(pageSize, 200));
        if (!superAdmin && (orgPrefix == null || orgPrefix.isEmpty())) return emptyPage(safePage, safeSize);

        LambdaQueryWrapper<Gateway> q = Wrappers.<Gateway>lambdaQuery();
        if (!superAdmin && orgPrefix != null && !orgPrefix.isEmpty()) {
            q.likeRight(Gateway::getOrgCode, orgPrefix);
        }
        if (orgCodes != null && !orgCodes.isEmpty()) q.in(Gateway::getOrgCode, orgCodes);
        if (orgKeyword != null && !orgKeyword.isBlank()) {
            String like = "%" + orgKeyword.trim() + "%";
            q.and(w -> w.like(Gateway::getName, like).or().like(Gateway::getDeviceId, like));
        }
        if (version != null && !version.isBlank()) q.like(Gateway::getFirmwareVersion, version.trim());
        if (gatewayType != null) q.eq(Gateway::getGatewayType, gatewayType);
        if (status != null && !status.isBlank()) q.eq(Gateway::getStatus, status.trim());
        q.orderByDesc(Gateway::getCreatedAt);

        Page<Gateway> result = gatewayMapper.selectPage(new Page<>(safePage, safeSize), q);
        List<Map<String, Object>> records = result.getRecords().stream().map(this::toGatewayView).toList();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("records", records);
        response.put("total", result.getTotal());
        response.put("page", result.getCurrent());
        response.put("size", result.getSize());
        response.put("pages", result.getPages());
        return response;
    }

    private Map<String, Object> toGatewayView(Gateway gateway) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("gatewayCode", gateway.getDeviceId());
        view.put("name", gateway.getName());
        view.put("orgCode", gateway.getOrgCode());
        view.put("gatewayType", gateway.getGatewayType());
        view.put("firmwareVersion", gateway.getFirmwareVersion());
        view.put("status", gateway.getStatus());
        view.put("createdAt", gateway.getCreatedAt());
        return view;
    }

    private static void assertOrgAccess(String entityOrgCode, String orgPrefix, boolean superAdmin) {
        if (superAdmin) return;
        if (orgPrefix == null || orgPrefix.isEmpty() || entityOrgCode == null
                || !entityOrgCode.startsWith(orgPrefix)) {
            throw new IllegalArgumentException("无权访问该网关");
        }
    }

    private static String extensionOf(String originalFilename) {
        if (originalFilename == null) return "";
        int dot = originalFilename.lastIndexOf('.');
        if (dot < 0 || dot == originalFilename.length() - 1) return "";
        String ext = originalFilename.substring(dot);
        return ext.length() > 8 ? "" : ext;
    }

    private static MessageDigest md5Digest() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 算法不可用", e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }

    private static String trimTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static Map<String, Object> emptyPage(int page, int size) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("records", List.of());
        response.put("total", 0L);
        response.put("page", page);
        response.put("size", size);
        response.put("pages", 0L);
        return response;
    }
}
