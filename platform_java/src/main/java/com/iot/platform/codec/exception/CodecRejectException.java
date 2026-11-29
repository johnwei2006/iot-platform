package com.iot.platform.codec.exception;

/**
 * 报文必须被拒绝的异常：上行触发 nack（不重入队）进 DLQ；下行先把原消息送 DLQ 再向上抛出。
 * 不受 fail-open 影响，用于信封无法解析、fail-close 模式下的解码失败、编码失败等场景。
 */
public class CodecRejectException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CodecRejectException(String message) {
        super(message);
    }

    public CodecRejectException(String message, Throwable cause) {
        super(message, cause);
    }
}
