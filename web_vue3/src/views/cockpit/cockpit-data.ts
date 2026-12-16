import { listAreas, parseBoundary, type AreaEntity } from '@/api/iot/area';
import { listDevices, listRealtime } from '@/api/iot/gateway';
import { listNodes, type NodeEntity } from '@/api/iot/node';
import { listSensors, type SensorEntity } from '@/api/iot/sensor';
import { listEquipments, getEquipment, type EquipmentDetail, type EquipmentEntity } from '@/api/iot/equipment';
import { listControlDevices, type DeviceCtrlEntity } from '@/api/iot/device';
import type { Device } from '@/types';
import type { RealtimeStatus } from '@/types/kb';
import { mapCenterForOrg } from '@/utils/map';
import { centroid, mapWithLimit, METRIC_RULES, metricFromRule, numberValue, resolvePosition, valueOf } from './cockpit-utils';
import type {
  CockpitAreaFeature,
  CockpitDataset,
  CockpitEntity,
  CockpitMetric,
  CockpitPosition,
  CockpitStats,
  PositionSource,
  SensorLatest,
} from './cockpit-types';

export type {
  CockpitAreaFeature,
  CockpitDataset,
  CockpitEntity,
  CockpitEntityKind,
  CockpitMetric,
  CockpitPosition,
  CockpitStats,
  PositionSource,
  SensorLatest,
} from './cockpit-types';

const NODE_TYPE_LABELS: Record<number, string> = {
  1: '采集节点',
  2: '控制节点',
  3: '综合节点',
};

export async function loadCockpitData(): Promise<CockpitDataset> {
  const errors: string[] = [];
  const [areaResult, gatewayResult, nodeResult, sensorResult, equipmentResult, controlResult, realtimeResult] = await Promise.allSettled([
    listAreas().then((res) => res.data || []),
    listDevices().then((res) => res.data || []),
    listNodes().then((res) => res.data || []),
    listSensors().then((res) => res.data || []),
    listEquipments().then((res) => res.data || []),
    listControlDevices().then((res) => res.data || []),
    listRealtime().then((res) => res.data || []),
  ]);

  const areas = valueOf(areaResult, '区域', [] as AreaEntity[], errors);
  const gateways = valueOf(gatewayResult, '网关', [] as Device[], errors);
  const nodes = valueOf(nodeResult, '节点', [] as NodeEntity[], errors);
  const sensors = valueOf(sensorResult, '传感器', [] as SensorEntity[], errors);
  const equipments = valueOf(equipmentResult, '装备', [] as EquipmentEntity[], errors);
  const controlDevices = valueOf(controlResult, '控制设备', [] as DeviceCtrlEntity[], errors);
  const realtime = valueOf(realtimeResult, '实时状态', [] as RealtimeStatus[], errors);

  const orgCenter = mapCenterForOrg().center;
  const areaFeatures: CockpitAreaFeature[] = areas.flatMap((area) => {
    const path = parseBoundary(area.boundary);
    if (!path.length) return [];
    return [{ id: area.id, name: area.areaName, path, center: centroid(path), area }];
  }).filter((feature) => feature.id);
  const areaCenterMap = new Map(areaFeatures.map((feature) => [feature.id, feature.center]));

  const realtimeByDevice = new Map(realtime.filter((item) => item.deviceId).map((item) => [item.deviceId, item]));
  const realtimeByNode = new Map(realtime.filter((item) => item.nodeId).map((item) => [item.nodeId, item]));
  const sensorsByNode: Record<string, SensorEntity[]> = {};
  const sensorsByCode = new Map<string, SensorEntity>();
  const nodeByCode = new Map<string, NodeEntity>();
  const controlByCode = new Map<string, DeviceCtrlEntity>();

  sensors.forEach((sensor) => {
    if (sensor.nodeCode) {
      if (!sensorsByNode[sensor.nodeCode]) sensorsByNode[sensor.nodeCode] = [];
      sensorsByNode[sensor.nodeCode].push(sensor);
    }
    if (sensor.sensorCode) sensorsByCode.set(sensor.sensorCode, sensor);
  });
  nodes.forEach((node) => {
    if (node.nodeCode) nodeByCode.set(node.nodeCode, node);
  });
  controlDevices.forEach((device) => {
    if (device.deviceCode) controlByCode.set(device.deviceCode, device);
  });

  const sensorLatest: Record<string, SensorLatest> = {};
  realtime.forEach((status) => {
    (status.sensors || []).forEach((sensor) => {
      const value = numberValue(sensor.sensorValue);
      if (!sensor.sensorCode || value === null) return;
      sensorLatest[sensor.sensorCode] = {
        value,
        unit: sensor.unit,
        time: numberValue(status.updatedAt || status.lastSeen) || undefined,
      };
    });
  });

  const areaNameOf = (areaId?: string): string => areaFeatures.find((feature) => feature.id === areaId)?.name || '未分配区域';
  const positionForArea = (areaId?: string): { center: [number, number]; source: PositionSource } => {
    const center = areaId ? areaCenterMap.get(areaId) : undefined;
    return center ? { center, source: 'area' } : { center: orgCenter, source: 'org' };
  };
  const nodeOnline = (node: NodeEntity): boolean => {
    if (node.online === 1) return true;
    const status = node.id ? realtimeByNode.get(node.id) : undefined;
    return status?.status === 'ONLINE';
  };

  const gatewayEntities: CockpitEntity[] = gateways.filter((gateway) => gateway.deviceId).map((gateway) => {
    const fallback = positionForArea(gateway.areaId);
    const status = realtimeByDevice.get(gateway.deviceId)?.status || gateway.status || 'UNKNOWN';
    return {
      kind: 'gateway',
      id: `gateway:${gateway.id || gateway.deviceId}`,
      refId: gateway.deviceId,
      name: gateway.name || gateway.deviceId,
      position: resolvePosition(gateway.longitude, gateway.latitude, fallback.center, fallback.source),
      areaId: gateway.areaId,
      status,
      online: status === 'ONLINE',
      detail: {
        '网关编码': gateway.deviceId,
        '网关名称': gateway.name || '-',
        '安装区域': areaNameOf(gateway.areaId),
        '网关类型': gateway.gatewayType ? String(gateway.gatewayType) : '-',
        '在线状态': status === 'ONLINE' ? '在线' : '离线',
        '最后上报': gateway.lastSeen || '-',
      },
    };
  });

  const nodeEntities: CockpitEntity[] = nodes.filter((node) => node.nodeCode).map((node) => {
    const fallback = positionForArea(node.areaId);
    const online = nodeOnline(node);
    const type = node.nodeType ? (NODE_TYPE_LABELS[node.nodeType] || `类型${node.nodeType}`) : '-';
    return {
      kind: 'node',
      id: `node:${node.id || node.nodeCode}`,
      refId: node.nodeCode,
      name: node.nodeName || node.nodeCode,
      position: resolvePosition(node.longitude, node.latitude, fallback.center, fallback.source),
      areaId: node.areaId,
      gatewayCode: node.gatewayCode,
      status: online ? 'ONLINE' : 'OFFLINE',
      online,
      detail: {
        '节点编码': node.nodeCode,
        '节点名称': node.nodeName || '-',
        '安装区域': areaNameOf(node.areaId),
        '网关编码': node.gatewayCode || '-',
        '节点类型': type,
        '在线状态': online ? '在线' : '离线',
        '最后上报': node.lastReportTime || '-',
      },
    };
  });

  const equipmentDetails = await mapWithLimit(
    equipments.filter((equipment) => equipment.id),
    8,
    (equipment) => getEquipment(equipment.id as string)
      .then((res) => res.data)
      .catch((error: unknown) => {
        console.error('[cockpit] 装备成员加载失败:', error);
        errors.push(`装备「${equipment.name || equipment.code || equipment.id}」成员加载失败`);
        return null as EquipmentDetail | null;
      }),
  );
  const detailByEquipment = new Map<string, EquipmentDetail | null>();
  equipments.filter((equipment) => equipment.id).forEach((equipment, index) => {
    detailByEquipment.set(equipment.id as string, equipmentDetails[index] || null);
  });

  const equipmentEntities: CockpitEntity[] = equipments.filter((equipment) => equipment.id).map((equipment) => {
    const detail = detailByEquipment.get(equipment.id as string);
    let position: CockpitPosition | null = null;
    for (const member of detail?.sensors || []) {
      const sensor = member.sensorCode ? sensorsByCode.get(member.sensorCode) : undefined;
      const node = sensor?.nodeCode ? nodeByCode.get(sensor.nodeCode) : undefined;
      if (node) {
        position = resolvePosition(node.longitude, node.latitude, orgCenter, 'org');
        break;
      }
    }
    if (!position) {
      for (const member of detail?.devices || []) {
        const device = member.deviceCode ? controlByCode.get(member.deviceCode) : undefined;
        if (device && numberValue(device.longitude) !== null) {
          position = resolvePosition(device.longitude, device.latitude, orgCenter, 'org');
          break;
        }
        const node = device?.nodeCode ? nodeByCode.get(device.nodeCode) : undefined;
        if (node) {
          position = resolvePosition(node.longitude, node.latitude, orgCenter, 'org');
          break;
        }
      }
    }
    if (!position) position = { lng: orgCenter[0], lat: orgCenter[1], source: 'org' };
    const sourceText = position.source === 'self' ? '关联节点定位' : '机构中心（暂无成员坐标）';
    return {
      kind: 'equipment',
      id: `equipment:${equipment.id}`,
      refId: equipment.code || (equipment.id as string),
      name: equipment.name || equipment.code || '未命名装备',
      position,
      status: 'UNKNOWN',
      online: false,
      detail: {
        '装备编码': equipment.code || '-',
        '装备类型': equipment.classCode || '-',
        '成员传感器': String(detail?.sensors?.length ?? 0),
        '成员设备': String(detail?.devices?.length ?? 0),
        '定位来源': sourceText,
      },
    };
  });

  const stats: CockpitStats = {
    areaCount: areas.length,
    gatewayCount: gateways.length,
    nodeCount: nodes.length,
    sensorCount: sensors.length,
    equipmentCount: equipments.length,
    controlDeviceCount: controlDevices.length,
    onlineGateway: gatewayEntities.filter((entity) => entity.online).length,
    onlineNode: nodeEntities.filter((entity) => entity.online).length,
  };

  const allRealtimeSensors = realtime.flatMap((status) => status.sensors || []);
  const metrics = METRIC_RULES
    .map((rule) => metricFromRule(rule, allRealtimeSensors))
    .filter((metric): metric is CockpitMetric => metric !== null);

  return {
    areas,
    areaFeatures,
    gateways,
    nodes,
    sensors,
    equipments,
    controlDevices,
    realtime,
    entities: [...gatewayEntities, ...nodeEntities, ...equipmentEntities],
    sensorsByNode,
    sensorLatest,
    stats,
    metrics,
    errors,
  };
}
