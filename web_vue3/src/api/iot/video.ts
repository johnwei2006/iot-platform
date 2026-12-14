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
  firm?: number;
  /** 厂商名称（后端聚合下发） */
  firmName?: string;
  deviceSerial: string;
  /** 通道号 */
  channel?: string;
  /** 缩略图URL */
  imageurl?: string;
  isHide?: number;
  /** 在线状态：1 在线 / 0 离线 / null 未知 */
  status?: number | null;
  longitude?: string;
  latitude?: string;
}

/** 取流地址 */
export interface VideoStream {
  /** 流地址 */
  url: string;
  /** 播放协议：flv / hls */
  protocol: string;
}

/** 视频设备列表 */
export function listVideos(): Promise<ApiResponse<VideoEntity[]>> {
  return request<VideoEntity[]>({ url: '/api/videos', method: 'GET' });
}

/** 单条视频设备 */
export function getVideo(id: string): Promise<ApiResponse<VideoEntity>> {
  return request<VideoEntity>({ url: `/api/videos/${id}`, method: 'GET' });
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
 * 取云回放地址（本期仅萤石支持）。
 *
 * @param quality 1=高清主码流 2=流畅子码流
 */
export function getVideoPlayback(id: string, quality = 1): Promise<ApiResponse<VideoStream>> {
  return request<VideoStream>({ url: `/api/videos/${id}/playback`, method: 'GET', params: { quality } });
}
