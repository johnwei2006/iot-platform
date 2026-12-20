package com.iot.platform.constant;

/** 网关升级状态（沿用平台现有 91/92 协议语义，不改动协议编号与状态含义）。 */
public final class UpgradeStatus {

    public static final int DOWNLOAD_START = 1;
    public static final int DOWNLOAD_SUCCESS = 2;
    public static final int DOWNLOAD_FAILED = 3;
    public static final int UPDATE_START = 4;
    public static final int UPDATE_SUCCESS = 5;
    public static final int UPDATE_FAILED = 6;

    private UpgradeStatus() {
    }

    public static String text(int status) {
        return switch (status) {
            case DOWNLOAD_START -> "开始下载";
            case DOWNLOAD_SUCCESS -> "下载成功";
            case DOWNLOAD_FAILED -> "下载失败";
            case UPDATE_START -> "升级开始";
            case UPDATE_SUCCESS -> "升级成功";
            case UPDATE_FAILED -> "升级失败";
            default -> "未知状态";
        };
    }

    public static boolean isTerminal(int status) {
        return status == DOWNLOAD_FAILED || status == UPDATE_SUCCESS || status == UPDATE_FAILED;
    }
}
