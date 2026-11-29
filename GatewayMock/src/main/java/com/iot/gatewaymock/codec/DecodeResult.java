package com.iot.gatewaymock.codec;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 网关侧的业务解码结果。
 *
 * <p>与 platform_java codec 模块的 DecodeResult 语义保持一致：
 * OK/EMPTY 为成功，UNSUPPORTED 表示协议无 schema、加密或编码不支持，
 * FAILED 表示报文截断、字段缺失等真实解析错误。
 */
public final class DecodeResult {

    public enum Status {
        OK, EMPTY, UNSUPPORTED, FAILED
    }

    private final Status status;
    private final JsonNode business;
    private final String error;
    private final byte[] raw;

    private DecodeResult(Status status, JsonNode business, String error, byte[] raw) {
        this.status = status;
        this.business = business;
        this.error = error;
        this.raw = raw;
    }

    public static DecodeResult ok(JsonNode business) {
        return new DecodeResult(Status.OK, business, null, null);
    }

    public static DecodeResult empty(JsonNode business) {
        return new DecodeResult(Status.EMPTY, business, null, null);
    }

    public static DecodeResult unsupported(String error, byte[] raw) {
        return new DecodeResult(Status.UNSUPPORTED, null, error, raw);
    }

    public static DecodeResult failed(String error, byte[] raw) {
        return new DecodeResult(Status.FAILED, null, error, raw);
    }

    public Status getStatus() {
        return status;
    }

    public JsonNode getBusiness() {
        return business;
    }

    public String getError() {
        return error;
    }

    public byte[] getRaw() {
        return raw;
    }

    public boolean isSuccess() {
        return status == Status.OK || status == Status.EMPTY;
    }

    @Override
    public String toString() {
        if (error != null) {
            return status + "(" + error + ")";
        }
        return status.toString();
    }
}
