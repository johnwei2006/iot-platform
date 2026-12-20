package com.iot.platform.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.common.ApiResponse;
import com.iot.platform.controller.ScopeContexts;
import com.iot.platform.model.UpgradeHardware;
import com.iot.platform.model.UpgradeRecord;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.upgrade.FirmwareUpgradeService;
import com.iot.platform.service.upgrade.UpgradeHardwareService;
import com.iot.platform.service.upgrade.UpgradeRecordService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 固件管理、升级指令下发、升级历史与步骤。 */
@RestController
@RequestMapping("/api")
public class FirmwareUpgradeController {

    private static final String FIRMWARE_PAGE = "production:gateway_firmware:firmware:page";
    private static final String FIRMWARE_CREATE = "production:gateway_firmware:firmware:create";
    private static final String FIRMWARE_EDIT = "production:gateway_firmware:firmware:edit";
    private static final String FIRMWARE_DELETE = "production:gateway_firmware:firmware:delete";
    private static final String UPGRADE_PAGE = "production:gateway_firmware:upgrade:page";
    private static final String UPGRADE_ISSUE = "production:gateway_firmware:upgrade:issue";
    private static final String HISTORY_PAGE = "production:gateway_firmware:history:page";
    private static final String HISTORY_VIEW = "production:gateway_firmware:history:view";

    private final FirmwareUpgradeService upgradeService;
    private final UpgradeHardwareService hardwareService;
    private final UpgradeRecordService recordService;
    private final ObjectMapper mapper;

    public FirmwareUpgradeController(FirmwareUpgradeService upgradeService,
                                     UpgradeHardwareService hardwareService,
                                     UpgradeRecordService recordService,
                                     ObjectMapper mapper) {
        this.upgradeService = upgradeService;
        this.hardwareService = hardwareService;
        this.recordService = recordService;
        this.mapper = mapper;
    }

    @PostMapping("/firmware/upload")
    @RequirePerm({FIRMWARE_CREATE, FIRMWARE_PAGE})
    public ApiResponse<?> upload(@RequestParam("file") MultipartFile file,
                                 @RequestParam("firmwareType") Integer firmwareType,
                                 @RequestParam(value = "version", required = false) String version,
                                 @RequestParam(value = "transferProtocol", required = false) String transferProtocol,
                                 @RequestParam(value = "differential", required = false) Integer differential,
                                 @RequestParam(value = "baseVersion", required = false) String baseVersion,
                                 @RequestParam(value = "description", required = false) String description,
                                 HttpServletRequest request) throws IOException {
        ScopeContexts ctx = ScopeContexts.of(request);
        String orgCode = ctx.isSuperAdmin() ? null : ctx.orgCode;
        return ApiResponse.success(upgradeService.upload(file, firmwareType, version, transferProtocol,
                differential, baseVersion, description, ctx.subject, orgCode));
    }

    @GetMapping("/firmware")
    @RequirePerm(FIRMWARE_PAGE)
    public ApiResponse<?> firmwares(@RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String transferProtocol,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) Integer firmwareType,
                                    @RequestParam(required = false) Integer differential,
                                    @RequestParam(required = false) String startDate,
                                    @RequestParam(required = false) String endDate,
                                    HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(hardwareService.page(page, size, transferProtocol, keyword, firmwareType,
                differential, startDate, endDate, ctx.orgPrefix()));
    }

    @PutMapping("/firmware/{id}")
    @RequirePerm({FIRMWARE_EDIT, FIRMWARE_PAGE})
    public ApiResponse<?> updateFirmware(@PathVariable String id,
                                         @RequestBody Map<String, Object> body,
                                         HttpServletRequest request) {
        UpgradeHardware current = hardwareService.get(id);
        if (current == null) return ApiResponse.fail(400, "固件不存在");
        UpgradeHardware update = mapper.convertValue(body, UpgradeHardware.class);
        update.setId(id);
        update.setFilePath(current.getFilePath());
        update.setFileUrl(current.getFileUrl());
        update.setMd5(current.getMd5());
        update.setFileSize(current.getFileSize());
        update.setCreateBy(current.getCreateBy());
        update.setCreateTime(current.getCreateTime());
        update.setIsDeleted(current.getIsDeleted());
        update.setOrgCode(current.getOrgCode());
        return ApiResponse.success(hardwareService.save(update, ScopeContexts.of(request).subject));
    }

    @DeleteMapping("/firmware/{id}")
    @RequirePerm({FIRMWARE_DELETE, FIRMWARE_PAGE})
    public ApiResponse<?> deleteFirmware(@PathVariable String id, HttpServletRequest request) {
        if (recordService.countByFirmwareId(id) > 0) {
            return ApiResponse.fail(400, "该固件已被升级记录引用，不能删除");
        }
        hardwareService.delete(id, ScopeContexts.of(request).subject);
        return ApiResponse.success(true);
    }

    @GetMapping("/firmware/{id}/download")
    @RequirePerm(FIRMWARE_PAGE)
    public ResponseEntity<byte[]> downloadFirmware(@PathVariable String id) throws IOException {
        UpgradeHardware hardware = hardwareService.get(id);
        if (hardware == null) return ResponseEntity.notFound().build();
        byte[] bytes = upgradeService.download(id);
        String filename = hardware.getVersion() == null ? "firmware.bin" : hardware.getVersion() + ".bin";
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @GetMapping("/gateway-upgrade/gateways")
    @RequirePerm(UPGRADE_PAGE)
    public ApiResponse<?> gateways(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(defaultValue = "20") int size,
                                   @RequestParam(required = false) String orgName,
                                   @RequestParam(required = false) String version,
                                   @RequestParam(required = false) Integer gatewayType,
                                   @RequestParam(required = false) String status,
                                   @RequestParam(required = false) String orgCodes,
                                   HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        List<String> codes = orgCodes == null || orgCodes.isBlank()
                ? List.of()
                : Arrays.stream(orgCodes.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return ApiResponse.success(upgradeService.gateways(page, size, orgName, version, gatewayType,
                status, codes, ctx.orgPrefix(), ctx.isSuperAdmin()));
    }

    @PostMapping("/gateway-upgrade/issue")
    @RequirePerm({UPGRADE_ISSUE, UPGRADE_PAGE})
    public ApiResponse<?> issue(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String gatewayCode = str(body, "gatewayCode");
        String firmwareId = str(body, "firmwareId");
        String requestId = str(body, "requestId");
        if (gatewayCode == null || gatewayCode.isEmpty()) return ApiResponse.fail(400, "网关编码不能为空");
        if (firmwareId == null || firmwareId.isEmpty()) return ApiResponse.fail(400, "固件不能为空");
        ScopeContexts ctx = ScopeContexts.of(request);
        try {
            UpgradeRecord record = upgradeService.issue(gatewayCode, firmwareId, requestId,
                    ctx.subject, ctx.orgPrefix(), ctx.isSuperAdmin());
            return ApiResponse.success(record);
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @GetMapping("/gateway-upgrade/records")
    @RequirePerm(HISTORY_PAGE)
    public ApiResponse<?> records(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  @RequestParam(required = false) String gatewayCode,
                                  @RequestParam(required = false) String version,
                                  @RequestParam(required = false) Integer firmwareType,
                                  @RequestParam(required = false) Integer status,
                                  @RequestParam(required = false) String startDate,
                                  @RequestParam(required = false) String endDate,
                                  HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(recordService.page(page, size, gatewayCode, version, firmwareType,
                status, startDate, endDate, ctx.orgPrefix()));
    }

    @GetMapping("/gateway-upgrade/records/{id}/steps")
    @RequirePerm({HISTORY_VIEW, HISTORY_PAGE})
    public ApiResponse<?> steps(@PathVariable String id, HttpServletRequest request) {
        UpgradeRecord record = recordService.findById(id);
        ScopeContexts ctx = ScopeContexts.of(request);
        if (record == null || !ctx.canAccess(record.getOrgCode())) return ApiResponse.fail(404, "升级记录不存在");
        return ApiResponse.success(recordService.steps(id));
    }

    private static String str(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : value.toString();
    }
}
