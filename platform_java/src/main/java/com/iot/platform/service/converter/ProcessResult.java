package com.iot.platform.service.converter;

/**
 * 一次协议处理的结果，用于日志与测试断言。
 */
public final class ProcessResult {

    public static final String STATUS_OK = "OK";
    public static final String STATUS_SKIPPED = "SKIPPED";
    public static final String STATUS_NO_SERVICE = "NO_SERVICE";
    public static final String STATUS_ERROR = "ERROR";

    private final String status;
    private final int processed;
    private final int skipped;
    private final String error;

    private ProcessResult(String status, int processed, int skipped, String error) {
        this.status = status;
        this.processed = processed;
        this.skipped = skipped;
        this.error = error;
    }

    public static ProcessResult noService() {
        return new ProcessResult(STATUS_NO_SERVICE, 0, 0, null);
    }

    public static ProcessResult skipped(String reason) {
        return new ProcessResult(STATUS_SKIPPED, 0, 0, reason);
    }

    public static ProcessResult success(int processed, int skipped) {
        return new ProcessResult(STATUS_OK, processed, skipped, null);
    }

    public static ProcessResult failure(String error) {
        return new ProcessResult(STATUS_ERROR, 0, 0, error);
    }

    public boolean isHandled() {
        return STATUS_OK.equals(status) || STATUS_ERROR.equals(status);
    }

    public int getProcessed() {
        return processed;
    }

    public int getSkipped() {
        return skipped;
    }

    public String getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }

    @Override
    public String toString() {
        return "ProcessResult{status=" + status
                + ", processed=" + processed + ", skipped=" + skipped
                + (error == null ? "" : ", error=" + error) + '}';
    }
}
