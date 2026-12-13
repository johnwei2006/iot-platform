package com.iot.platform.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.model.Area;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.SensorReading;
import com.iot.platform.mapper.AdminOrgMapper;
import com.iot.platform.repository.device.DeviceCtrlRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.repository.sensor.SensorRepository;
import com.iot.platform.service.control.GatewayEntry;
import com.iot.platform.service.device.DeviceCtrlService;
import com.iot.platform.service.sensor.SensorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 生产管理服务：生产阶段设备入库与分配。
 *
 * <p>与业务管理的差异：设备在创建时不属于任何机构（orgCode 为空），
 * 编号由后端按统一编码规则生成，分配网关到机构时
 * 所属节点、传感器与控制设备同步级联分配。</p>
 *
 * <p>统一编码规则：</p>
 * <ul>
 *   <li>网关 11 位：2 位类型（10-4G、20-5G、30-工控、40-第三方）+ 6 位生产日期 YYMMDD + 3 位当日流水；</li>
 *   <li>节点 11 位：2 位类型（a0-采集、b0-控制、c0-虚拟、d0-第三方）+ 6 位生产日期 YYMMDD + 3 位当日流水；</li>
 *   <li>传感器 13 位：归属节点编码首两位中的第二位改为 1，余下 9 位保持 + 2 位通道号；</li>
 *   <li>控制设备 13 位：归属节点编码首两位中的第二位改为 2，余下 9 位保持 + 2 位通道号。</li>
 * </ul>
 */
@Service
public class ProductionService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyMMdd");
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    private GatewayRepository gatewayRepository;
    @Autowired
    private NodeRepository nodeRepository;
    @Autowired
    private SensorRepository sensorRepository;
    @Autowired
    private DeviceCtrlRepository deviceCtrlRepository;
    @Autowired
    private SensorService sensorService;
    @Autowired
    private DeviceCtrlService deviceCtrlService;
    @Autowired
    private AreaService areaService;
    @Autowired
    private AdminOrgMapper orgMapper;

    /* ---------- 编号生成 ---------- */

    /**
     * 按前缀 + 3 位当日流水生成网关/节点编号。
     * 示例：4G 网关 10261128001、采集节点 a0261128001。
     *
     * @param prefix 类型前缀（2 位）+ 生产日期 YYMMDD（6 位）
     */
    public synchronized String generateCode(Kind kind, String prefix) {
        String maxCode = kind.maxCode(this, prefix);
        int max = 0;
        if (maxCode != null && maxCode.length() > prefix.length()) {
            try {
                max = Integer.parseInt(maxCode.substring(prefix.length()));
            } catch (NumberFormatException ignored) {
                // 非本规则生成的编码，跳过
            }
        }
        return prefix + String.format("%03d", max + 1);
    }

    /** 传感器/控制设备编号：归属节点编码（第二位改写为 1/2）+ 2 位通道号。 */
    public String generateChildCode(String nodeCode, String channel, char mark) {
        if (nodeCode == null || nodeCode.isBlank() || nodeCode.length() < 2) {
            throw new IllegalArgumentException("生成编号需要先选择归属节点");
        }
        if (channel == null || channel.isBlank()) {
            throw new IllegalArgumentException("生成编号需要先填写通道号");
        }
        String ch = channel.trim();
        if (ch.matches("\\d+")) {
            ch = String.format("%02d", Integer.parseInt(ch));
        }
        if (ch.length() != 2) {
            throw new IllegalArgumentException("通道号必须为 2 位");
        }
        return nodeCode.charAt(0) + String.valueOf(mark) + nodeCode.substring(2) + ch;
    }

    /** 表单展示用：按类型/归属节点生成下一个可用编号预览（信息不足返回空串）。 */
    public String nextCode(Kind kind, Integer type, String nodeCode, String channel) {
        return switch (kind) {
            case GATEWAY -> generateCode(kind, gatewayPrefix(type) + LocalDate.now().format(DAY));
            case NODE -> generateCode(kind, nodePrefix(type) + LocalDate.now().format(DAY));
            case SENSOR -> childPreview(nodeCode, channel, '1');
            case CTRL -> childPreview(nodeCode, channel, '2');
        };
    }

    private String childPreview(String nodeCode, String channel, char mark) {
        try {
            return generateChildCode(nodeCode, channel, mark);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /** 网关类型前缀：1-4G→10，2-工控→30，3-5G→20，其它/第三方→40。 */
    static String gatewayPrefix(Integer gatewayType) {
        if (gatewayType == null) return "40";
        return switch (gatewayType) {
            case 1 -> "10";
            case 2 -> "30";
            case 3 -> "20";
            default -> "40";
        };
    }

    /** 节点类型前缀：1-采集→a0，2-控制→b0，3-虚拟→c0，其它/第三方→d0。 */
    static String nodePrefix(Integer nodeType) {
        if (nodeType == null) return "d0";
        return switch (nodeType) {
            case 1 -> "a0";
            case 2 -> "b0";
            case 3 -> "c0";
            default -> "d0";
        };
    }

    /** 编号是否可用（排除当前编辑记录；空编码视为不可用）。 */
    public boolean codeAvailable(Kind kind, String code, String excludeId) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return switch (kind) {
            case GATEWAY -> !gatewayRepository.existsByCode(code, excludeId);
            case NODE -> !nodeRepository.existsByCode(code, excludeId);
            case SENSOR -> !sensorRepository.existsByCode(code, excludeId);
            case CTRL -> !deviceCtrlRepository.existsByCode(code, excludeId);
        };
    }

    /** 用户自定义编码优先；留空则按前缀自动生成；重复编码拒绝入库。 */
    private String resolveCode(Kind kind, String provided, String prefix) {
        String code = provided == null ? "" : provided.trim();
        if (code.isEmpty()) {
            return generateCode(kind, prefix);
        }
        if (!codeAvailable(kind, code, null)) {
            throw new DuplicateCodeException(code);
        }
        return code;
    }

    /** 传感器/控制设备：自定义编码优先；留空则按归属节点+通道生成（信息不足或重复报错）。 */
    private String resolveChildCode(Kind kind, String provided, String nodeCode, String channel, char mark) {
        String code = provided == null ? "" : provided.trim();
        if (!code.isEmpty()) {
            if (!codeAvailable(kind, code, null)) {
                throw new DuplicateCodeException(code);
            }
            return code;
        }
        return generateChildCode(nodeCode, channel, mark);
    }

    /** 设备大类：仅决定编号所在表。 */
    public enum Kind {
        GATEWAY("GW") {
            @Override String maxCode(ProductionService svc, String prefix) {
                return svc.gatewayRepository.maxCodeByPrefix(prefix);
            }
        },
        NODE("ND") {
            @Override String maxCode(ProductionService svc, String prefix) {
                return svc.nodeRepository.maxCodeByPrefix(prefix);
            }
        },
        SENSOR("SE") {
            @Override String maxCode(ProductionService svc, String prefix) {
                return svc.sensorRepository.maxCodeByPrefix(prefix);
            }
        },
        CTRL("DE") {
            @Override String maxCode(ProductionService svc, String prefix) {
                return svc.deviceCtrlRepository.maxCodeByPrefix(prefix);
            }
        };

        final String prefix;

        Kind(String prefix) {
            this.prefix = prefix;
        }

        abstract String maxCode(ProductionService service, String prefix);
    }

    private String randomSecret() {
        StringBuilder sb = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            sb.append(Character.toUpperCase(Character.forDigit(secureRandom.nextInt(16), 16)));
        }
        return sb.toString();
    }

    /* ---------- 生产入库（orgCode 保持为空） ---------- */

    /** 创建生产网关：编号自动生成，预共享密钥随机生成，不属于任何机构。 */
    public Gateway createGateway(Gateway src, String subject) {
        Date now = new Date();
        src.setDeviceId(resolveCode(Kind.GATEWAY, src.getDeviceId(),
                gatewayPrefix(src.getGatewayType()) + LocalDate.now().format(DAY)));
        src.setId(java.util.UUID.randomUUID().toString());
        src.setCreatedAt(now);
        src.setUpdatedAt(now);
        src.setStatus("OFFLINE");
        if (src.getAuthSecret() == null || src.getAuthSecret().isBlank()) {
            src.setAuthSecret(randomSecret());
        }
        src.setOrgCode(null);
        src.setOwnerUserId(subject);
        return gatewayRepository.save(src);
    }

    /** 创建生产节点：编号自动生成，不属于任何机构。 */
    public Node createNode(Node src, String subject) {
        Date now = new Date();
        src.setNodeCode(resolveCode(Kind.NODE, src.getNodeCode(),
                nodePrefix(src.getNodeType()) + LocalDate.now().format(DAY)));
        src.setId(java.util.UUID.randomUUID().toString());
        src.setCreateTime(now);
        src.setUpdateTime(now);
        src.setCreateBy(subject);
        src.setUpdateBy(subject);
        src.setIsDeleted(0);
        src.setOnline(0);
        src.setOrgCode(null);
        src.setOwnerUserId(subject);
        return nodeRepository.save(src);
    }

    /** 创建生产传感器：编号自动生成，不属于任何机构。 */
    public Sensor createSensor(Sensor src, String subject) {
        Date now = new Date();
        src.setSensorCode(resolveChildCode(Kind.SENSOR, src.getSensorCode(), src.getNodeCode(), src.getChannel(), '1'));
        src.setId(java.util.UUID.randomUUID().toString());
        src.setCreateTime(now);
        src.setUpdateTime(now);
        src.setCreateBy(subject);
        src.setUpdateBy(subject);
        src.setIsDeleted(0);
        src.setStatus(0);
        src.setOrgCode(null);
        src.setOwnerUserId(subject);
        return sensorRepository.save(src);
    }

    /** 创建生产控制设备：编号自动生成，不属于任何机构。 */
    public DeviceCtrl createCtrl(DeviceCtrl src, String subject) {
        Date now = new Date();
        src.setDeviceCode(resolveChildCode(Kind.CTRL, src.getDeviceCode(), src.getNodeCode(), src.getChannel(), '2'));
        src.setId(java.util.UUID.randomUUID().toString());
        src.setCreateTime(now);
        src.setUpdateTime(now);
        src.setCreateBy(subject);
        src.setUpdateBy(subject);
        src.setIsDeleted(0);
        src.setOnline(0);
        src.setAuto(0);
        src.setStatus("0");
        src.setOrgCode(null);
        src.setOwnerUserId(subject);
        return deviceCtrlRepository.save(src);
    }

    /* ---------- 设备列表 ---------- */

    private static <T> com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<T> unassigned(
            com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<T> wrapper,
            com.baomidou.mybatisplus.core.toolkit.support.SFunction<T, ?> orgCode) {
        return wrapper.and(w -> w.isNull(orgCode).or().eq(orgCode, ""));
    }

    /** 全部网关（含已分配），供生产列表展示分配状态。 */
    public List<Gateway> listAllGateways() {
        return gatewayRepository.findAll();
    }

    /** 全部节点（含已分配）。 */
    public List<Node> listAllNodes() {
        return nodeRepository.findAll(Wrappers.<Node>lambdaQuery().eq(Node::getIsDeleted, 0));
    }

    /** 全部节点（含已分配），可按归属网关编码过滤。 */
    public List<Node> listAllNodes(String gatewayCode) {
        boolean hasGateway = gatewayCode != null && !gatewayCode.trim().isEmpty();
        if (!hasGateway) {
            return listAllNodes();
        }
        return nodeRepository.findAll(Wrappers.<Node>lambdaQuery()
                .eq(Node::getIsDeleted, 0)
                .eq(Node::getGatewayCode, gatewayCode.trim()));
    }

    /** 全部传感器（含已分配）。 */
    public List<Sensor> listAllSensors() {
        return sensorRepository.findAll(Wrappers.<Sensor>lambdaQuery().eq(Sensor::getIsDeleted, 0));
    }

    /** 全部传感器（含已分配），可按归属节点编码过滤。 */
    public List<Sensor> listAllSensors(String nodeCode) {
        boolean hasNode = nodeCode != null && !nodeCode.trim().isEmpty();
        if (!hasNode) {
            return listAllSensors();
        }
        return sensorRepository.findAll(Wrappers.<Sensor>lambdaQuery()
                .eq(Sensor::getIsDeleted, 0)
                .eq(Sensor::getNodeCode, nodeCode.trim()));
    }

    /** 全部控制设备（含已分配）。 */
    public List<DeviceCtrl> listAllCtrls() {
        return deviceCtrlRepository.findAll(Wrappers.<DeviceCtrl>lambdaQuery().eq(DeviceCtrl::getIsDeleted, 0));
    }

    /** 全部控制设备（含已分配），可按归属节点编码过滤。 */
    public List<DeviceCtrl> listAllCtrls(String nodeCode) {
        boolean hasNode = nodeCode != null && !nodeCode.trim().isEmpty();
        if (!hasNode) {
            return listAllCtrls();
        }
        return deviceCtrlRepository.findAll(Wrappers.<DeviceCtrl>lambdaQuery()
                .eq(DeviceCtrl::getIsDeleted, 0)
                .eq(DeviceCtrl::getNodeCode, nodeCode.trim()));
    }

    /* ---------- 平台级详情查询（生产视图不按机构过滤） ---------- */

    /** 按 id 查找节点。 */
    public Optional<Node> findNode(String id) {
        return nodeRepository.findById(id);
    }

    /** 按 id 查找传感器。 */
    public Optional<Sensor> findSensor(String id) {
        return sensorRepository.findById(id);
    }

    /** 按 id 查找控制设备。 */
    public Optional<DeviceCtrl> findCtrl(String id) {
        return deviceCtrlRepository.findById(id);
    }

    /** 全部区域（生产视图不按机构过滤）。 */
    public List<Area> listAllAreas() {
        return areaService.list();
    }

    /** 全部机构（平台级视图，用于分配机构下拉与归属机构展示）。 */
    public List<Map<String, Object>> listAllOrgs() {
        return orgMapper.findAllOrgs();
    }

    /** 传感器历史曲线（按传感器编码查询时序库）。 */
    public List<SensorReading> sensorHistory(String sensorCode, long from, long to) {
        return sensorService.history(sensorCode, from, to);
    }

    /** 控制设备 -> 下发三元组（网关编码/节点编码/通道）。 */
    public GatewayEntry gatewayEntryOf(DeviceCtrl device) {
        return deviceCtrlService.toGatewayEntry(device);
    }

    /**
     * 节点绑定/解绑网关：仅改写 gatewayCode，不改其它属性。
     *
     * <p>该操作用于网关控制台（挂载/摘除节点），与「生产入库编辑」不同，
     * 不受「已分配机构锁定」约束，也不按机构过滤 —— 网关配置本身即平台级操作。</p>
     *
     * @param gatewayCode 目标网关编码；空串表示解绑
     */
    public Node bindNodeGateway(String id, String gatewayCode) {
        Node node = nodeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("node not found: " + id));
        String target = gatewayCode == null ? "" : gatewayCode.trim();
        node.setGatewayCode(target.isEmpty() ? null : target);
        node.setUpdateTime(new Date());
        return nodeRepository.save(node);
    }

    /** 未分配机构的网关列表（归属下拉与分配操作候选）。 */
    public List<Gateway> listUnassignedGateways() {
        return gatewayRepository.findAll(unassigned(Wrappers.<Gateway>lambdaQuery(), Gateway::getOrgCode));
    }

    /** 未分配机构的节点列表（归属下拉候选）。 */
    public List<Node> listUnassignedNodes() {
        return nodeRepository.findAll(unassigned(Wrappers.<Node>lambdaQuery(), Node::getOrgCode)
                .eq(Node::getIsDeleted, 0));
    }

    /** 未分配机构的传感器列表。 */
    public List<Sensor> listUnassignedSensors() {
        return sensorRepository.findAll(unassigned(Wrappers.<Sensor>lambdaQuery(), Sensor::getOrgCode)
                .eq(Sensor::getIsDeleted, 0));
    }

    /** 未分配机构的控制设备列表。 */
    public List<DeviceCtrl> listUnassignedCtrls() {
        return deviceCtrlRepository.findAll(unassigned(Wrappers.<DeviceCtrl>lambdaQuery(), DeviceCtrl::getOrgCode)
                .eq(DeviceCtrl::getIsDeleted, 0));
    }

    /* ---------- 更新与删除（仅未分配设备允许，已分配设备锁定） ---------- */

    private static boolean isUnassigned(String orgCode) {
        return orgCode == null || orgCode.isBlank();
    }

    /** 更新生产网关（名称/类型/固件），已分配到机构则拒绝。 */
    public Gateway updateGatewayIfUnassigned(String id, Gateway patch) {
        Gateway gateway = gatewayRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("gateway not found: " + id));
        if (!isUnassigned(gateway.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        if (patch.getName() != null) gateway.setName(patch.getName());
        if (patch.getGatewayType() != null) gateway.setGatewayType(patch.getGatewayType());
        if (patch.getPic() != null) gateway.setPic(patch.getPic());
        if (patch.getLongitude() != null) gateway.setLongitude(patch.getLongitude());
        if (patch.getLatitude() != null) gateway.setLatitude(patch.getLatitude());
        gateway.setUpdatedAt(new Date());
        return gatewayRepository.save(gateway);
    }

    /** 更新生产节点（名称/归属网关/上报周期），已分配到机构则拒绝；类型、固件与虚拟节点网关保持不变。 */
    public Node updateNodeIfUnassigned(String id, Node patch) {
        Node node = nodeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("node not found: " + id));
        if (!isUnassigned(node.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        if (patch.getNodeName() != null) node.setNodeName(patch.getNodeName());
        if (patch.getGatewayCode() != null && !Integer.valueOf(3).equals(node.getNodeType())) {
            node.setGatewayCode(patch.getGatewayCode().isBlank() ? null : patch.getGatewayCode());
        }
        if (patch.getReportInterval() != null) node.setReportInterval(patch.getReportInterval());
        if (patch.getPic() != null) node.setPic(patch.getPic());
        node.setUpdateTime(new Date());
        return nodeRepository.save(node);
    }

    /** 更新生产传感器（属性/归属节点/通道），已分配到机构则拒绝。 */
    public Sensor updateSensorIfUnassigned(String id, Sensor patch) {
        Sensor sensor = sensorRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("sensor not found: " + id));
        if (!isUnassigned(sensor.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        if (patch.getSensorName() != null) sensor.setSensorName(patch.getSensorName());
        if (patch.getSensorClass() != null) sensor.setSensorClass(patch.getSensorClass());
        if (patch.getSensorClassType() != null) sensor.setSensorClassType(patch.getSensorClassType());
        if (patch.getUnit() != null) sensor.setUnit(patch.getUnit());
        if (patch.getChannel() != null) sensor.setChannel(patch.getChannel());
        if (patch.getNodeCode() != null) sensor.setNodeCode(patch.getNodeCode().isBlank() ? null : patch.getNodeCode());
        if (patch.getWarnMin() != null) sensor.setWarnMin(patch.getWarnMin());
        if (patch.getWarnMax() != null) sensor.setWarnMax(patch.getWarnMax());
        if (patch.getScale() != null) sensor.setScale(patch.getScale());
        if (patch.getReportInterval() != null) sensor.setReportInterval(patch.getReportInterval());
        if (patch.getCommandRead() != null) sensor.setCommandRead(patch.getCommandRead());
        if (patch.getPic() != null) sensor.setPic(patch.getPic());
        sensor.setUpdateTime(new Date());
        return sensorRepository.save(sensor);
    }

    /** 更新生产控制设备（属性/归属节点/通道/连接方式），已分配到机构则拒绝。 */
    public DeviceCtrl updateCtrlIfUnassigned(String id, DeviceCtrl patch) {
        DeviceCtrl device = deviceCtrlRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("device not found: " + id));
        if (!isUnassigned(device.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        if (patch.getDeviceName() != null) device.setDeviceName(patch.getDeviceName());
        if (patch.getDeviceClass() != null) device.setDeviceClass(patch.getDeviceClass());
        if (patch.getDeviceClassType() != null) device.setDeviceClassType(patch.getDeviceClassType());
        if (patch.getChannel() != null) device.setChannel(patch.getChannel());
        if (patch.getNodeCode() != null) device.setNodeCode(patch.getNodeCode().isBlank() ? null : patch.getNodeCode());
        if (patch.getConnectType() != null) device.setConnectType(patch.getConnectType());
        if (patch.getPic() != null) device.setPic(patch.getPic());
        device.setUpdateTime(new Date());
        return deviceCtrlRepository.save(device);
    }

    /** 删除生产网关（物理删除），已分配到机构则拒绝。 */
    public void deleteGatewayIfUnassigned(String id) {
        Gateway gateway = gatewayRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("gateway not found: " + id));
        if (!isUnassigned(gateway.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        gatewayRepository.deleteById(id);
    }

    /** 删除生产节点（逻辑删除），已分配到机构则拒绝。 */
    public void deleteNodeIfUnassigned(String id) {
        Node node = nodeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("node not found: " + id));
        if (!isUnassigned(node.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        nodeRepository.deleteById(id);
    }

    /** 删除生产传感器（逻辑删除），已分配到机构则拒绝。 */
    public void deleteSensorIfUnassigned(String id) {
        Sensor sensor = sensorRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("sensor not found: " + id));
        if (!isUnassigned(sensor.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        sensorRepository.deleteById(id);
    }

    /** 删除生产控制设备（逻辑删除），已分配到机构则拒绝。 */
    public void deleteCtrlIfUnassigned(String id) {
        DeviceCtrl device = deviceCtrlRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("device not found: " + id));
        if (!isUnassigned(device.getOrgCode())) {
            throw new DeviceAssignedException();
        }
        deviceCtrlRepository.deleteById(id);
    }

    /** 已分配到机构的设备拒绝在生产模块中修改/删除。 */
    public static class DeviceAssignedException extends RuntimeException {
        public DeviceAssignedException() {
            super("device already assigned to an organization");
        }
    }

    /** 自定义编号与已有设备重复。 */
    public static class DuplicateCodeException extends RuntimeException {
        public DuplicateCodeException(String code) {
            super("device code already exists: " + code);
        }
    }

    /* ---------- 级联分配机构 ---------- */

    /**
     * 分配网关到机构：网关及其下节点、传感器、控制设备同步写入 orgCode。
     *
     * @return 级联分配数量统计
     */
    @Transactional
    public AssignResult assignGateway(String gatewayId, String orgCode, String subject) {
        Gateway gateway = gatewayRepository.findById(gatewayId)
                .orElseThrow(() -> new RuntimeException("gateway not found: " + gatewayId));
        if (orgCode == null || orgCode.isBlank()) {
            throw new RuntimeException("orgCode is required");
        }
        Date now = new Date();
        gateway.setOrgCode(orgCode);
        gateway.setUpdatedAt(now);
        gatewayRepository.save(gateway);

        AssignResult result = new AssignResult();
        List<Node> nodes = nodeRepository.findAll(Wrappers.<Node>lambdaQuery()
                .eq(Node::getGatewayCode, gateway.getDeviceId())
                .eq(Node::getIsDeleted, 0));
        for (Node node : nodes) {
            node.setOrgCode(orgCode);
            node.setUpdateBy(subject);
            node.setUpdateTime(now);
            nodeRepository.save(node);
            result.nodes++;

            List<Sensor> sensors = sensorRepository.findAll(Wrappers.<Sensor>lambdaQuery()
                    .eq(Sensor::getNodeCode, node.getNodeCode())
                    .eq(Sensor::getIsDeleted, 0));
            for (Sensor sensor : sensors) {
                sensor.setOrgCode(orgCode);
                sensor.setUpdateBy(subject);
                sensor.setUpdateTime(now);
                sensorRepository.save(sensor);
                result.sensors++;
            }

            List<DeviceCtrl> ctrls = deviceCtrlRepository.findAll(Wrappers.<DeviceCtrl>lambdaQuery()
                    .eq(DeviceCtrl::getNodeCode, node.getNodeCode())
                    .eq(DeviceCtrl::getIsDeleted, 0));
            for (DeviceCtrl ctrl : ctrls) {
                ctrl.setOrgCode(orgCode);
                ctrl.setUpdateBy(subject);
                ctrl.setUpdateTime(now);
                deviceCtrlRepository.save(ctrl);
                result.devices++;
            }
        }
        return result;
    }

    /** 级联分配数量统计。 */
    public static class AssignResult {
        public int nodes;
        public int sensors;
        public int devices;
    }

    /** 按 id 查找网关（更新场景）。 */
    public Optional<Gateway> findGateway(String id) {
        return gatewayRepository.findById(id);
    }
}
