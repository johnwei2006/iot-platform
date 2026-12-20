import request from '../request';
import type { ApiResponse } from '@/types';

/** 视频设备实体（对应 iot_video） */
export interface VideoEntity {
  id: string;
  orgCode?: string;
  /** 关联区域ID（iot_area.id） */
  areaId?: string;
  /** 区域名称（后端聚合下发） */
  areaName?: string;
  cameraId?: string;
  /** 设备名称 */
  cameraName: string;
  sourceCode?: string;
  firm?: number;
  /** 厂商名称（后端聚合下发） */
  firmName?: string;
  deviceSerial: string;
  /** 通道号 */
  channel?: string;
  /** 缩略图URL */
  imageurl?: string;
  isCameraTask?: number;
  isHide?: number;
  /** 在线状态：1 在线 / 0 离线 / null 未知 */
  status?: number | null;
  longitude?: string;
  latitude?: string;
  appkey?: string;
  sort?: number;
  createTime?: string;
  updateTime?: string;
}

/** 视频设备可编辑字段 */
export type VideoInput = Partial<VideoEntity> & Pick<VideoEntity, 'cameraName' | 'deviceSerial'>;

/** 取流地址 */
export interface VideoStream {
  /** 流地址 */
  url: string;
  /** 播放协议：flv / hls */
  protocol: string;
}

/** 机构云平台凭证（appSecret 不明文回传） */
export interface VideoCredential {
  id: string;
  orgCode?: string;
  firm: number;
  firmName?: string;
  appKey: string;
  appSecretMask?: string;
  sort?: number;
}

/** 凭证输入；修改时 appSecret 留空表示不修改 */
export interface VideoCredentialInput {
  orgCode?: string;
  firm: number;
  appKey: string;
  appSecret: string;
  sort?: number;
}

/** 预置点 */
export interface VideoPreset {
  id: string;
  videoId: string;
  orgCode?: string;
  presetIndex: number;
  presetName?: string;
  imageurl?: string;
  createTime?: string;
}

/** 视频设备列表 */
export function listVideos(): Promise<ApiResponse<VideoEntity[]>> {
  return request<VideoEntity[]>({ url: '/api/videos', method: 'GET' });
}

/** 单条视频设备 */
export function getVideo(id: string): Promise<ApiResponse<VideoEntity>> {
  return request<VideoEntity>({ url: `/api/videos/${id}`, method: 'GET' });
}

/** 新增视频设备 */
export function createVideo(data: VideoInput): Promise<ApiResponse<VideoEntity>> {
  return request<VideoEntity>({ url: '/api/videos', method: 'POST', data });
}

/** 修改视频设备 */
export function updateVideo(id: string, data: VideoInput): Promise<ApiResponse<VideoEntity>> {
  return request<VideoEntity>({ url: `/api/videos/${id}`, method: 'PUT', data });
}

/** 删除视频设备 */
export function deleteVideo(id: string): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: `/api/videos/${id}`, method: 'DELETE' });
}

/** 移动视频设备到区域 */
export function moveVideo(id: string, areaId?: string): Promise<ApiResponse<VideoEntity>> {
  return request<VideoEntity>({ url: `/api/videos/${id}/move`, method: 'PATCH', data: { areaId } });
}

/** 将摄像头复制到目标机构 */
export function allocateVideos(ids: string[], targetOrgCode: string): Promise<ApiResponse<VideoEntity[]>> {
  return request<VideoEntity[]>({ url: '/api/videos/allocate', method: 'POST', data: { ids, targetOrgCode } });
}

/**
 * 取直播地址（实时向云平台申请，不落库）。
 *
 * @param quality 1=高清主码流 2=流畅子码流
 */
export function getVideoLive(id: string, quality = 1): Promise<ApiResponse<VideoStream>> {
  return request<VideoStream>({ url: `/api/videos/${id}/live`, method: 'GET', params: { quality } });
}

/**
 * 取回放地址。
 *
 * @param quality 1=高清主码流 2=流畅子码流
 * @param startTime 开始时间 yyyy-MM-dd HH:mm:ss
 * @param endTime 结束时间 yyyy-MM-dd HH:mm:ss
 */
export function getVideoPlayback(
  id: string,
  quality = 1,
  startTime?: string,
  endTime?: string,
): Promise<ApiResponse<VideoStream>> {
  return request<VideoStream>({
    url: `/api/videos/${id}/playback`,
    method: 'GET',
    params: { quality, startTime, endTime },
  });
}

/** 云台控制：direction 0=左 1=右 2=上 3=下 8=放大 9=缩小 */
export function controlVideo(
  id: string,
  direction: number,
  start: boolean,
  speed = 4,
): Promise<ApiResponse<boolean>> {
  return request<boolean>({
    url: `/api/videos/${id}/ptz`,
    method: 'POST',
    data: { direction, start, speed },
  });
}

/** 抓图并返回厂商图片 URL */
export function captureVideo(id: string): Promise<ApiResponse<string>> {
  return request<string>({ url: `/api/videos/${id}/capture`, method: 'POST' });
}

/** 预置点列表 */
export function listVideoPresets(id: string): Promise<ApiResponse<VideoPreset[]>> {
  return request<VideoPreset[]>({ url: `/api/videos/${id}/presets`, method: 'GET' });
}

/** 新增预置点 */
export function addVideoPreset(
  id: string,
  data: { presetName?: string; index?: number; imageurl?: string },
): Promise<ApiResponse<VideoPreset>> {
  return request<VideoPreset>({ url: `/api/videos/${id}/presets`, method: 'POST', data });
}

/** 调用预置点 */
export function moveVideoPreset(id: string, index: number): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: `/api/videos/${id}/presets/${index}/move`, method: 'POST' });
}

/** 删除预置点 */
export function deleteVideoPreset(id: string, presetId: string): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: `/api/videos/${id}/presets/${presetId}`, method: 'DELETE' });
}

/** 机构凭证列表 */
export function listVideoCredentials(): Promise<ApiResponse<VideoCredential[]>> {
  return request<VideoCredential[]>({ url: '/api/videos/credentials', method: 'GET' });
}

/** 新增机构凭证（后端会先验证有效性） */
export function createVideoCredential(data: VideoCredentialInput): Promise<ApiResponse<VideoCredential>> {
  return request<VideoCredential>({ url: '/api/videos/credentials', method: 'POST', data });
}

/** 修改机构凭证；appSecret 留空表示不修改 */
export function updateVideoCredential(
  id: string,
  data: VideoCredentialInput,
): Promise<ApiResponse<VideoCredential>> {
  return request<VideoCredential>({ url: `/api/videos/credentials/${id}`, method: 'PUT', data });
}

/** 删除机构凭证 */
export function deleteVideoCredential(id: string): Promise<ApiResponse<boolean>> {
  return request<boolean>({ url: `/api/videos/credentials/${id}`, method: 'DELETE' });
}
