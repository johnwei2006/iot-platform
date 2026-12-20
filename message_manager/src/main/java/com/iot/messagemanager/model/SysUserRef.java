package com.iot.messagemanager.model;

import lombok.Data;

/** 用户联系方式引用，仅用于接收人解析。 */
@Data
public class SysUserRef {
    private String id;
    private String openid;
    private String phone;
}
