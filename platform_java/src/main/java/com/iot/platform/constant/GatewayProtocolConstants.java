package com.iot.platform.constant;

/**
 * 网关管理服务类型常量（业务侧简短别名）。
 * 取值必须与 {@link com.iot.platform.codec.protocol.ServiceType}（protocol-schemas.json）保持一致，
 * 由 {@code GatewayProtocolConstantsTest} 在构建时校验；此处保留字面量是因为部分调用方在 switch case 中使用，
 * 需要编译期常量。
 */
public final class GatewayProtocolConstants {

    public static final int GATEWAY_INFO_REPORT = 6;
    public static final int GATEWAY_CONFIG_REPORT = 8;
    public static final int GATEWAY_CONFIG = 9;
    public static final int GATEWAY_CONFIG_NODE_REPORT = 12;
    public static final int GATEWAY_CONFIG_NODE = 13;
    public static final int GATEWAY_CONFIG_NODE_RESPONSE = 14;
    public static final int GATEWAY_CONFIG_SENSOR_REPORT = 16;
    public static final int GATEWAY_CONFIG_SENSOR = 17;
    public static final int GATEWAY_CONFIG_DEVICE_REPORT = 20;
    public static final int GATEWAY_CONFIG_DEVICE = 21;
    public static final int GATEWAY_CONFIG_TASK_LIST = 37;
    public static final int GATEWAY_CONFIG_TASK_LIST_RESPONSE = 38;
    public static final int GATEWAY_REBOOT = 101;

    private GatewayProtocolConstants() { }
}
