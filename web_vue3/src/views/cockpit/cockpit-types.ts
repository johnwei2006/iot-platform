import type { AreaEntity } from '@/api/iot/area';
import type { EquipmentEntity } from '@/api/iot/equipment';
import type { DeviceCtrlEntity } from '@/api/iot/device';
import type { NodeEntity } from '@/api/iot/node';
import type { SensorEntity } from '@/api/iot/sensor';
import type { Device } from '@/types';
import type { RealtimeStatus } from '@/types/kb';

export type CockpitEntityKind = 'gateway' | 'node' | 'equipment';
export type PositionSource = 'self' | 'area' | 'org';

export interface CockpitPosition {
  lng: number;
  lat: number;
  source: PositionSource;
}

export interface CockpitAreaFeature {
  id: string;
  name: string;
  path: [number, number][];
  center: [number, number];
  area: AreaEntity;
}

export interface CockpitEntity {
  kind: CockpitEntityKind;
  id: string;
  refId: string;
  name: string;
  position: CockpitPosition;
  areaId?: string;
  gatewayCode?: string;
  status?: string;
  online: boolean;
  detail: Record<string, string>;
}

export interface CockpitMetric {
  key: string;
  label: string;
  value: string;
  unit: string;
  code?: string;
  icon: string;
}

export interface CockpitStats {
  areaCount: number;
  gatewayCount: number;
  nodeCount: number;
  sensorCount: number;
  equipmentCount: number;
  controlDeviceCount: number;
  onlineGateway: number;
  onlineNode: number;
}

export interface SensorLatest {
  value: number;
  unit?: string;
  time?: number;
}

export interface CockpitDataset {
  areas: AreaEntity[];
  areaFeatures: CockpitAreaFeature[];
  gateways: Device[];
  nodes: NodeEntity[];
  sensors: SensorEntity[];
  equipments: EquipmentEntity[];
  controlDevices: DeviceCtrlEntity[];
  realtime: RealtimeStatus[];
  entities: CockpitEntity[];
  sensorsByNode: Record<string, SensorEntity[]>;
  sensorLatest: Record<string, SensorLatest>;
  stats: CockpitStats;
  metrics: CockpitMetric[];
  errors: string[];
}
